// One shared answer to "where is the map scene?", and shared rules for searching the scene.
//
// Unity's FindObjectOfType / FindObjectsOfType walk every object in the scene (around 10 ms each on a
// mid-range device, growing with the scene), and each feature used to run its own search on its own
// timer. The map scene context is one long-lived object, so it is found once, kept behind a GC handle, and
// checked for being alive (one cheap managed call) on every use; it is searched for again only after the
// game destroys it (a scene reload), and at most twice a second while there is no map at all.
//
// Everything here is for the Unity owner thread.
//
// Linking: the implementation is pgs_scene_cache.cpp, declared weak below. A fixture that builds a single
// feature file without it still links, and every helper then does the plain thing (search each time, no
// faster search method, no per-frame rule), which is what the feature did before the cache existed.
//
// Ported from the upstream v0.3.12 release (scene_cache.h, commit bd69110) with the mechanical
// renames pgr_ -> pgs_ and Pgr -> Pgs. No behaviour change: the header alone degrades
// gracefully to the plain search.
#ifndef PGS_SCENE_CACHE_H
#define PGS_SCENE_CACHE_H
#include "runtime_bootstrap.h"
#include <dlfcn.h>

// ---- implemented in pgs_scene_cache.cpp (weak: may be absent) ------------------------------------------
// 1 = answered through the cache (*out is the live context, or nullptr when no map scene is loaded);
// 0 = the cache cannot work in this process (runtime not bootstrapped): the caller searches itself.
int pgs_scene_cache_map(void *map_class, void *find_method, void **out) __attribute__((weak));
void *pgs_scene_cache_find_all_method() __attribute__((weak));
void *pgs_scene_cache_shared_base(void *a, void *b) __attribute__((weak));
unsigned long long pgs_scene_cache_generation() __attribute__((weak));
void pgs_scene_cache_pulse() __attribute__((weak));
bool pgs_scene_cache_claim() __attribute__((weak));
void pgs_scene_cache_mark() __attribute__((weak));

// The search the cache replaces: UnityEngine.Object.FindObjectOfType(typeof(map_class)), no caching.
inline void *pgs_scene_plain_map(void *map_class, void *find_method) {
  static PgsBootBinding boot{};
  static void *type_get_object = nullptr;
  if (!map_class || !find_method) return nullptr;
  if (!type_get_object) {
    const auto *api = static_cast<const PgsBootApi *>(pgs_runtime_bootstrap_api(1));
    PgsBootBinding fresh{};
    fresh.version = 1; fresh.size = sizeof(fresh);
    if (!api || api->snapshot(&fresh) != 0 || !fresh.handle || !fresh.meta.class_get_type || !fresh.runtime.runtime_invoke) return nullptr;
    void *symbol = dlsym(fresh.handle, "il2cpp_type_get_object");
    if (!symbol) return nullptr;
    boot = fresh; type_get_object = symbol;
  }
  void *type = reinterpret_cast<void *(*)(void *)>(boot.meta.class_get_type)(map_class);
  void *type_object = type ? reinterpret_cast<void *(*)(void *)>(type_get_object)(type) : nullptr;
  if (!type_object) return nullptr;
  void *args[] = {type_object}, *exception = nullptr;
  void *found = reinterpret_cast<void *(*)(void *, void *, void **, void **)>(boot.runtime.runtime_invoke)(find_method, nullptr, args, &exception);
  return exception ? nullptr : found;
}

// `map_class` is the MapSceneContext class and `find_method` is UnityEngine.Object.FindObjectOfType(Type),
// both as the caller's metadata resolved them. Returns the live context, or nullptr when the map scene is
// not loaded.
inline void *pgs_scene_map(void *map_class, void *find_method) {
  void *found = nullptr;
  if (pgs_scene_cache_map && pgs_scene_cache_map(map_class, find_method, &found)) return found;
  return pgs_scene_plain_map(map_class, find_method);
}
// For a caller with its own runtime bindings: true when the cache answered (see pgs_scene_cache_map),
// false when the caller should run its own search.
inline bool pgs_scene_map_cached(void *map_class, void *find_method, void **out) {
  return pgs_scene_cache_map && pgs_scene_cache_map(map_class, find_method, out) != 0;
}
// Changes whenever the cache loses the map scene or finds a new one. A feature that keeps a list of that
// scene's objects between frames compares it to drop the list after a scene reload.
inline unsigned long long pgs_scene_generation() { return pgs_scene_cache_generation ? pgs_scene_cache_generation() : 0; }
// UnityEngine.Object.FindObjectsByType(Type, FindObjectsSortMode), or nullptr when this game build does not
// have it. Called with {type object, pointer to an int32 0 (FindObjectsSortMode.None)} it returns the same
// active objects as FindObjectsOfType(Type) without sorting them, which measured about 40% faster; the
// order is unspecified. A caller that gets nullptr keeps using its own FindObjectsOfType.
inline void *pgs_scene_find_all_method() { return pgs_scene_cache_find_all_method ? pgs_scene_cache_find_all_method() : nullptr; }
// The nearest class both `a` and `b` derive from, when that class is one of the game's own (below
// UnityEngine.MonoBehaviour); nullptr when they only meet at a Unity base class. One scene search for it
// returns both kinds of object.
inline void *pgs_scene_shared_base(void *a, void *b) { return pgs_scene_cache_shared_base ? pgs_scene_cache_shared_base(a, b) : nullptr; }
// One heavy scene search per frame. Several features list scene objects on their own timers, and each
// listing costs milliseconds; when two came due in the same frame that frame paid for both. The host
// calls pgs_scene_pulse() at the start of each frame's work; a periodic scan calls pgs_scene_claim() just
// before searching and, when it returns false, simply tries again on the next frame. pgs_scene_mark()
// records a search by code that cannot defer. Without a pulse (host fixtures) every claim succeeds.
inline void pgs_scene_pulse() { if (pgs_scene_cache_pulse) pgs_scene_cache_pulse(); }
inline bool pgs_scene_claim() { return pgs_scene_cache_claim ? pgs_scene_cache_claim() : true; }
inline void pgs_scene_mark() { if (pgs_scene_cache_mark) pgs_scene_cache_mark(); }
#endif
