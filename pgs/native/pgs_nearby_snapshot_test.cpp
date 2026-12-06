// Nearby snapshot, host fixture.
//
// Proves the native reader's transport contract without a game: the tick stays
// silent while the view is closed or the snapshot is stale; with the view open
// ("Y1|<session>|1" on slot 30) and no runtime available it publishes one
// "nearby" Unavailable event echoing the session, then stops for that session
// only; a new session is read again. The fake transport records every emit.
// No il2cpp universe: the bootstrap/metadata getters answer null, so the read
// path faults exactly where the real game would resolve it.
//
// Ported from the upstream v0.3.12 release (nearby_snapshot.cpp, commit dabf6e3).
#include "runtime_transport.h"
#include <cstdio>
#include <cstdint>
#include <cstring>
#include <string>
#include <unistd.h>
#include <vector>

static int checks = 0, failures = 0;
#define CHECK(x) do { ++checks; if (!(x)) { ++failures; std::printf("FAIL line %d: %s\n", __LINE__, #x); } } while (0)

// ---- fake transport: slot 30 wire string + emit recorder ----
static std::string g_wire;
static bool g_fresh = true;
struct Emitted { uint32_t opcode; std::string kind, json; };
static std::vector<Emitted> g_emitted;

static int fake_sample(PGSRuntimeTransportSample *out) {
  if (!out) return PGS_TRANSPORT_ERR_NULL_ARG;
  *out = PGSRuntimeTransportSample{};
  out->version = PGS_TRANSPORT_SAMPLE_VERSION;
  out->size = sizeof(PGSRuntimeTransportSample);
  out->snapshot_fresh = g_fresh ? 1u : 0u;
  out->fault = 0;
  return PGS_TRANSPORT_OK;
}
static int fake_get_string(uint32_t field, char *buf, uint32_t cap, uint32_t *out_len) {
  if (field != PGS_TRANSPORT_NEARBY_SLOT) return PGS_TRANSPORT_ERR_RANGE;
  if (!buf || !out_len) return PGS_TRANSPORT_ERR_NULL_ARG;
  if (cap < g_wire.size()) { *out_len = uint32_t(g_wire.size()); return PGS_TRANSPORT_ERR_RANGE; }
  std::memcpy(buf, g_wire.data(), g_wire.size());
  *out_len = uint32_t(g_wire.size());
  return PGS_TRANSPORT_OK;
}
static int fake_emit(uint32_t opcode, const int64_t *, uint32_t,
                     const PgsRuntimeTransportString *strings, uint32_t n_strings) {
  if (n_strings < 2 || !strings) return PGS_TRANSPORT_ERR_NULL_ARG;
  g_emitted.push_back(Emitted{opcode,
                              std::string(strings[0].ptr, strings[0].len),
                              std::string(strings[1].ptr, strings[1].len)});
  return PGS_TRANSPORT_OK;
}
static const PgsRuntimeTransportApi g_fake_api = {
    1, sizeof(PgsRuntimeTransportApi),
    nullptr, nullptr, fake_emit, nullptr, nullptr, nullptr,
    fake_get_string, nullptr, nullptr, fake_sample, nullptr};
extern "C" const void *pgs_runtime_transport_api(uint32_t version) {
  return version == 1 ? &g_fake_api : nullptr;
}
// No runtime on the host: bootstrap and metadata answer null, so the tick
// faults at init and publishes Unavailable for the session.
extern "C" const void *pgs_runtime_bootstrap_api(uint32_t) { return nullptr; }
extern "C" const void *pgs_runtime_metadata_api(uint32_t) { return nullptr; }

#include "pgs_nearby_snapshot.cpp"

static bool has(const std::string &json, const char *needle) {
  return json.find(needle) != std::string::npos;
}

int main() {
  const uint64_t tid = uint64_t(gettid());

  // Closed view (empty wire): silent.
  g_wire = "";
  pgs_nearby_tick(tid, nullptr);
  CHECK(g_emitted.empty());

  // View open but off ("Y1|7|0"): silent.
  g_wire = "Y1|7|0";
  pgs_nearby_tick(tid, nullptr);
  CHECK(g_emitted.empty());

  // View open ("Y1|7|1"), no runtime: one "nearby" Unavailable event echoing
  // session 7 with seq 1 and complete:false, plus one "nearby-status" report.
  g_wire = "Y1|7|1";
  pgs_nearby_tick(tid, nullptr);
  CHECK(g_emitted.size() == 2);
  if (g_emitted.size() == 2) {
    CHECK(g_emitted[0].opcode == 19);
    CHECK(g_emitted[0].kind == "nearby");
    CHECK(has(g_emitted[0].json, "\"session\":7"));
    CHECK(has(g_emitted[0].json, "\"seq\":1"));
    CHECK(has(g_emitted[0].json, "\"status\":\"unavailable\""));
    CHECK(has(g_emitted[0].json, "\"complete\":false"));
    CHECK(has(g_emitted[0].json, "Nearby unavailable"));
    CHECK(g_emitted[1].opcode == 19);
    CHECK(g_emitted[1].kind == "nearby-status");
    CHECK(has(g_emitted[1].json, "\"session\":7"));
  }

  // Same session again: stopped for that session only, no new emits.
  pgs_nearby_tick(tid, nullptr);
  CHECK(g_emitted.size() == 2);

  // New session ("Y1|8|1"): read again, seq restarts at 1.
  g_wire = "Y1|8|1";
  pgs_nearby_tick(tid, nullptr);
  CHECK(g_emitted.size() == 4);
  if (g_emitted.size() == 4) {
    CHECK(g_emitted[2].kind == "nearby");
    CHECK(has(g_emitted[2].json, "\"session\":8"));
    CHECK(has(g_emitted[2].json, "\"seq\":1"));
  }

  // Stale snapshot: the tick stays silent even with the view open.
  g_fresh = false;
  g_wire = "Y1|9|1";
  pgs_nearby_tick(tid, nullptr);
  CHECK(g_emitted.size() == 4);
  g_fresh = true;

  // Stop is a clean no-op before init; the stopped session 8 stays stopped,
  // a fresh session 9 is read again.
  pgs_nearby_stop(tid);
  g_wire = "Y1|8|1";
  pgs_nearby_tick(tid, nullptr);
  CHECK(g_emitted.size() == 4);
  g_wire = "Y1|9|1";
  pgs_nearby_tick(tid, nullptr);
  CHECK(g_emitted.size() == 6);
  if (g_emitted.size() == 6) {
    CHECK(has(g_emitted[4].json, "\"session\":9"));
  }

  // Wrong thread: silent.
  g_wire = "Y1|10|1";
  pgs_nearby_tick(tid + 1, nullptr);
  CHECK(g_emitted.size() == 6);

  std::printf("pgs_nearby_snapshot: %d checks, %d failures\n", checks, failures);
  return failures ? 1 : 0;
}
