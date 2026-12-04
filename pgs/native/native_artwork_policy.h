#pragma once
#include <cmath>
#include <cstdint>
#include <cstddef>
#include <limits>
#include "native_artwork.h"

namespace pgs_artwork {
constexpr int kEdge = 512;
constexpr size_t kBytes = 1024u*1024u;
constexpr uint32_t kMagic = 0x32524150u; // PAR2, little endian; exact named identity follows header.
constexpr size_t kHeader = 28;
constexpr size_t kNameMax = 96;
// Both keys point to the same typed catalog locations (2220, 2221).
// The primary address is the logical key; the GUID remains the wire identity.
constexpr char kExplorerDeviceAddress[]="softsfida_device_map";
constexpr char kExplorerDeviceGuid[]="37d25b9bd408745ed91fcecaa87e51c0";
enum class ExplorerAddress { unavailable, primary, guid };
template<class Validate> ExplorerAddress choose_explorer_address(Validate validate){
    if(validate(ExplorerAddress::primary))return ExplorerAddress::primary;
    if(validate(ExplorerAddress::guid))return ExplorerAddress::guid;
    return ExplorerAddress::unavailable;
}
constexpr size_t kFrameMax = kHeader+kNameMax+kBytes;
struct Rect { float x,y,w,h; };
struct Crop { int32_t x,y,w,h; };
struct Color { float r,g,b,a; };
struct Bounds { float l,t,r,b; };
struct ExplorerLayout { Bounds background,icon; };
static_assert(sizeof(ExplorerLayout)==32,"Layout wire format");
inline bool valid_bounds(Bounds b,int w,int h){
    return std::isfinite(b.l)&&std::isfinite(b.t)&&std::isfinite(b.r)&&std::isfinite(b.b)&&
        b.l>=0&&b.t>=0&&b.r<=w&&b.b<=h&&b.r-b.l>=1&&b.b-b.t>=1;
}
inline bool valid_outcome_text(const std::vector<uint16_t> &s){
    if(s.empty()||s.size()>120)return false;
    for(size_t i=0;i<s.size();++i){
        uint16_t c=s[i];
        if(c<32||c==127||c=='<'||c=='>')return false;
        if(c>=0xd800&&c<=0xdbff){
            if(++i>=s.size()||s[i]<0xdc00||s[i]>0xdfff)return false;
        }else if(c>=0xdc00&&c<=0xdfff)return false;
    }
    return true;
}
inline bool fresh_outcome(uint64_t now,uint64_t sample){return sample&&now>=sample&&now-sample<=600;}
inline bool outcome_detail_matches(uint64_t native_serial,uint64_t visual_serial,uint64_t native_sample,uint64_t java_sample,
                                   int native_kind,int java_kind,bool native_success,bool java_success){
    return native_serial>0&&native_serial==visual_serial&&native_sample>0&&java_sample>=native_sample&&java_sample-native_sample<=250&&
           (native_kind==1||native_kind==2)&&native_kind==java_kind&&native_success==java_success;
}
inline bool current_visual_lease(uint64_t epoch,uint64_t serial,uint64_t until,uint64_t ack,uint64_t ack_until,
                                uint64_t generation,uint64_t current_serial,uint64_t now,uint64_t sample){
    return epoch>0&&epoch==generation&&serial>0&&serial==current_serial&&serial==ack&&
           now<until&&now<ack_until&&fresh_outcome(now,sample);
}
inline bool same_handoff_identity(const void *expected_controller,const void *expected_group,
                                  const void *live_controller,const void *live_group){
    return expected_controller&&expected_group&&expected_controller==live_controller&&expected_group==live_group;
}
inline bool valid_reward_xp(int xp){return xp>=0&&xp<=10000000;}
struct CaptureRewardTotals {int xp=-1,candy=-1,xl=-1,dust=-1,family=0;};
inline int bounded_score_sum(const std::vector<int32_t>& rows,int limit){
    if(rows.empty()||rows.size()>64||limit<0)return -1;
    int64_t total=0;
    for(int32_t n:rows){if(n<0)return -1;total+=n;if(total>limit)return -1;}
    return int(total);
}
// SetScores in the original 0.439.0 sums positive Exp rows, adds the
// TempEvoScoreInfo XP once, and accumulates Stardust along those same rows.
// The legacy Mega fields are not an independent additional reward.
inline int capture_xp(const std::vector<int32_t>& exp,int temp_bonus,int legacy_bonus){
    int total=bounded_score_sum(exp,10000000);
    if(total<0||!valid_reward_xp(temp_bonus)||!valid_reward_xp(legacy_bonus)||
       (legacy_bonus!=0&&legacy_bonus!=temp_bonus)||temp_bonus>10000000-total)return -1;
    return total+temp_bonus;
}
inline int capture_dust(const std::vector<int32_t>& exp,const std::vector<int32_t>& dust){
    if(exp.size()!=dust.size()||bounded_score_sum(exp,10000000)<0)return -1;
    for(size_t i=0;i<exp.size();i++)if(exp[i]==0&&dust[i]!=0)return -1;
    return bounded_score_sum(dust,10000000);
}
inline int capture_candy(const std::vector<int32_t>& rows,int temp_bonus,int legacy_bonus){
    // The original UI stores temporary-evolution candy in a separate field.
    // Do not claim an aggregate for bonus-bearing responses without its
    // subsequent roll-up proof. Ordinary candy remains an exact sum.
    if(temp_bonus!=0||legacy_bonus!=0)return -1;
    return bounded_score_sum(rows,100000);
}
inline bool has_capture_rewards(CaptureRewardTotals r){
    return r.dust>0||(r.family>0&&(r.candy>0||r.xl>0));
}
// Basic inventory rewards, not a total of the entire server loot response.
// Categories are local receipt indices, translated to the runtime enum names.
struct RewardNotice {int item=0,count=0,category=0;};
constexpr size_t kRewardRows=8;
constexpr int kRewardTotal=40;
// Resolve each optional literal independently. One missing enum member
// must not invalidate the other supported inventory items or stickers.
inline bool add_reward_item_id(std::vector<int32_t>& ids,int32_t id){
    if(id<=0||id>100000)return false;
    for(auto existing:ids)if(existing==id)return true;
    ids.push_back(id);return true;
}
inline bool distinct_reward_sources(const void *normal,const void *bonus,const void *team){
    return (!normal||normal!=bonus)&&(!normal||normal!=team)&&(!bonus||bonus!=team);
}
inline bool valid_reward_row(RewardNotice r){
    return r.item>0&&r.item<=100000&&r.count>0&&r.count<=20&&r.category>=0&&r.category<=2;
}
inline bool valid_reward_batch(const std::vector<RewardNotice>& rows){
    if(rows.empty()||rows.size()>kRewardRows)return false;
    int total=0;
    for(size_t i=0;i<rows.size();i++){
        const auto r=rows[i];
        if(!valid_reward_row(r))return false;
        total+=r.count;
        if(total>kRewardTotal)return false;
        for(size_t j=0;j<i;j++)if(rows[j].item==r.item&&rows[j].category==r.category)return false;
    }
    return true;
}
inline bool append_reward(std::vector<RewardNotice>& rows,RewardNotice next){
    if(!valid_reward_row(next))return false;
    auto candidate=rows;
    bool merged=false;
    for(auto &r:candidate)if(r.item==next.item&&r.category==next.category){
        r.count+=next.count;merged=true;break;
    }
    if(!merged)candidate.push_back(next);
    if(!valid_reward_batch(candidate))return false;
    rows.swap(candidate);return true;
}
// Sticker ids are opaque asset identifiers, never display strings or URLs.
struct StickerNotice {std::vector<uint16_t> id;int count=0;};
struct SpecialSpinRewards {std::vector<StickerNotice> stickers;bool gift=false;float egg_km=0;};
inline bool valid_sticker_id(const std::vector<uint16_t>& id){
    if(id.empty()||id.size()>96)return false;
    for(auto c:id)if(!((c>='a'&&c<='z')||(c>='A'&&c<='Z')||(c>='0'&&c<='9')||c=='_'||c=='-'||c=='.'))return false;
    return true;
}
inline bool valid_stickers(const std::vector<StickerNotice>& rows){
    if(rows.size()>4)return false;
    int total=0;
    for(size_t i=0;i<rows.size();i++){
        if(!valid_sticker_id(rows[i].id)||rows[i].count<1||rows[i].count>20)return false;
        total+=rows[i].count;if(total>20)return false;
        for(size_t j=0;j<i;j++)if(rows[j].id==rows[i].id)return false;
    }
    return true;
}
inline bool append_sticker(std::vector<StickerNotice>& rows,const StickerNotice& next){
    if(!valid_sticker_id(next.id)||next.count<1||next.count>20)return false;
    auto copy=rows;bool merged=false;
    for(auto &r:copy)if(r.id==next.id){r.count+=next.count;merged=true;break;}
    if(!merged)copy.push_back(next);
    if(!valid_stickers(copy))return false;
    rows.swap(copy);return true;
}
inline float reward_egg_distance(double target,double start){
    if(!std::isfinite(target)||!std::isfinite(start)||start<0||target<=start||
       target>1000000||start>1000000)return 0;
    // Original GatherBubbleData casts both fields to Single before subtraction.
    float km=float(target)-float(start);
    return std::isfinite(km)&&km>=.5f&&km<=50.f?km:0;
}
inline bool has_special_spin_rewards(const SpecialSpinRewards& r){
    return r.gift||(std::isfinite(r.egg_km)&&r.egg_km>=.5f&&r.egg_km<=50.f)||
           (!r.stickers.empty()&&valid_stickers(r.stickers));
}
inline bool valid_outcome_name(const std::vector<uint16_t> &name){
    if(name.empty()||name.size()>40||!valid_outcome_text(name))return false;
    for(uint16_t c:name)if(c==0x2028||c==0x2029||(c>=0x202a&&c<=0x202e)||(c>=0x2066&&c<=0x2069))return false;
    return true;
}
inline std::vector<uint16_t> outcome_text(const std::vector<uint16_t>&base,const std::vector<uint16_t>&name,int xp,bool success){
    std::vector<uint16_t> out=base;
    auto append=[&](const std::vector<uint16_t>&value){
        if(!value.empty()&&out.size()+3+value.size()<=120){out.insert(out.end(),{32,0xb7,32});out.insert(out.end(),value.begin(),value.end());}
    };
    if(valid_outcome_name(name))append(name);
    if(success&&xp>0&&valid_reward_xp(xp)){
        std::string suffix="+"+std::to_string(xp)+" XP";
        append(std::vector<uint16_t>(suffix.begin(),suffix.end()));
    }
    return out;
}
inline bool valid_toast_parameters(float duration,float offset,float scale){
    return std::isfinite(duration)&&duration>=.2f&&duration<=5.f&&
           std::isfinite(offset)&&std::fabs(offset)<=512&&std::isfinite(scale)&&scale>=.25f&&scale<=3.f;
}
inline bool valid_handoff_slot(Bounds b,int w,int h){
    return w>0&&h>0&&w<=16384&&h<=16384&&valid_bounds(b,w,h)&&b.r-b.l<=w*.4f&&b.b-b.t<=h*.4f;
}
inline bool same_handoff_slot(Bounds a,Bounds b){
    return std::fabs(a.l-b.l)<=.25f&&std::fabs(a.t-b.t)<=.25f&&std::fabs(a.r-b.r)<=.25f&&std::fabs(a.b-b.b)<=.25f;
}
struct GroupPresentation{float alpha;bool interactable,raycasts;};
inline bool available_group(GroupPresentation s){return s.alpha==1.f&&s.interactable&&s.raycasts;}
inline bool suppressed_group(GroupPresentation s){return s.alpha==0.f&&!s.interactable&&!s.raycasts;}
enum GroupWrite : unsigned { WRITE_ALPHA=1, WRITE_INTERACTABLE=2, WRITE_RAYCASTS=4 };
inline unsigned restore_group(unsigned written,GroupPresentation current,bool visible){
    // Native Show/Hide owns the group when logically hidden. Only restore
    // values we attempted to change and that still match our suppression.
    if(!visible)return 0;
    return written&((current.alpha==0.f?WRITE_ALPHA:0u)|
        (!current.interactable?WRITE_INTERACTABLE:0u)|(!current.raycasts?WRITE_RAYCASTS:0u));
}
// A successful host fixture or readable sprite is NOT evidence that the
// original prefab's physics, callbacks, renderer and lifetime are isolated.
// Keep the candidate compiled but do not activate a clone until that device
// evidence has been reviewed for the exact supported original prefab.
constexpr bool kPulsePrefabRuntimeValidated=false;
inline bool pulse_allowed(bool wanted,bool owner_ack,bool source_inactive,bool original_playing,bool prefab_validated){
    return wanted&&owner_ack&&source_inactive&&!original_playing&&prefab_validated;
}
inline bool pulse_budget(float duration,int max_particles,int sub_emitters){
    return std::isfinite(duration)&&duration>0&&duration<=60&&max_particles>0&&max_particles<=4096&&sub_emitters==0;
}
inline bool valid_explorer_layout(ExplorerLayout v,int w,int h){
    if(w<1||h<1||w>16384||h>16384||!valid_bounds(v.background,w,h)||!valid_bounds(v.icon,w,h))return false;
    const auto a=v.background,b=v.icon;
    return a.r-a.l<=w*.4f&&a.b-a.t<=h*.4f&&b.l>=a.l&&b.t>=a.t&&b.r<=a.r&&b.b<=a.b;
}
static_assert(sizeof(Color)==16 && sizeof(Rect)==16, "Unity value ABI");
inline bool integer(float f){return std::isfinite(f)&&std::floor(f)==f;}
inline bool crop(Rect texture,Rect logical,int tw,int th,Crop &out){
    if(tw<=0||th<=0||tw>8192||th>8192||
       !integer(texture.x)||!integer(texture.y)||!integer(texture.w)||!integer(texture.h)||
       texture.x<0||texture.y<0||texture.w<1||texture.h<1||texture.w>kEdge||texture.h>kEdge||
       texture.w!=logical.w||texture.h!=logical.h||
       texture.x+texture.w>tw||texture.y+texture.h>th)return false;
    out={int32_t(texture.x),int32_t(texture.y),int32_t(texture.w),int32_t(texture.h)};return true;
}
inline uint8_t channel(float f){return uint8_t(std::lround(std::fmin(1.f,std::fmax(0.f,f))*255.f));}
inline bool color_unit(Color c){
    return std::isfinite(c.r)&&std::isfinite(c.g)&&std::isfinite(c.b)&&std::isfinite(c.a)&&
        c.r>=0&&c.r<=1&&c.g>=0&&c.g<=1&&c.b>=0&&c.b<=1&&c.a>=0&&c.a<=1;
}
inline bool color_equal(Color a,Color b){
    constexpr float eps=0.0001f;
    return color_unit(a)&&color_unit(b)&&std::fabs(a.r-b.r)<eps&&std::fabs(a.g-b.g)<eps&&
        std::fabs(a.b-b.b)<eps&&std::fabs(a.a-b.a)<eps;
}
// The active and inactive fields were traced to the original 0.439.0
// button's Graphic.color setter. Reject a changed palette/layout; never
// substitute a synthetic circle or copy the official device's active state.
inline bool explorer_palette(Color active,Color inactive,Color current){
    return color_equal(active,{1.f,1.f,1.f,.8f})&&
        color_equal(inactive,{.2f,.2f,.2f,.6f})&&
        (color_equal(current,active)||color_equal(current,inactive));
}
inline bool pixels(const Color *src,size_t count,uint8_t *dst,size_t size,const Color *tint=nullptr){
    if(!src||!dst||count==0||count>kBytes/4||size!=count*4||(tint&&!color_unit(*tint)))return false;
    for(size_t i=0;i<count;i++){
        Color c=src[i];
        if(!std::isfinite(c.r)||!std::isfinite(c.g)||!std::isfinite(c.b)||!std::isfinite(c.a))return false;
        if(tint){c.r*=tint->r;c.g*=tint->g;c.b*=tint->b;c.a*=tint->a;}
        const uint8_t a=channel(c.a);dst[i*4+3]=a;
        dst[i*4]=a?channel(c.r):0;dst[i*4+1]=a?channel(c.g):0;dst[i*4+2]=a?channel(c.b):0;
    }
    return true;
}
inline void put32(std::vector<uint8_t> &b,size_t offset,uint32_t n){
    for(unsigned i=0;i<4;i++)b[offset+i]=uint8_t(n>>(8*i));
}
// The 0.439.0 catalog has this exact map-device identity; do not accept
// an inventory item, another wearable, a badge or a translated name.
inline bool explorer_device_name(const uint16_t *name,int32_t length){
    constexpr char expected[]="softsfida_device_map";
    if(!name||length!=int32_t(sizeof(expected)-1))return false;
    for(int32_t i=0;i<length;i++)if(name[i]!=uint16_t(expected[i]))return false;
    return true;
}
// Candidate catalog identities must match the actual displayed badge Sprite;
// the catalog alone does not prove a badge's visual role or state indexing.
inline bool explorer_badge_name(int state,const uint16_t *name,int32_t length){
    const char *expected=state==0?"softSfida_OFF":state==1?"softSfida_ON":state==2?"softSfida_PAUSE":nullptr;
    if(!expected||!name||length<=0)return false;
    int32_t n=0;while(expected[n])++n;
    if(n!=length)return false;
    for(int32_t i=0;i<length;i++)if(name[i]!=uint16_t(expected[i]))return false;
    return true;
}
inline bool valid_badge_rect(Bounds b){
    return std::isfinite(b.l)&&std::isfinite(b.t)&&std::isfinite(b.r)&&std::isfinite(b.b)&&
        b.l>=-1.f&&b.t>=-1.f&&b.r<=2.f&&b.b<=2.f&&
        b.r>b.l&&b.b>b.t&&b.r-b.l<=1.f&&b.b-b.t<=1.f;
}
// Two native static marker layers are accepted only as a bounded composition.
inline bool valid_marker_box(Bounds b,int w,int h){
    return valid_bounds(b,w,h)&&b.r-b.l<=512.f&&b.b-b.t<=512.f&&
           b.r-b.l<=w*.4f&&b.b-b.t<=h*.4f;
}
inline bool valid_marker_layer(Bounds b){
    return std::isfinite(b.l)&&std::isfinite(b.t)&&std::isfinite(b.r)&&std::isfinite(b.b)&&
           b.l>=0&&b.t>=0&&b.r<=1&&b.b<=1&&b.r>b.l&&b.b>b.t;
}
inline bool valid_marker_anchor(float x,float y){
    return std::isfinite(x)&&std::isfinite(y)&&x>=-1.f&&x<=2.f&&y>=-1.f&&y<=2.f;
}
inline bool pokemon_marker_height(float offset,float height,float ground,float scale,float &out){
    if(!std::isfinite(offset)||!std::isfinite(height)||!std::isfinite(ground)||!std::isfinite(scale)||
       std::fabs(offset)>100||height<=0||height>100||std::fabs(ground)>100||scale<=0||scale>100)return false;
    float y=offset+(height+ground)*scale;
    if(!std::isfinite(y)||std::fabs(y)>1000)return false;
    out=y;return true;
}
// Observed native bafx: identity on screen; outside, clamp the viewport
// anchors and turn about the measured pivot. Android uses the opposite sign.
inline bool marker_direction(double x,double y,int w,int h,PgsExplorerTargetProjection &out){
    if(w<1||h<1||w>16384||h>16384||!std::isfinite(x)||!std::isfinite(y)||
       std::fabs(x)>1000||std::fabs(y)>1000)return false;
    bool off=x<0||x>1||y<0||y>1;
    double angle=off?-std::atan2(x*w-w/2,y*h-h/2)*180.0/3.14159265358979323846:0;
    out={w,h,std::fmax(0.,std::fmin(1.,x)),std::fmax(0.,std::fmin(1.,y)),angle,off};
    return std::isfinite(angle);
}
inline bool valid_marker_radial(Bounds b,float width,float height,int origin,int clockwise){
    if(!valid_marker_layer(b)||!std::isfinite(width)||!std::isfinite(height)||
       width<1||height<1||origin<0||origin>3||(clockwise!=0&&clockwise!=1))return false;
    const float w=(b.r-b.l)*width,h=(b.b-b.t)*height;
    return w>=1&&h>=1&&std::fabs(w-h)<=.25f;
}
inline bool valid_marker_pair(Bounds a,Bounds b){
    return valid_marker_layer(a)&&valid_marker_layer(b)&&
           std::fmin(a.l,b.l)<=.001f&&std::fmin(a.t,b.t)<=.001f&&
           std::fmax(a.r,b.r)>=.999f&&std::fmax(a.b,b.b)>=.999f;
}
inline bool valid_key(const Key &k){
    if(k.name.size()>kNameMax)return false;
    for(char c:k.name)if(!((c>='a'&&c<='z')||(c>='A'&&c<='Z')||(c>='0'&&c<='9')||c=='_'||c=='-'))return false;
    switch(k.kind){
        case ITEM: case SOUVENIR: case EFFECT_BANNER:return k.id>0&&k.id<=100000&&k.flags==0&&k.name.empty();
        case RAID_EGG:return k.id>0&&k.id<=100000&&k.flags==0&&k.name.empty();
        case SPECIES_BASE:return k.id>0&&k.id<=1025&&k.flags==0&&k.name.empty();
        case TYPE:return k.id>0&&k.id<=18&&k.flags>=0&&k.flags<=3&&k.name.empty();
        case EGG:case EGG_IN_INCUBATOR:return k.id>0&&k.id<=100&&k.flags==0&&k.name.empty();
        case BUDDY_EMOTION:return k.id>=0&&k.id<=100&&k.flags==0&&k.name.empty();
        case EXPLORER_MAP_DEVICE:return k.id==0&&k.flags==0&&k.name==kExplorerDeviceGuid;
        case BEST_BUDDY:case EXPLORER_MAP_LAYOUT:case EXPLORER_TARGET_ART:return k.id==0&&k.flags==0&&k.name.empty();
        case EXPLORER_MAP_BACKGROUND:return k.id==0&&(k.flags==0||k.flags==1)&&k.name.empty();
        case EXPLORER_MAP_BADGE:return k.id==0&&k.flags>=0&&k.flags<=2&&k.name.empty();
        case GYM_BADGE:return k.id>=0&&k.id<=4&&k.flags==0&&k.name.empty();
        case QUEST_ICON:return k.id==0&&k.flags==0&&!k.name.empty();
        case BADGE:return k.id>=0&&k.id<=4&&k.flags==0&&!k.name.empty();
        default:return false;
    }
}
}
