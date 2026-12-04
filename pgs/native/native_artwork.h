#pragma once
#include <cstdint>
#include <string>
#include <vector>

// Artwork has its own mailbox: never consumes the gameplay action queue.
// Only the Unity owner may call tick/stop; the host submits/drains plain bytes.
namespace pgs_artwork {
enum Kind : int32_t { ITEM=1, SPECIES_BASE=2, TYPE=3, EGG=4, EGG_IN_INCUBATOR=5,
    BUDDY_EMOTION=6, BEST_BUDDY=7, SOUVENIR=8, GYM_BADGE=9, QUEST_ICON=10,
    BADGE=11, EFFECT_BANNER=12, RAID_EGG=13, EXPLORER_MAP_DEVICE=14, EXPLORER_MAP_BACKGROUND=15, EXPLORER_MAP_LAYOUT=16, EXPLORER_MAP_BADGE=17, EXPLORER_TARGET_ART=18 };
struct Key {
    int32_t kind=0, id=0, flags=0;
    std::string name;
};
bool valid(const Key&);
bool start(uint64_t epoch);
bool submit(uint64_t epoch, const Key&);
bool take(uint64_t epoch, std::vector<uint8_t>&);
void reset(uint64_t epoch);
// Separate presentation-only lease; no game actions or pointers cross JNI.
bool explorer_handoff(uint64_t epoch,bool wanted,int width,int height,float left,float top,float right,float bottom,bool pulse=false);
// One bounded, confirmed result notice; no native UI calls on the submitter.
bool explorer_outcome(uint64_t epoch,uint64_t serial,uint64_t sampled,const std::vector<uint16_t> &text,int kind=0,bool success=false);
}
// Optional owner-thread visual projection, independent of the gameplay marker ABI.
struct PgsExplorerTargetProjection { int width=0,height=0;double x=0,y=0,angle=0;bool offscreen=false; };
bool pgs_native_explorer_marker_project(void *target,bool spin,PgsExplorerTargetProjection *out);
// Synchronous, owner-only, read-only presentation receipt from an already resolved response.
void pgs_native_explorer_outcome_detail(void *response,void *target,void *bag,bool spin,bool success,uint64_t result_serial);
void pgs_native_artwork_tick(uint64_t tid, const void *metadata);
void pgs_native_artwork_stop(uint64_t tid);
