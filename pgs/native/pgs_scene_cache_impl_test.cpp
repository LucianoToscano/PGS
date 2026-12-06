// Scene cache, phase 2B: the implementation against a fake il2cpp universe.
//
// Proves the cache behaviour the header promises: the map is searched once and then served from
// the GC handle while alive; a destroyed map is re-searched (generation bumps); without a map the
// search retries at most twice a second; FindObjectsByType is found when the game has it; the
// shared base of two classes is their nearest game base; a non-owner thread is answered directly
// without touching the cache; one heavy search per pulse (claim).
//
// The fake universe is injected through the two API getters the cache calls plus a dlsym
// redirect (the only il2cpp symbol lookup the cache does is by name, so redirecting dlsym to
// the table below exercises the real lookup code). No game, no device, no Dobby.
//
// Ported from the upstream v0.3.12 release (scene_cache.cpp, commit bd69110).
#include "runtime_bootstrap.h"
#include "runtime_metadata.h"
#include <cstdio>
#include <cstring>
#include <dlfcn.h>  // defines __THROW for the fake below; the cache's own include is a no-op after this
#include <thread>
#include <chrono>
#include <cstdint>

static int checks = 0, failures = 0;
#define CHECK(x) do { ++checks; if (!(x)) { ++failures; std::printf("FAIL line %d: %s\n", __LINE__, #x); } } while (0)

// ---- fake il2cpp universe: distinct addresses stand in for classes, types, methods, objects ----
static int kMapClass, kObjectClass, kBaseClass, kClassA, kClassB, kUnityClass;
static int kMapType, kObjectType, kTypeClass, kSortModeClass;
static int kParamType0, kParamType1, kTypeObject;
static int kFindMethod, kAliveMethod, kFindAllMethod, kOtherMethod;
static int kMapObject;
static uint8_t kAliveBoxed = 1, kDeadBoxed = 0;

static bool g_bootstrap_ok = false;
static bool g_map_alive = true;
static void *g_find_result = &kMapObject;
static int g_find_calls = 0;

static void *g_handles[16] = {};
static uintptr_t g_next_handle = 1;

static void *fake_class_get_type(void *klass) { (void)klass; return &kMapType; }
static void *fake_class_get_method_from_name(void *, const char *name, int argc) {
  return (std::strcmp(name, "op_Implicit") == 0 && argc == 1) ? (void *)&kAliveMethod : nullptr;
}
static void *fake_runtime_invoke(void *method, void *, void **, void **) {
  if (method == &kFindMethod) { ++g_find_calls; return g_find_result; }
  if (method == &kAliveMethod) return g_map_alive ? (void *)&kAliveBoxed : (void *)&kDeadBoxed;
  return nullptr;
}
static uintptr_t fake_gchandle_new(void *obj, int) {
  const uintptr_t h = g_next_handle++;
  if (h < 16) g_handles[h] = obj;
  return h;
}
static void *fake_gchandle_get_target(uintptr_t h) { return h < 16 ? g_handles[h] : nullptr; }
static void fake_gchandle_free(uintptr_t h) { if (h < 16) g_handles[h] = nullptr; }
static void *fake_object_unbox(void *obj) { return obj; }

static int fake_snapshot(PgsBootBinding *out) {
  if (!g_bootstrap_ok || !out) return -1;
  *out = {};
  out->version = 1; out->size = sizeof(*out); out->status = 0;
  out->handle = (void *)0x1234;
  out->meta.class_get_type = (void *)fake_class_get_type;
  out->meta.class_get_method_from_name = (void *)fake_class_get_method_from_name;
  out->runtime.runtime_invoke = (void *)fake_runtime_invoke;
  out->runtime.gchandle_new = (void *)fake_gchandle_new;
  out->runtime.gchandle_get_target = (void *)fake_gchandle_get_target;
  out->runtime.gchandle_free = (void *)fake_gchandle_free;
  out->runtime.object_unbox = (void *)fake_object_unbox;
  return 0;
}
static const PgsBootApi kBootApi{1, uint32_t(sizeof(PgsBootApi)), nullptr, fake_snapshot};
extern "C" const void *pgs_runtime_bootstrap_api(uint32_t version) {
  return version == 1 ? &kBootApi : nullptr;
}

