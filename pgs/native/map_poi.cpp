#include "map_poi.h"

#include <atomic>
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <memory>
#include <new>
#include <time.h>
#include <unistd.h>

// Feature 42: synchronous, read-only map POI snapshot. No hooks, no callbacks, no retained managed state.
// Every temporary managed value is rooted on the owner thread and freed before the output is published; the
// output header/count are stamped only AFTER all roots are released, with the busy guard still held, and a
// partial snapshot is never published. A private heap snapshot protects provisional rows from reentrant
// callers; there is no large stack object or per-point allocation. Built -fno-exceptions / -fno-rtti:
// managed exceptions surface through runtime_invoke's exc out-param, never a C++ throw. No mutex is held
// across a managed call.

static_assert(sizeof(PGS_MapPoiConfig) == 408, "config 408");
static_assert(offsetof(PGS_MapPoiConfig, f_incDone) == 392, "config incident end");     // 8 + 48*8
static_assert(sizeof(PGS_MapPoiRequest) == 32, "request 32");
static_assert(sizeof(PGS_MapPoiPoint) == 576, "point 576");
static_assert(sizeof(PGS_MapPoiOutput) == 294928, "output 294928");
static_assert(sizeof(PGS_MapPoiApi) == 24, "table 24");
static_assert(offsetof(PGS_MapPoiConfig, runtime_invoke) == 8, "config body start");
static_assert(offsetof(PGS_MapPoiConfig, class_stop) == 120, "config classes");   // 8 + 14*8
static_assert(offsetof(PGS_MapPoiConfig, f_fortId) == 192, "config mandatory fields"); // 8 + 23*8
static_assert(offsetof(PGS_MapPoiConfig, m_team) == 256, "config optional start");     // 8 + 31*8
static_assert(offsetof(PGS_MapPoiConfig, f_bossId) == 320, "config optional end");     // 8 + 39*8
static_assert(offsetof(PGS_MapPoiRequest, tid) == 8, "request tid");
static_assert(offsetof(PGS_MapPoiRequest, remaining_ms) == 16, "request remaining");
static_assert(offsetof(PGS_MapPoiRequest, wall_ms) == 24, "request wall");
static_assert(offsetof(PGS_MapPoiPoint, lat) == 16, "point lat");
static_assert(offsetof(PGS_MapPoiPoint, raid_end) == 32, "point raid_end");
static_assert(offsetof(PGS_MapPoiPoint, team_id) == 48, "point team_id");
static_assert(offsetof(PGS_MapPoiPoint, id) == 64, "point id");
static_assert(offsetof(PGS_MapPoiOutput, status) == 8, "output status");
static_assert(offsetof(PGS_MapPoiOutput, count) == 12, "output count");
static_assert(offsetof(PGS_MapPoiOutput, points) == 16, "output points");

