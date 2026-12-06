// Scene cache, phase 2A: the weak header WITHOUT its implementation.
//
// Proves the header degrades gracefully when pgs_scene_cache.cpp is not linked: every helper does the
// plain thing (search each time, no faster search method, no per-frame rule), which is what each
// feature did before the cache existed. The bootstrap stub answers "runtime not bootstrapped", so the
// plain search itself has nothing to call and returns nullptr.
//
// Ported from the upstream v0.3.12 release (scene_cache.h, commit bd69110); the implementation
// is covered by pgs_scene_cache_impl_test.cpp.
#include "pgs_scene_cache.h"
#include <cstdio>

static int checks = 0, failures = 0;
#define CHECK(x) do { ++checks; if (!(x)) { ++failures; std::printf("FAIL line %d: %s\n", __LINE__, #x); } } while (0)

// Bootstrap unavailable in this fixture: the plain search cannot run.
extern "C" const void *pgs_runtime_bootstrap_api(uint32_t) { return nullptr; }

int main() {
  int fake_class = 0, fake_method = 0;
  void *cls = &fake_class, *method = &fake_method;

  // Without the .cpp the weak symbols are null: the header falls back to the plain search, and with no
  // bootstrap that search answers nullptr.
  CHECK(pgs_scene_map(nullptr, nullptr) == nullptr);
  CHECK(pgs_scene_map(cls, method) == nullptr);
  void *out = nullptr;
  CHECK(!pgs_scene_map_cached(cls, method, &out));  // cache absent: caller runs its own search
  CHECK(pgs_scene_find_all_method() == nullptr);
  CHECK(pgs_scene_shared_base(cls, method) == nullptr);
  CHECK(pgs_scene_generation() == 0);
  // Without a pulse every claim succeeds.
  CHECK(pgs_scene_claim());
  CHECK(pgs_scene_claim());
  pgs_scene_pulse();
  pgs_scene_mark();
  CHECK(pgs_scene_claim());
  CHECK(pgs_scene_generation() == 0);

  std::printf("pgs_scene_cache (weak fallback): %d checks, %d failures\n", checks, failures);
  return failures ? 1 : 0;
}