static int fake_resolve_class(const PGS_MetaClassQuery *q, PGS_MetaClassResult *out) {
  if (q && q->name_space && q->name && std::strcmp(q->name_space, "UnityEngine") == 0 &&
      std::strcmp(q->name, "Object") == 0 && out) {
    *out = {};
    out->version = 1; out->size = sizeof(*out);
    out->klass = &kObjectClass; out->type = &kObjectType;
    return 0;
  }
  return -1;
}
static const PGS_MetaApi kMetaApi{1, uint32_t(sizeof(PGS_MetaApi)), nullptr, fake_resolve_class,
                                  nullptr, nullptr, nullptr, nullptr, nullptr};
extern "C" const void *pgs_runtime_metadata_api(uint32_t version) {
  return version == 1 ? &kMetaApi : nullptr;
}

// ---- fake dlsym: the cache looks every il2cpp export up by name ----
static void *fake_type_get_object(void *type) { (void)type; return &kTypeObject; }
static void *kMethods[] = {&kFindAllMethod, &kOtherMethod, nullptr};
static void *fake_class_get_methods(void *, void **iter) {
  if (!*iter) *iter = kMethods;
  void **slot = static_cast<void **>(*iter);
  void *m = *slot;
  if (m) *iter = slot + 1;
  return m;
}
static const char *fake_method_get_name(void *m) {
  if (m == &kFindAllMethod) return "FindObjectsByType";
  if (m == &kOtherMethod) return "FindObjectOfType";
  return "";
}
static uint32_t fake_method_get_param_count(void *m) { return m == &kFindAllMethod ? 2 : 1; }
static bool fake_method_is_generic(void *) { return false; }
static void *fake_method_get_param(void *, uint32_t idx) {
  return idx == 0 ? (void *)&kParamType0 : (void *)&kParamType1;
}
static void *fake_class_from_type(void *t) {
  if (t == &kParamType0) return &kTypeClass;
  if (t == &kParamType1) return &kSortModeClass;
  return nullptr;
}
static const char *fake_class_get_name(void *k) {
  if (k == &kTypeClass) return "Type";
  if (k == &kSortModeClass) return "FindObjectsSortMode";
  return "";
}
static void *fake_class_get_parent(void *k) {
  if (k == &kClassA || k == &kClassB) return &kBaseClass;
  if (k == &kBaseClass) return &kUnityClass;
  return nullptr;
}
static const char *fake_class_get_namespace(void *k) {
  return k == &kUnityClass ? "UnityEngine" : "Niantic.Holoholo";
}
extern "C" void *pgs_fake_dlsym(void *, const char *name) __THROW {
  if (std::strcmp(name, "il2cpp_type_get_object") == 0) return (void *)fake_type_get_object;
  if (std::strcmp(name, "il2cpp_class_get_methods") == 0) return (void *)fake_class_get_methods;
  if (std::strcmp(name, "il2cpp_method_get_name") == 0) return (void *)fake_method_get_name;
  if (std::strcmp(name, "il2cpp_method_get_param_count") == 0) return (void *)fake_method_get_param_count;
  if (std::strcmp(name, "il2cpp_method_is_generic") == 0) return (void *)fake_method_is_generic;
  if (std::strcmp(name, "il2cpp_method_get_param") == 0) return (void *)fake_method_get_param;
  if (std::strcmp(name, "il2cpp_class_from_type") == 0) return (void *)fake_class_from_type;
  if (std::strcmp(name, "il2cpp_class_get_name") == 0) return (void *)fake_class_get_name;
  if (std::strcmp(name, "il2cpp_class_get_parent") == 0) return (void *)fake_class_get_parent;
  if (std::strcmp(name, "il2cpp_class_get_namespace") == 0) return (void *)fake_class_get_namespace;
  return nullptr;
}
#define dlsym pgs_fake_dlsym
#include "pgs_scene_cache.cpp"
#undef dlsym

static void sleep_ms(int ms) { std::this_thread::sleep_for(std::chrono::milliseconds(ms)); }