namespace {

constexpr uint64_t kMaxLeaseMs = PGS_MP_MAX_LEASE_MS;
constexpr int kMandatoryPtrCount = 31;        // slots 0..30, all non-null
constexpr int kTotalPtrCount = 50;            // slots 0..49
constexpr double kMaxSafeInteger = 9007199254740991.0;  // 2^53 - 1 (JS Number.MAX_SAFE_INTEGER)

using New        = uintptr_t (*)(void *, int);
using Get        = void *(*)(uintptr_t);
using FreeH      = void (*)(uintptr_t);
using ObjClass   = void *(*)(void *);
using Invoke     = void *(*)(const void *, void *, void **, void **);
using Unbox      = void *(*)(void *);
using FieldGet   = void (*)(void *, void *, void *);
using ClassType  = void *(*)(void *);
using TypeObject = void *(*)(void *);
using ArrayLen   = uintptr_t (*)(void *);
using VirtMethod = void *(*)(void *, void *);
using StrLen     = int32_t (*)(void *);
using StrChars   = uint16_t *(*)(void *);
using ThreadCur  = void *(*)();

std::mutex g_install_mutex;
std::mutex g_state_mutex;
PGS_MapPoiConfig g_cfg{};
std::atomic<bool> g_installed{false};

// Which optional groups the installed config enables (computed once at install).
bool g_has_team = false;
bool g_has_slots = false;
bool g_has_level = false;
bool g_has_boss = false;
bool g_has_incident = false;

// Permanent Unity owner, latched once from a genuine on-thread call.
std::atomic<uint64_t> g_owner_tid{0};
// The stop and gym classes' common base (set by the host when it finds one), searched once for both.
std::atomic<void *> g_shared_base{nullptr};
bool g_busy = false;  // a scan, INCLUDING root cleanup, is in flight (guarded by g_state_mutex)

uint64_t current_tid() { return static_cast<uint64_t>(static_cast<pid_t>(gettid())); }

bool read_boottime_ms(uint64_t *out_ms) {
  struct timespec ts {};
  if (clock_gettime(CLOCK_BOOTTIME, &ts) != 0 || ts.tv_sec < 0 || ts.tv_nsec < 0) return false;
  *out_ms = static_cast<uint64_t>(ts.tv_sec) * 1000ULL + static_cast<uint64_t>(ts.tv_nsec) / 1000000ULL;
  return true;
}

ObjClass obj_class() { return reinterpret_cast<ObjClass>(g_cfg.object_get_class); }
bool is_exact(void *obj, void *klass) { return obj != nullptr && obj_class()(obj) == klass; }

// Owning temporary root. set() roots a raw managed object; the destructor frees any live handle so an early
// return always balances every root allocated on that path. No handle ever leaves this module.
struct Root {
  uintptr_t handle = 0;
  Root() = default;
  Root(const Root &) = delete;
  Root &operator=(const Root &) = delete;
  ~Root() { if (handle) reinterpret_cast<FreeH>(g_cfg.gchandle_free)(handle); }
  void *get() const { return handle ? reinterpret_cast<Get>(g_cfg.gchandle_get_target)(handle) : nullptr; }
  void reset() { if (handle) { reinterpret_cast<FreeH>(g_cfg.gchandle_free)(handle); handle = 0; } }
  bool set(void *object) {
    reset();
    if (!object) return false;
    handle = reinterpret_cast<New>(g_cfg.gchandle_new)(object, 0);
    return handle && get();
  }
};

// Busy reset runs AFTER the Roots declared below it are destroyed, so reentrant root cleanup still observes
// busy == true (the guard spans destruction/root cleanup).
struct BusyExit { ~BusyExit() { std::lock_guard<std::mutex> lock(g_state_mutex); g_busy = false; } };

// Invoke a method and root its (possibly null) return value. receiver null => static call; otherwise the
// receiver is re-resolved from its root (relocating collector). Returns one of CALL_*.
enum CallResult { CALL_OK, CALL_THROW, CALL_GCHANDLE, CALL_DEAD };

CallResult call(void *method, const Root *receiver, void **args, Root &out, bool allowNull) {
  void *self = nullptr;
  if (receiver) {
    self = receiver->get();
    if (!self) return CALL_DEAD;
  }
  void *exc = nullptr;
  void *value = reinterpret_cast<Invoke>(g_cfg.runtime_invoke)(method, self, args, &exc);
  if (exc) return CALL_THROW;
  if (!value) return allowNull ? CALL_OK : CALL_GCHANDLE;
  return out.set(value) ? CALL_OK : CALL_GCHANDLE;
}

// Field reads. field_get_value has no error return; the object is re-resolved from its root immediately
// before the read (no allocation happens inside), so a relocation between records never leaves a stale base.
bool field_ptr(const Root &r, void *field, void **out) {
  void *o = r.get();
  if (!o) return false;
  reinterpret_cast<FieldGet>(g_cfg.field_get_value)(o, field, out);
  return true;
}
bool field_f64(const Root &r, void *field, double *out) {
  void *o = r.get();
  if (!o) return false;
  reinterpret_cast<FieldGet>(g_cfg.field_get_value)(o, field, out);
  return true;
}
bool field_u64(const Root &r, void *field, uint64_t *out) {
  void *o = r.get();
  if (!o) return false;
  reinterpret_cast<FieldGet>(g_cfg.field_get_value)(o, field, out);
  return true;
}
bool field_i32(const Root &r, void *field, int32_t *out) {
  void *o = r.get();
  if (!o) return false;
  reinterpret_cast<FieldGet>(g_cfg.field_get_value)(o, field, out);
  return true;
}
bool field_u8(const Root &r, void *field, uint8_t *out) {
  void *o = r.get();
  if (!o) return false;
  reinterpret_cast<FieldGet>(g_cfg.field_get_value)(o, field, out);
  return true;
}

// Unbox a boxed value rooted in `box`, re-resolving its target, and copy `n` bytes of the value. false on a
// null/unboxable value. Caller validates the box class first.
bool unbox_copy(const Root &box, void *out, size_t n) {
  void *obj = box.get();
  if (!obj) return false;
  void *value = reinterpret_cast<Unbox>(g_cfg.object_unbox)(obj);
  if (!value) return false;
  std::memcpy(out, value, n);
  return true;
}

// Build a managed System.Type for `klass` and root it. type_get_object's result must be rooted before any
// further managed call.
bool type_object(void *klass, Root &out, int *err) {
  void *type = reinterpret_cast<ClassType>(g_cfg.class_get_type)(klass);
  if (!type) { *err = PGS_MP_ERR_METADATA; return false; }
  void *obj = reinterpret_cast<TypeObject>(g_cfg.type_get_object)(type);
  if (!obj) { *err = PGS_MP_ERR_METADATA; return false; }
  if (!out.set(obj)) { *err = PGS_MP_ERR_GCHANDLE; return false; }
  return true;
}

// Lease + attached-thread gate between managed steps and once more before publication. Sets *status to a
// benign SKIP (expired / detached) or a CLOCK fault and returns false; true keeps the window open.
bool within_window(uint64_t deadline, int *status) {
  uint64_t now = 0;
  if (!read_boottime_ms(&now)) { *status = PGS_MP_ERR_CLOCK; return false; }
  if (now >= deadline) { *status = PGS_MP_SKIP; return false; }
  if (!reinterpret_cast<ThreadCur>(g_cfg.thread_current)()) { *status = PGS_MP_SKIP; return false; }
  return true;
}

bool is_safe_ms(uint64_t v) { return static_cast<double>(v) <= kMaxSafeInteger; }

// A caught UTF16 id staged before commit, so dedup can compare against the already-emitted points.
struct Id {
  uint16_t chars[PGS_MP_MAX_ID];
  int32_t length = 0;
};

// True if `id` already appears among the first `count` emitted points (dedup across stop/gym, like legacy).
bool already_seen(const PGS_MapPoiOutput *out, uint32_t count, const Id &id) {
  for (uint32_t i = 0; i < count; ++i) {
    const PGS_MapPoiPoint &p = out->points[i];
    if (static_cast<int32_t>(p.id_length) != id.length) continue;
    if (std::memcmp(p.id, id.chars, static_cast<size_t>(id.length) * sizeof(uint16_t)) == 0) return true;
  }
  return false;
}

// Optional stop incident (Team GO Rocket invasion etc.). The first displayed, unfinished, unexpired
// incident from PokestopDisplays (else the legacy PokestopDisplay) sets FLAG_INCIDENT, its raw
// IncidentDisplayType in `incident` and its end in raid_end. Each read is isolated: anything unexpected
// only omits the incident. Pure field reads (no managed call).
bool read_display(void *display, uint64_t wall, PGS_MapPoiPoint *pt) {
  if (!is_exact(display, g_cfg.class_display)) return false;
  auto get = reinterpret_cast<FieldGet>(g_cfg.field_get_value);
  int32_t type = 0; int64_t end = 0; uint8_t hide = 0, done = 0;
  get(display, g_cfg.f_incType, &type); get(display, g_cfg.f_incEnd, &end);
  get(display, g_cfg.f_incHide, &hide); get(display, g_cfg.f_incDone, &done);
  if (type <= 0 || hide || done || end <= 0 || static_cast<uint64_t>(end) <= wall || !is_safe_ms(static_cast<uint64_t>(end))) return false;
  pt->flags |= PGS_MP_FLAG_INCIDENT;
  pt->incident = static_cast<uint32_t>(type);
  pt->raid_end = static_cast<double>(end);
  return true;
}
void read_optional_incident_data(const Root &fort, PGS_MapPoiPoint *pt, uint64_t wall) {
  void *list = nullptr;
  if (field_ptr(fort, g_cfg.f_displays, &list) && list) {
    void *array = nullptr; int32_t count = 0;
    reinterpret_cast<FieldGet>(g_cfg.field_get_value)(list, g_cfg.f_rfArray, &array);
    reinterpret_cast<FieldGet>(g_cfg.field_get_value)(list, g_cfg.f_rfCount, &count);
    if (array && count > 0) {
      const uintptr_t length = reinterpret_cast<ArrayLen>(g_cfg.array_length)(array);
      if (static_cast<uintptr_t>(count) > length) count = static_cast<int32_t>(length);
      if (count > 16) count = 16;
      void *const *items = reinterpret_cast<void *const *>(static_cast<const char *>(array) + 0x20);  // Il2CppArray vector
      for (int32_t i = 0; i < count; ++i) if (items[i] && read_display(items[i], wall, pt)) return;
    }
  }
  void *single = nullptr;
  if (field_ptr(fort, g_cfg.f_display, &single) && single) read_display(single, wall, pt);
}
// The stop's own IsIncidentActive() then drops an incident the player already beat (the fort data
// keeps it until the server refreshes; the stop marks it complete locally, as the game map shows).
int read_optional_incident(const Root &obj, const Root &fort, PGS_MapPoiPoint *pt, uint64_t wall, uint64_t deadline) {
  if (!g_has_incident) return PGS_MP_OK;
  read_optional_incident_data(fort, pt, wall);
  if (!(pt->flags & PGS_MP_FLAG_INCIDENT)) return PGS_MP_OK;
  int err = PGS_MP_OK;
  if (!within_window(deadline, &err)) return err;
  Root box; bool active = false;
  if (call(g_cfg.m_incActive, &obj, nullptr, box, /*allowNull=*/true) == CALL_OK && is_exact(box.get(), g_cfg.class_bool)) {
    uint8_t v = 0; active = unbox_copy(box, &v, 1) && v != 0;
  }
  if (!active) { pt->flags &= ~uint32_t(PGS_MP_FLAG_INCIDENT); pt->incident = 0; pt->raid_end = 0; }
  return PGS_MP_OK;
}

// Optional gym fields. Each read is isolated: a throw / bad class / out-of-range value only omits the field.
// `raid` is already rooted and proven; `obj` is the rooted candidate (team is invoked on it).
int read_optional_gym(const Root &obj, const Root &fort, PGS_MapPoiPoint *pt, uint64_t wall, uint64_t deadline) {
  int err = PGS_MP_OK;
  if (!within_window(deadline, &err)) return err;
  // team: non-virtual instance invoke on the candidate -> boxed enum (exact class_teamBox, value size 4).
  if (g_has_team) {
    Root box;
    if (call(g_cfg.m_team, &obj, nullptr, box, /*allowNull=*/true) == CALL_OK &&
        is_exact(box.get(), g_cfg.class_teamBox)) {
      int32_t team = 0;
      if (unbox_copy(box, &team, sizeof(team))) { pt->team_id = team; pt->flags |= PGS_MP_FLAG_TEAM; }
    }
  }

  // slots: fort -> gym display (exact) -> int32 slots (0..6).
  if (!within_window(deadline, &err)) return err;
  if (g_has_slots) {
    void *gdRaw = nullptr;
    Root gd;
    if (field_ptr(fort, g_cfg.f_gymDisplay, &gdRaw) && gdRaw && gd.set(gdRaw) &&
        is_exact(gd.get(), g_cfg.class_gymDisplay)) {
      if (!within_window(deadline, &err)) return err;
      int32_t slots = 0;
      if (field_i32(gd, g_cfg.f_slots, &slots) && slots >= 0 && slots <= 6) {
        pt->slots = slots; pt->flags |= PGS_MP_FLAG_SLOTS;
      }
    }
  }

  // active raid: fort -> raid info (exact). Active == !hidden && spawn<=wall && end>wall, all timestamps safe.
  if (!within_window(deadline, &err)) return err;
  void *raidRaw = nullptr;
  if (!field_ptr(fort, g_cfg.f_raidInfo, &raidRaw) || !raidRaw) return PGS_MP_OK;
  Root raid;
  if (!raid.set(raidRaw) || !is_exact(raid.get(), g_cfg.class_raid)) return PGS_MP_OK;
  if (!within_window(deadline, &err)) return err;

  uint8_t hidden = 0;
  uint64_t spawn = 0, end = 0, battle = 0;
  if (!field_u8(raid, g_cfg.f_hidden, &hidden)) return PGS_MP_OK;
  if (!field_u64(raid, g_cfg.f_spawn, &spawn)) return PGS_MP_OK;
  if (!field_u64(raid, g_cfg.f_end, &end)) return PGS_MP_OK;
  if (!field_u64(raid, g_cfg.f_battle, &battle)) return PGS_MP_OK;
  if (hidden) return PGS_MP_OK;
  if (!is_safe_ms(spawn) || !is_safe_ms(end) || !is_safe_ms(battle)) return PGS_MP_OK;
  if (!(spawn <= wall && end > wall)) return PGS_MP_OK;

  const bool egg = battle > wall;
  pt->raid_end = static_cast<double>(end);
  pt->raid_start = static_cast<double>(battle);
  if (egg) pt->flags |= PGS_MP_FLAG_EGG;

  // level: raw signed enum, independent optional (mapped to a name in JS).
  if (g_has_level) {
    int32_t level = 0;
    if (field_i32(raid, g_cfg.f_level, &level)) { pt->level = level; pt->flags |= PGS_MP_FLAG_LEVEL; }
  }

  // boss: only once hatched. raid -> boss pokemon (exact) -> int32 species id (1..99999).
  if (!within_window(deadline, &err)) return err;
  if (!egg && g_has_boss) {
    void *pkmRaw = nullptr;
    Root pkm;
    if (field_ptr(raid, g_cfg.f_boss, &pkmRaw) && pkmRaw && pkm.set(pkmRaw) &&
        is_exact(pkm.get(), g_cfg.class_boss)) {
      if (!within_window(deadline, &err)) return err;
      int32_t boss = 0;
      if (field_i32(pkm, g_cfg.f_bossId, &boss) && boss >= 1 && boss <= 99999) {
        pt->boss = boss; pt->flags |= PGS_MP_FLAG_BOSS;
      }
    }
  }
  return within_window(deadline, &err) ? PGS_MP_OK : err;
}

// Walk one POI class, appending accepted points to out->points starting at *count. Returns a scan status:
// PGS_MP_OK keeps walking, PGS_MP_SKIP is a benign expiry (abort empty), negative is a fault (abort empty).
// One scene search for `klass`, its result rooted in `arrayObj` (left empty when the game returns no array).
// The search walks the whole scene, so it is the costly part of a scan whatever the class is.
int find_objects(void *klass, uint64_t deadline, Root &arrayObj) {
  int err = PGS_MP_OK;
  if (!within_window(deadline, &err)) return err;
  // Root the System.Type BEFORE the search (it is the method's reference argument), then invoke and root
  // the returned array.
  Root klassType;
  if (!type_object(klass, klassType, &err)) return err;
  if (!within_window(deadline, &err)) return err;
  void *type = klassType.get();
  if (!type) return PGS_MP_ERR_GCHANDLE;
  // m_find is FindObjectsOfType(Type), or the unsorted FindObjectsByType(Type, sort mode) when the host
  // found it; only the latter reads the second argument (FindObjectsSortMode.None).
  int32_t unsorted = 0;
  void *args[] = {type, &unsorted};
  switch (call(g_cfg.m_find, nullptr, args, arrayObj, /*allowNull=*/true)) {
    case CALL_THROW:    return PGS_MP_ERR_MANAGED;
    case CALL_GCHANDLE: return PGS_MP_ERR_GCHANDLE;
    case CALL_DEAD:     return PGS_MP_ERR_GCHANDLE;
    case CALL_OK:       break;
  }
  return PGS_MP_OK;
}

// `shared` is an already rooted search result that holds this class's objects among others (the search
// for the stop and gym classes' common base), or nullptr to search for this class here.
int scan_class(void *klass, uint32_t kind, const PGS_MapPoiRequest *request, uint64_t deadline,
               PGS_MapPoiOutput *out, uint32_t *count, const Root *shared) {
  int err = PGS_MP_OK;
  if (!within_window(deadline, &err)) return err;

  Root own;
  if (!shared) {
    err = find_objects(klass, deadline, own);
    if (err != PGS_MP_OK) return err;
  }
  const Root &arrayObj = shared ? *shared : own;
  if (!arrayObj.get()) return PGS_MP_OK;  // no array yet for this class: nothing to add
  if (!within_window(deadline, &err)) return err;

  const uintptr_t n = reinterpret_cast<ArrayLen>(g_cfg.array_length)(arrayObj.get());
  if (n > static_cast<uintptr_t>(PGS_MP_MAX_ARRAY)) return PGS_MP_ERR_BAD_COUNT;

  for (uintptr_t i = 0; i < n && *count < static_cast<uint32_t>(PGS_MP_MAX_POINTS); ++i) {
    if (!within_window(deadline, &err)) return err;  // lease re-checked every iteration

    // Small per-record RAII scope: live roots are bounded independent of the point count.
    void *base = arrayObj.get();  // re-resolve the (possibly relocated) array base on every indexing
    if (!base) return PGS_MP_ERR_GCHANDLE;
    void *element = nullptr;
    std::memcpy(&element,
                static_cast<char *>(base) + PGS_MP_ARRAY_DATA_OFF + static_cast<size_t>(i) * sizeof(void *),
                sizeof(void *));
    if (!element) continue;  // null element: skip

    Root obj;
    if (!obj.set(element)) return PGS_MP_ERR_GCHANDLE;  // root candidate BEFORE any other allocation
    if (!within_window(deadline, &err)) return err;
    if (!is_exact(obj.get(), klass)) continue;          // wrong class: skip

    // alive(obj): static, args[0] = the rooted candidate -> boxed Boolean. A throw is a main-path fault.
    {
      Root aliveBox;
      void *args[] = {obj.get()};
      switch (call(g_cfg.m_alive, nullptr, args, aliveBox, /*allowNull=*/false)) {
        case CALL_THROW:    return PGS_MP_ERR_MANAGED;
        case CALL_GCHANDLE: return PGS_MP_ERR_GCHANDLE;
        case CALL_DEAD:     return PGS_MP_ERR_GCHANDLE;
        case CALL_OK:       break;
      }
      if (!is_exact(aliveBox.get(), g_cfg.class_bool)) return PGS_MP_ERR_METADATA;
      uint8_t alive = 0;
      if (!unbox_copy(aliveBox, &alive, sizeof(alive))) return PGS_MP_ERR_GCHANDLE;
      if (alive > 1) return PGS_MP_ERR_METADATA;
      if (!alive) continue;  // dead object: skip
    }

    // fort = GetFort(): virtual, resolved on the fresh candidate, invoked as an instance method.
    if (!within_window(deadline, &err)) return err;
    Root fort;
    {
      void *self = obj.get();
      if (!self) return PGS_MP_ERR_GCHANDLE;
      void *vm = reinterpret_cast<VirtMethod>(g_cfg.object_get_virtual_method)(self, g_cfg.m_fort);
      if (!vm) return PGS_MP_ERR_METADATA;
      if (!within_window(deadline, &err)) return err;
      switch (call(vm, &obj, nullptr, fort, /*allowNull=*/true)) {
        case CALL_THROW:    return PGS_MP_ERR_MANAGED;
        case CALL_GCHANDLE: return PGS_MP_ERR_GCHANDLE;
        case CALL_DEAD:     return PGS_MP_ERR_GCHANDLE;
        case CALL_OK:       break;
      }
    }
    if (!within_window(deadline, &err)) return err;
    if (!is_exact(fort.get(), g_cfg.class_fort)) continue;  // null / non-fort: skip

    // fort id: System.String reference -> copy UTF16 immediately (no managed call between chars and memcpy).
    void *idRaw = nullptr;
    if (!field_ptr(fort, g_cfg.f_fortId, &idRaw) || !idRaw) continue;
    Root idStr;
    if (!idStr.set(idRaw)) return PGS_MP_ERR_GCHANDLE;
    if (!within_window(deadline, &err)) return err;
    if (!is_exact(idStr.get(), g_cfg.class_string)) continue;
    Id id;
    {
      void *s = idStr.get();
      if (!s) return PGS_MP_ERR_GCHANDLE;
      id.length = reinterpret_cast<StrLen>(g_cfg.string_length)(s);
      if (id.length < 1 || id.length > PGS_MP_MAX_ID) continue;
      uint16_t *chars = reinterpret_cast<StrChars>(g_cfg.string_chars)(s);
      if (!chars) continue;
      std::memcpy(id.chars, chars, static_cast<size_t>(id.length) * sizeof(uint16_t));
    }
    if (already_seen(out, *count, id)) continue;  // dedup across stop/gym

    // lat / lon: finite and in range.
    double lat = 0, lon = 0;
    if (!field_f64(fort, g_cfg.f_lat, &lat) || !field_f64(fort, g_cfg.f_lon, &lon)) return PGS_MP_ERR_GCHANDLE;
    if (!std::isfinite(lat) || !std::isfinite(lon) || std::fabs(lat) > 90.0 || std::fabs(lon) > 180.0) continue;

    // Commit the point into the caller's buffer (provisional: *count is stamped into out->count only on the
    // final success gate, so an expiry/fault after this still publishes nothing).
    PGS_MapPoiPoint *pt = &out->points[*count];
    std::memset(pt, 0, sizeof(*pt));
    pt->kind = kind;
    pt->id_length = static_cast<uint32_t>(id.length);
    std::memcpy(pt->id, id.chars, static_cast<size_t>(id.length) * sizeof(uint16_t));
    pt->lat = lat;
    pt->lon = lon;
    if (kind == PGS_MP_KIND_GYM) {
      err = read_optional_gym(obj, fort, pt, request->wall_ms, deadline);
      if (err != PGS_MP_OK) return err;
    } else {
      err = read_optional_incident(obj, fort, pt, request->wall_ms, deadline);
      if (err != PGS_MP_OK) return err;
    }

    ++(*count);
  }
  return PGS_MP_OK;
}

void init_output(PGS_MapPoiOutput *out) {
  std::memset(out, 0, sizeof(*out));
  out->version = PGS_MP_OUTPUT_VERSION;
  out->size = sizeof(PGS_MapPoiOutput);
}

// Supplied tid must be nonzero AND equal the current OS tid BEFORE the owner is latched; a later foreign tid
// refuses. Mirrors the sibling owner latch.
bool owner_ready(uint64_t tid) {
  if (tid == 0 || current_tid() != tid) return false;
  uint64_t owner = g_owner_tid.load(std::memory_order_acquire);
  if (!(owner == 0 || owner == tid)) return false;
  uint64_t expected = 0;
  g_owner_tid.compare_exchange_strong(expected, tid, std::memory_order_acq_rel);
  return g_owner_tid.load(std::memory_order_acquire) == tid;
}

bool check_request(const PGS_MapPoiRequest *request, int *rc) {
  if (!g_installed.load(std::memory_order_acquire)) { *rc = PGS_MP_ERR_NOT_INSTALLED; return false; }
  if (request == nullptr) { *rc = PGS_MP_ERR_NULL_ARG; return false; }
  if (request->version != PGS_MP_REQUEST_VERSION) { *rc = PGS_MP_ERR_BAD_VERSION; return false; }
  if (request->size != sizeof(PGS_MapPoiRequest)) { *rc = PGS_MP_ERR_BAD_SIZE; return false; }
  if (!is_safe_ms(request->wall_ms)) { *rc = PGS_MP_ERR_BAD_CONFIG; return false; }
  *rc = PGS_MP_OK;
  return true;
}

// --- config validation / install ---------------------------------------------------
// A group is valid when it is entirely null (disabled) or entirely populated (enabled); any mix is rejected.
bool group_ok(void *const *ptrs, const int *slots, int n, bool *enabled) {
  int present = 0;
  for (int i = 0; i < n; ++i) if (ptrs[slots[i]] != nullptr) ++present;
  if (present != 0 && present != n) return false;
  *enabled = present == n;
  return true;
}

bool validate_config(const PGS_MapPoiConfig *c, int *rc, bool *team, bool *slots, bool *level, bool *boss,
                     bool *incident) {
  if (c == nullptr) { *rc = PGS_MP_ERR_NULL_ARG; return false; }
  if (c->version != PGS_MP_CONFIG_VERSION) { *rc = PGS_MP_ERR_BAD_VERSION; return false; }
  if (c->size != sizeof(PGS_MapPoiConfig)) { *rc = PGS_MP_ERR_BAD_SIZE; return false; }

  void *ptrs[kTotalPtrCount];
  std::memcpy(ptrs, reinterpret_cast<const unsigned char *>(c) + offsetof(PGS_MapPoiConfig, runtime_invoke),
              sizeof(ptrs));
  for (int i = 0; i < kMandatoryPtrCount; ++i)
    if (ptrs[i] == nullptr) { *rc = PGS_MP_ERR_MISSING_PTR; return false; }

  const int team_slots[] = {31, 32};
  const int slot_slots[] = {33, 34, 35};
  const int boss_slots[] = {37, 38, 39};
  const int incident_slots[] = {40, 41, 42, 43, 44, 45, 46, 47, 48, 49};
  if (!group_ok(ptrs, team_slots, 2, team) || !group_ok(ptrs, slot_slots, 3, slots) ||
      !group_ok(ptrs, boss_slots, 3, boss) || !group_ok(ptrs, incident_slots, 10, incident)) {
    *rc = PGS_MP_ERR_BAD_CONFIG;
    return false;
  }
  *level = ptrs[36] != nullptr;  // independent optional
  *rc = PGS_MP_OK;
  return true;
}

int api_install(const PGS_MapPoiConfig *config) {
  int rc = PGS_MP_OK;
  bool team = false, slots = false, level = false, boss = false, incident = false;
  if (!validate_config(config, &rc, &team, &slots, &level, &boss, &incident)) return rc;
  uint64_t probe = 0;
  if (!read_boottime_ms(&probe)) return PGS_MP_ERR_CLOCK;

  std::lock_guard<std::mutex> install_lock(g_install_mutex);
  if (g_installed.load(std::memory_order_acquire)) {
    std::lock_guard<std::mutex> state_lock(g_state_mutex);
    return std::memcmp(&g_cfg, config, sizeof(*config)) == 0 ? 0 : PGS_MP_ERR_RECONFIG;
  }
  {
    std::lock_guard<std::mutex> state_lock(g_state_mutex);
    g_cfg = *config;
    g_has_team = team;
    g_has_slots = slots;
    g_has_level = level;
    g_has_boss = boss;
    g_has_incident = incident;
    g_busy = false;
  }
  g_installed.store(true, std::memory_order_release);
  return 0;
}

int api_scan(const PGS_MapPoiRequest *request, PGS_MapPoiOutput *out) {
  if (out == nullptr) return PGS_MP_ERR_NULL_ARG;  // cannot report
  init_output(out);
  int rc = PGS_MP_OK;
  if (!check_request(request, &rc)) { out->status = rc; return rc; }

  // Owner latch + attached-thread gate (benign SKIP on failure, no managed work).
  if (!owner_ready(request->tid) || !reinterpret_cast<ThreadCur>(g_cfg.thread_current)()) {
    out->status = PGS_MP_SKIP;
    return PGS_MP_SKIP;
  }
  const uint64_t remaining = request->remaining_ms > kMaxLeaseMs ? kMaxLeaseMs : request->remaining_ms;
  if (remaining == 0) { out->status = PGS_MP_SKIP; return PGS_MP_SKIP; }
  uint64_t now = 0;
  if (!read_boottime_ms(&now)) { out->status = PGS_MP_ERR_CLOCK; return PGS_MP_ERR_CLOCK; }
  const uint64_t deadline = now + remaining;

  { std::lock_guard<std::mutex> lock(g_state_mutex); if (g_busy) { out->status = PGS_MP_ERR_BUSY; return PGS_MP_ERR_BUSY; } g_busy = true; }
  BusyExit busy_exit;
  // Reentrant managed calls may reuse the caller's output buffer. Keep provisional
  // rows private until every managed root has been released and the lease rechecked.
  std::unique_ptr<PGS_MapPoiOutput> staged(new (std::nothrow) PGS_MapPoiOutput{});
  if (!staged) { out->status = PGS_MP_ERR_ALLOCATION; return out->status; }

  // All managed work (and its roots) lives in this block; every Root is destroyed before the final gate.
  uint32_t count = 0;
  int status = PGS_MP_OK;
  {
    const void *classes[2] = {g_cfg.class_stop, g_cfg.class_gym};
    const uint32_t kinds[2] = {PGS_MP_KIND_STOP, PGS_MP_KIND_GYM};
    // Stops and gyms share a base class in the game: one search for it serves both walks (each walk keeps
    // only its exact class). Anything unexpected about that search falls back to one search per class.
    Root shared;
    bool use_shared = false;
    if (void *base = g_shared_base.load(std::memory_order_acquire)) {
      if (find_objects(base, deadline, shared) == PGS_MP_OK && shared.get() &&
          reinterpret_cast<ArrayLen>(g_cfg.array_length)(shared.get()) <= static_cast<uintptr_t>(PGS_MP_MAX_ARRAY))
        use_shared = true;
    }
    for (int k = 0; k < 2 && status == PGS_MP_OK; ++k)
      status = scan_class(const_cast<void *>(classes[k]), kinds[k], request, deadline, staged.get(), &count,
                          use_shared ? &shared : nullptr);
  }
  init_output(out);
  if (status != PGS_MP_OK) { out->status = status; return status; }  // fault / expiry: publish nothing

  // Fresh pre-publication gate, AFTER every root is released (the block above has closed).
  if (!within_window(deadline, &status)) { out->status = status; return status; }

  out->count = count;
  std::memcpy(out->points, staged->points, count * sizeof(PGS_MapPoiPoint));
  out->status = PGS_MP_OK;
  return PGS_MP_OK;
}

const PGS_MapPoiApi kApiTable = {
    PGS_MP_API_VERSION, static_cast<uint32_t>(sizeof(PGS_MapPoiApi)),
    &api_install, &api_scan,
};

}  // namespace

extern "C" void pgs_map_poi_shared_base(void *klass) { g_shared_base.store(klass, std::memory_order_release); }

extern "C" const void *pgs_map_poi_api(uint32_t version) {
  if (version != PGS_MP_API_VERSION) return nullptr;
  return &kApiTable;
}