int main() {
  void *cls = &kMapClass, *method = &kFindMethod;
  void *out = nullptr;

  // Bootstrap unavailable: the cache cannot answer, the caller searches itself.
  CHECK(pgs_scene_cache_generation() == 0);
  CHECK(pgs_scene_cache_map(cls, method, nullptr) == 0);
  CHECK(!pgs_scene_map_cached(cls, method, &out));
  CHECK(pgs_scene_map(cls, method) == nullptr);
  CHECK(pgs_scene_cache_find_all_method() == nullptr);
  CHECK(pgs_scene_cache_shared_base(&kClassA, &kClassB) == nullptr);

  // Bootstrap available. Without a pulse every claim succeeds.
  g_bootstrap_ok = true;
  CHECK(pgs_scene_claim());

  // Map found once, then served from the handle while alive.
  CHECK(pgs_scene_map(cls, method) == &kMapObject);
  CHECK(g_find_calls == 1);
  CHECK(pgs_scene_cache_generation() == 1);
  CHECK(pgs_scene_map(cls, method) == &kMapObject);
  CHECK(g_find_calls == 1);
  CHECK(pgs_scene_cache_generation() == 1);
  CHECK(pgs_scene_map_cached(cls, method, &out) && out == &kMapObject);

  // The game has FindObjectsByType: the faster search method is found.
  CHECK(pgs_scene_cache_find_all_method() == &kFindAllMethod);

  // Nearest game base shared by two classes; nothing shared with a Unity class.
  CHECK(pgs_scene_cache_shared_base(&kClassA, &kClassB) == &kBaseClass);
  CHECK(pgs_scene_cache_shared_base(&kClassA, &kUnityClass) == nullptr);
  CHECK(pgs_scene_cache_shared_base(nullptr, &kClassB) == nullptr);

  // Destroyed map: the next call forgets it and re-searches; the retry window then applies.
  g_map_alive = false;
  CHECK(pgs_scene_map(cls, method) == nullptr);
  CHECK(g_find_calls == 2);
  CHECK(pgs_scene_cache_generation() == 2);
  CHECK(pgs_scene_map(cls, method) == nullptr);  // inside the 500 ms retry window: no new search
  CHECK(g_find_calls == 2);
  sleep_ms(600);
  g_map_alive = true;
  CHECK(pgs_scene_map(cls, method) == &kMapObject);
  CHECK(g_find_calls == 3);
  CHECK(pgs_scene_cache_generation() == 3);

  // No map at all: at most one search per 500 ms.
  g_map_alive = false;
  CHECK(pgs_scene_map(cls, method) == nullptr);  // forget + search finds nothing
  CHECK(g_find_calls == 4);
  g_find_result = nullptr;
  CHECK(pgs_scene_map(cls, method) == nullptr);  // inside the retry window
  CHECK(g_find_calls == 4);
  sleep_ms(600);
  CHECK(pgs_scene_map(cls, method) == nullptr);  // searched again, still nothing
  CHECK(g_find_calls == 5);
  sleep_ms(600);
  g_find_result = &kMapObject;
  g_map_alive = true;
  CHECK(pgs_scene_map(cls, method) == &kMapObject);
  CHECK(g_find_calls == 6);
  CHECK(pgs_scene_cache_generation() == 5);

  // Non-owner thread: answered directly by a search, cache untouched.
  const int calls_before = g_find_calls;
  const unsigned long long gen_before = pgs_scene_cache_generation();
  void *thread_out = nullptr;
  std::thread worker([&] { thread_out = pgs_scene_map(cls, method); });
  worker.join();
  CHECK(thread_out == &kMapObject);
  CHECK(g_find_calls == calls_before + 1);
  CHECK(pgs_scene_cache_generation() == gen_before);
  CHECK(pgs_scene_map(cls, method) == &kMapObject);  // owner thread still served from the cache
  CHECK(g_find_calls == calls_before + 1);

  // One heavy search per pulse.
  pgs_scene_pulse();
  CHECK(pgs_scene_claim());
  CHECK(!pgs_scene_claim());
  pgs_scene_mark();
  CHECK(!pgs_scene_claim());
  pgs_scene_pulse();
  CHECK(pgs_scene_claim());

  std::printf("pgs_scene_cache_impl: %d checks, %d failures\n", checks, failures);
  return failures ? 1 : 0;
}
