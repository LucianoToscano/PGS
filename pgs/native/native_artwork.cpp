#include "native_artwork_policy.h"
#include "runtime_bootstrap.h"
#include "runtime_metadata.h"
#include "shared_metadata.h"
#include <cstring>
#include <dlfcn.h>
#include <initializer_list>
#include <mutex>
#include <time.h>
#include <unistd.h>
#include <utility>

// Native HUD observer is optional in isolated source fixtures.
bool pgs_map_hud_visible() __attribute__((weak));
namespace {
using namespace pgs_artwork;
std::mutex mailbox;
uint64_t generation=0;
bool pending=false, running=false;
Key queued;
std::vector<uint8_t> result;
// Mailbox intent and acknowledgement are protected by the existing short lock.
// Only the Unity owner thread can hold or mutate the presentation lease.
struct HandoffIntent {uint64_t epoch=0,serial=0,until=0;int w=0,h=0;Bounds slot{};bool pulse=false;};
HandoffIntent handoff_intent;
uint64_t handoff_serial=0,handoff_ack=0,handoff_ack_until=0;
struct HandoffLease {uint64_t epoch=0,serial=0;uintptr_t view=0,controller=0,group=0,particles=0;uint64_t next_geometry=0;unsigned writes=0;};
struct PulseLease {uintptr_t object=0,particles=0;uint64_t serial=0;};
PulseLease pulse_lease;
uint64_t pulse_retry=0;
HandoffLease handoff_lease;
uint64_t handoff_retry=0;
struct OutcomeIntent {uint64_t epoch=0,lease=0,serial=0,sample=0;std::vector<uint16_t> text;std::vector<RewardNotice> rewards;CaptureRewardTotals capture;SpecialSpinRewards special;};
OutcomeIntent outcome_intent;
struct OutcomeDetail {uint64_t epoch=0,lease=0,sample=0,result_serial=0;int kind=0;bool success=false;int xp=-1;std::vector<uint16_t> name;std::vector<RewardNotice> rewards;CaptureRewardTotals capture;SpecialSpinRewards special;};
OutcomeDetail outcome_detail;
uint64_t outcome_seen=0;
struct OutcomeLease {uintptr_t receipt=0;uint64_t until=0;};
OutcomeLease outcome_lease;
// Set only after an original marker's measured anchor has been acquired.
// Owner thread only; bridge epoch comparison revokes stale evidence.
uint64_t marker_geometry_epoch=0;
struct Work { uint64_t epoch=0; Key key; uintptr_t request=0; uint64_t deadline=0; int explorerFailure=1; };
Work work;
PgsBootBinding boot{};
uint64_t owner=0, next_tick=0;
bool bound=false, inside=false;
struct Failed {};
void check(bool b){if(!b)throw Failed{};}
template<class T> T fn(void *p){check(p!=nullptr);return reinterpret_cast<T>(p);}
void *symbol(const char *name){std::string s="il2cpp_";s+=name;return dlsym(boot.handle,s.c_str());}
uint64_t now_ms(){timespec t{};if(clock_gettime(CLOCK_BOOTTIME,&t))return 0;return uint64_t(t.tv_sec)*1000+t.tv_nsec/1000000;}
void *klass(void *o){check(o!=nullptr);return fn<void*(*)(void*)>(boot.runtime.object_get_class)(o);}
std::string name_of(const void *t){
    check(t!=nullptr);char *s=fn<char*(*)(const void*)>(boot.meta.type_get_name)(t);
    check(s!=nullptr);struct Free{char *p;~Free(){reinterpret_cast<void(*)(void*)>(boot.meta.mem_free)(p);}} guard{s};
    check(strnlen(s,512)<512);return s;
}
bool same_type(const std::string &a,const char *b){
    if(a==b)return true;
    const std::string expected=b;
    size_t i=expected.find(char(96));
    if(i==std::string::npos||i+2>=expected.size()||expected[i+1]!='1'||expected[i+2]!='<')return false;
    return a==expected.substr(0,i)+expected.substr(i+2);
}
void *class_of(const char *ns,const char *name){
    const auto *api=static_cast<const PGS_MetaApi*>(pgs_runtime_metadata_api(1));
    PGS_MetaClassQuery q{};q.version=1;q.size=sizeof(q);q.name_space=ns;q.name=name;
    q.canonical_match=PGS_MD_MATCH_EXACT;
    PGS_MetaClassResult r{};check(api&&api->resolve_class(&q,&r)==0&&r.klass);
    return const_cast<void*>(r.klass);
}
bool exact(void *o,const char *ns,const char *name){return o&&klass(o)==class_of(ns,name);}
bool assignable(void *k,void *o){return k&&o&&fn<bool(*)(void*,void*)>(boot.meta.class_is_assignable_from)(k,klass(o));}
struct Root {
    uintptr_t h=0;
    explicit Root(void *p=nullptr,bool pin=false){
        if(p){h=fn<uintptr_t(*)(void*,int)>(boot.runtime.gchandle_new)(p,pin?1:0);check(h!=0);}
    }
    Root(const Root&)=delete;Root& operator=(const Root&)=delete;
    ~Root(){if(h)reinterpret_cast<void(*)(uintptr_t)>(boot.runtime.gchandle_free)(h);}
    void *get()const{return h?fn<void*(*)(uintptr_t)>(boot.runtime.gchandle_get_target)(h):nullptr;}
    uintptr_t detach(){auto v=h;h=0;return v;}
};
void *invoke(void *method,void *receiver,void **args=nullptr){
    check(method!=nullptr);void *exception=nullptr;
    void *v=fn<void*(*)(void*,void*,void**,void**)>(boot.runtime.runtime_invoke)(method,receiver,args,&exception);
    check(!exception);return v;
}
void *method(void *k,const char *n,const char *ret,std::initializer_list<const char*> params,bool stat=false){
    for(unsigned depth=0;k&&depth<16;depth++,k=fn<void*(*)(void*)>(symbol("class_get_parent"))(k)){
        void *iter=nullptr,*found=nullptr;
        unsigned count=0;
        while(void *m=fn<void*(*)(void*,void**)>(boot.meta.class_get_methods)(k,&iter)){
            check(++count<=4096);
            const char *name=fn<const char*(*)(void*)>(boot.meta.method_get_name)(m);
            if(!name||strcmp(name,n)||fn<unsigned(*)(void*)>(boot.meta.method_get_param_count)(m)!=params.size()||
               fn<bool(*)(void*)>(boot.meta.method_is_generic)(m))continue;
            uint32_t impl=0;auto f=fn<uint32_t(*)(void*,uint32_t*)>(boot.meta.method_get_flags)(m,&impl);
            if(((f&16)!=0)!=stat||fn<void*(*)(void*)>(boot.meta.method_get_class)(m)!=k)continue;
            auto rt=fn<const void*(*)(void*)>(boot.meta.method_get_return_type)(m);
            if(!rt||fn<bool(*)(const void*)>(symbol("type_is_byref"))(rt)||!same_type(name_of(rt),ret))continue;
            unsigned i=0;bool match=true;
            for(const auto *want:params){
                auto p=fn<const void*(*)(void*,unsigned)>(boot.meta.method_get_param)(m,i++);
                if(!p||fn<bool(*)(const void*)>(symbol("type_is_byref"))(p)||!same_type(name_of(p),want)){match=false;break;}
            }
            if(match){check(!found);found=m;}
        }
        if(found)return found;
    }
    return nullptr;
}
void *get(void *obj,const char *n,const char *ret){return invoke(method(klass(obj),n,ret,{}),obj);}
template<class T>T unbox(void *o,const char *ns,const char *n){
    check(exact(o,ns,n));
    int alignment=0;check(fn<int(*)(void*,int*)>(boot.meta.class_value_size)(klass(o),&alignment)==int(sizeof(T)));
    auto p=fn<void*(*)(void*)>(boot.runtime.object_unbox)(o);check(p!=nullptr);T v;memcpy(&v,p,sizeof(v));return v;
}
bool boolean(void *o,const char *n){return unbox<uint8_t>(get(o,n,"System.Boolean"),"System","Boolean")!=0;}
bool enum_literal(void *obj,const char *ns,const char *name,const char *literal){
    if(!exact(obj,ns,name))return false;
    auto k=klass(obj);
    check(fn<bool(*)(void*)>(boot.meta.class_is_enum)(k)&&
          name_of(fn<const void*(*)(void*)>(boot.meta.class_enum_basetype)(k))=="System.Int32");
    auto f=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(k,literal);
    check(f&&(fn<int(*)(void*)>(boot.meta.field_get_flags)(f)&0x8050)==0x8050);
    int32_t value=0;fn<void(*)(void*,void*)>(boot.runtime.field_static_get_value)(f,&value);
    return unbox<int32_t>(obj,ns,name)==value;
}
void validate_four_floats(void *k,const char *a,const char *b,const char *c,const char *d){
    size_t first=0,index=0;
    for(const char *name:{a,b,c,d}){
        auto f=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(k,name);
        check(f&&!(fn<int(*)(void*)>(boot.meta.field_get_flags)(f)&16)&&
              name_of(fn<const void*(*)(void*)>(boot.meta.field_get_type)(f))=="System.Single");
        auto offset=fn<size_t(*)(void*)>(boot.meta.field_get_offset)(f);
        if(index==0){first=offset;check(first==0||first==16);}
        check(offset==first+index*4);++index;
    }
    int alignment=0;check(fn<int(*)(void*,int*)>(boot.meta.class_value_size)(k,&alignment)==16);
}
void *field(void *o,const char *n){
    auto f=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(klass(o),n);
    check(f&&!(fn<int(*)(void*)>(boot.meta.field_get_flags)(f)&16));return f;
}
void *ref_field(void *o,const char *n){
    auto f=field(o,n);
    auto t=fn<const void*(*)(void*)>(boot.meta.field_get_type)(f);
    check(t&&!fn<bool(*)(const void*)>(symbol("type_is_byref"))(t));
    auto k=fn<void*(*)(const void*)>(boot.meta.class_from_type)(t);
    int kind=fn<int(*)(const void*)>(symbol("type_get_type"))(t);
    check(k&&(kind==0x12||kind==0x15)&&!fn<bool(*)(void*)>(boot.meta.class_is_valuetype)(k));
    void *v=nullptr;fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(o,f,&v);return v;
}
bool bool_field(void *o,const char *n){
    auto f=field(o,n);check(name_of(fn<const void*(*)(void*)>(boot.meta.field_get_type)(f))=="System.Boolean");
    uint8_t v=0;fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(o,f,&v);return v!=0;
}
void *service(const PgsSharedMetadataOutput &md,const char *ns,const char *n){
    using namespace pgs_shared_meta;
    auto handle=[&](unsigned i){void *p=const_cast<void*>(md.opt_handles[i]);check(p!=nullptr);return p;};
    auto type_obj=[&](void *k){return fn<void*(*)(void*)>(symbol("type_get_object"))(fn<void*(*)(void*)>(boot.meta.class_get_type)(k));};
    Root type(type_obj(handle(H_IL_MAP)));check(type.get()!=nullptr);void *args[]={type.get()};
    Root map(invoke(handle(H_IL_FIND_M),nullptr,args));if(!map.get())return nullptr;
    Root container(invoke(handle(H_IL_CONTAINER_M),map.get()));if(!container.get())return nullptr;
    void *want_class=class_of(ns,n);Root want(type_obj(want_class));check(want.get()!=nullptr);void *resolve[]={want.get()};
    void *obj=invoke(handle(H_IL_RESOLVE_M),container.get(),resolve);
    check(!obj||assignable(want_class,obj));return obj;
}
bool enum_value(const void *t,int32_t value){
    auto k=fn<void*(*)(const void*)>(boot.meta.class_from_type)(t);
    check(k&&fn<bool(*)(void*)>(boot.meta.class_is_enum)(k));
    check(name_of(fn<const void*(*)(void*)>(boot.meta.class_enum_basetype)(k))=="System.Int32");
    void *iter=nullptr;unsigned n=0;
    while(void *f=fn<void*(*)(void*,void**)>(symbol("class_get_fields"))(k,&iter)){
        check(++n<=2048);
        if((fn<int(*)(void*)>(boot.meta.field_get_flags)(f)&0x8050)!=0x8050)continue;
        int32_t actual=0;fn<void(*)(void*,void*)>(boot.runtime.field_static_get_value)(f,&actual);
        if(actual==value)return true;
    }
    return false;
}
// Explorer geometry, background and badge routes read the existing native button.
// The device sprite itself is independently requested by its exact catalog GUID.
bool read_sprite(void *sprite,Crop &r,std::vector<uint8_t> &bytes,const Color *tint=nullptr);
bool unity_alive(void *o){
    if(!o)return false;
    void *a[]={o};
    auto object=class_of("UnityEngine","Object");
    return unbox<uint8_t>(invoke(method(object,"op_Implicit","System.Boolean",{"UnityEngine.Object"},true),nullptr,a),"System","Boolean")!=0;
}
Color explorer_color_field(void *view,const char *name){
    auto f=field(view,name);
    check(name_of(fn<const void*(*)(void*)>(boot.meta.field_get_type)(f))=="UnityEngine.Color");
    Color c{};
    fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(view,f,&c);
    check(color_unit(c));return c;
}
struct Vec2{float x,y;};
struct Vec3{float x,y,z;};
void validate_vector(void *k,std::initializer_list<const char*> fields){
    size_t first=0,i=0;
    for(auto n:fields){
        auto f=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(k,n);
        check(f&&!(fn<int(*)(void*)>(boot.meta.field_get_flags)(f)&16)&&
              name_of(fn<const void*(*)(void*)>(boot.meta.field_get_type)(f))=="System.Single");
        auto offset=fn<size_t(*)(void*)>(boot.meta.field_get_offset)(f);
        if(!i){first=offset;check(first==0||first==16);}
        check(offset==first+4*i++);
    }
    int alignment=0;check(fn<int(*)(void*,int*)>(boot.meta.class_value_size)(k,&alignment)==int(4*fields.size()));
}
bool image_enum_literal(void *value,const char *literal){
    check(value!=nullptr);
    auto type_class=klass(value);
    check(fn<bool(*)(void*)>(boot.meta.class_is_enum)(type_class)&&
          name_of(fn<const void*(*)(void*)>(boot.meta.class_enum_basetype)(type_class))=="System.Int32");
    auto simple=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(type_class,literal);
    check(simple&&(fn<int(*)(void*)>(boot.meta.field_get_flags)(simple)&0x8050)==0x8050);
    int32_t simple_value=0,current_type=0;
    fn<void(*)(void*,void*)>(boot.runtime.field_static_get_value)(simple,&simple_value);
    int alignment=0;check(fn<int(*)(void*,int*)>(boot.meta.class_value_size)(type_class,&alignment)==sizeof(int32_t));
    auto raw=fn<void*(*)(void*)>(boot.runtime.object_unbox)(value);
    check(raw!=nullptr);memcpy(&current_type,raw,sizeof(current_type));
    return current_type==simple_value;
}
bool image_type(void *image,const char *literal){
    Root type_value(get(image,"get_type","UnityEngine.UI.Image.Type"));
    return image_enum_literal(type_value.get(),literal)&&!boolean(image,"get_useSpriteMesh");
}
bool simple_image(void *image){return image_type(image,"Simple");}
bool radial_image(void *image){
    if(!image_type(image,"Filled"))return false;
    Root method_value(get(image,"get_fillMethod","UnityEngine.UI.Image.FillMethod"));
    return image_enum_literal(method_value.get(),"Radial360");
}
void *explorer_image(void *view,const char *name){
    auto f=field(view,name);
    check(name_of(fn<const void*(*)(void*)>(boot.meta.field_get_type)(f))=="UnityEngine.UI.Image");
    return ref_field(view,name);
}
Bounds explorer_bounds(void *image,int h,void *expected_sprite=nullptr,bool addressable=false,bool radial=false){
    check((exact(image,"UnityEngine.UI","Image")||(addressable&&exact(image,"UnityEngine.UI","AddressablesImage")))&&unity_alive(image)&&
          (radial?radial_image(image):simple_image(image)));
    Root canvas(get(image,"get_canvas","UnityEngine.Canvas"));
    check(exact(canvas.get(),"UnityEngine","Canvas")&&unity_alive(canvas.get()));
    Root root_canvas(get(canvas.get(),"get_rootCanvas","UnityEngine.Canvas"));
    check(exact(root_canvas.get(),"UnityEngine","Canvas")&&unity_alive(root_canvas.get()));
    Root mode(get(root_canvas.get(),"get_renderMode","UnityEngine.RenderMode"));
    check(enum_literal(mode.get(),"UnityEngine","RenderMode","ScreenSpaceOverlay"));
    Root rt(get(image,"get_rectTransform","UnityEngine.RectTransform"));
    check(exact(rt.get(),"UnityEngine","RectTransform")&&unity_alive(rt.get()));
    Root sprite(get(image,"get_overrideSprite","UnityEngine.Sprite"));
    check(exact(sprite.get(),"UnityEngine","Sprite")&&unity_alive(sprite.get())&&
          (!expected_sprite||sprite.get()==expected_sprite));
    validate_four_floats(class_of("UnityEngine","Rect"),"m_XMin","m_YMin","m_Width","m_Height");
    Root pixel_rect(get(image,"GetPixelAdjustedRect","UnityEngine.Rect"));
    Rect r=unbox<Rect>(pixel_rect.get(),"UnityEngine","Rect");
    check(std::isfinite(r.x)&&std::isfinite(r.y)&&std::isfinite(r.w)&&std::isfinite(r.h)&&r.w>0&&r.h>0);
    if(boolean(image,"get_preserveAspect")){
        Root sprite_rect(get(sprite.get(),"get_rect","UnityEngine.Rect"));
        Rect s=unbox<Rect>(sprite_rect.get(),"UnityEngine","Rect");
        check(std::isfinite(s.w)&&std::isfinite(s.h)&&s.w>0&&s.h>0&&
              std::fabs((r.w/r.h)/(s.w/s.h)-1.f)<.001f);
    }
    validate_vector(class_of("UnityEngine","Vector3"),{"x","y","z"});
    validate_vector(class_of("UnityEngine","Vector2"),{"x","y"});
    auto transform=method(klass(rt.get()),"TransformPoint","UnityEngine.Vector3",{"UnityEngine.Vector3"});
    auto project=method(class_of("UnityEngine","RectTransformUtility"),"WorldToScreenPoint","UnityEngine.Vector2",
                        {"UnityEngine.Camera","UnityEngine.Vector3"},true);
    Vec3 local[4]={{r.x,r.y,0},{r.x,r.y+r.h,0},{r.x+r.w,r.y+r.h,0},{r.x+r.w,r.y,0}};
    Vec2 p[4]{};
    for(int i=0;i<4;i++){
        void *args[]={&local[i]};
        Root world(invoke(transform,rt.get(),args));
        Vec3 v=unbox<Vec3>(world.get(),"UnityEngine","Vector3");
        check(std::isfinite(v.x)&&std::isfinite(v.y)&&std::isfinite(v.z));
        void *screen_args[]={nullptr,&v};
        Root screen(invoke(project,nullptr,screen_args));
        p[i]=unbox<Vec2>(screen.get(),"UnityEngine","Vector2");
        check(std::isfinite(p[i].x)&&std::isfinite(p[i].y));
    }
    // Reject rotated, skewed or mirrored rectangles rather than inventing geometry.
    check(std::fabs(p[0].x-p[1].x)<.25f&&std::fabs(p[2].x-p[3].x)<.25f&&
          std::fabs(p[0].y-p[3].y)<.25f&&std::fabs(p[1].y-p[2].y)<.25f&&
          p[2].x>p[0].x&&p[1].y>p[0].y);
    return {p[0].x,float(h)-p[1].y,p[2].x,float(h)-p[0].y};
}
// Exact class, unique live object, never a guessed UI label.
void *unique_live_visual(const char *ns,const char *name,bool diagnose=false){
    auto stage=[&](int value){if(diagnose)work.explorerFailure=value;};
    stage(24);
    auto object=class_of("UnityEngine","Object");
    auto button=class_of(ns,name);
    Root type(fn<void*(*)(void*)>(symbol("type_get_object"))(fn<void*(*)(void*)>(boot.meta.class_get_type)(button)));
    check(type.get()!=nullptr);
    stage(25);
    void *args[]={type.get()};
    Root arr(invoke(method(object,"FindObjectsOfType","UnityEngine.Object[]",{"System.Type"},true),nullptr,args),true);
    check(arr.get()!=nullptr);
    stage(28);
    auto ak=klass(arr.get());
    check(fn<int(*)(void*)>(symbol("class_get_rank"))(ak)==1&&
          fn<void*(*)(void*)>(symbol("class_get_element_class"))(ak)==object);
    auto length=fn<uintptr_t(*)(void*)>(symbol("array_length"))(arr.get());
    if(length!=1){stage(length==0?26:27);check(false);}
    check(fn<uint32_t(*)(void*)>(symbol("array_get_byte_length"))(arr.get())==sizeof(void*));
    auto offset=fn<uint32_t(*)()>(symbol("array_object_header_size"))();
    check(offset>=16&&offset<=128&&offset%alignof(void*)==0);
    void *entry=nullptr;
    memcpy(&entry,static_cast<const uint8_t*>(arr.get())+offset,sizeof(entry));
    stage(29);
    Root view(entry);
    check(view.get()&&klass(view.get())==button&&unity_alive(view.get()));
    return view.get();
}
void *explorer_button(bool diagnose=false){return unique_live_visual("Niantic.Holoholo.UI","SoftSfidaMapButton",diagnose);}
bool read_explorer(const Key &key,Crop &crop,std::vector<uint8_t> &bytes){
    work.explorerFailure=3;
    Root view(explorer_button(true));
    work.explorerFailure=4;
    check(unity_alive(view.get())&&boolean(view.get(),"get_IsVisible"));
    if(key.kind==EXPLORER_MAP_BACKGROUND){
        // Exact serialized Image, not a guessed sprite name.
        work.explorerFailure=5;
        Root image(explorer_image(view.get(),"background"));
        check(exact(image.get(),"UnityEngine.UI","Image")&&unity_alive(image.get())&&simple_image(image.get()));
        validate_four_floats(class_of("UnityEngine","Color"),"r","g","b","a");
        work.explorerFailure=6;
        const Color active=explorer_color_field(view.get(),"dzxj");
        const Color inactive=explorer_color_field(view.get(),"dzxk");
        const Color current=unbox<Color>(get(image.get(),"get_color","UnityEngine.Color"),"UnityEngine","Color");
        check(explorer_palette(active,inactive,current));
        const Color tint=key.flags==1?active:inactive;
        Root sprite(get(image.get(),"get_overrideSprite","UnityEngine.Sprite"));
        check(exact(sprite.get(),"UnityEngine","Sprite")&&unity_alive(sprite.get()));
        return read_sprite(sprite.get(),crop,bytes,&tint);
    }
    check(key.kind==EXPLORER_MAP_LAYOUT||key.kind==EXPLORER_MAP_BADGE);
    work.explorerFailure=7;
    Root sprite(get(view.get(),"get_CurrentIconSprite","UnityEngine.Sprite"));
    check(exact(sprite.get(),"UnityEngine","Sprite")&&unity_alive(sprite.get()));
    Root name(get(sprite.get(),"get_name","System.String"),true);
    check(exact(name.get(),"System","String"));
    const int32_t length=fn<int32_t(*)(void*)>(symbol("string_length"))(name.get());
    const uint16_t *chars=fn<const uint16_t*(*)(void*)>(symbol("string_chars"))(name.get());
    check(explorer_device_name(chars,length));
    if(key.kind==EXPLORER_MAP_BADGE){
        work.explorerFailure=14;
        Root badge(explorer_image(view.get(),"badge"));
        check(exact(badge.get(),"UnityEngine.UI","Image")&&unity_alive(badge.get())&&
              boolean(badge.get(),"get_isActiveAndEnabled")&&simple_image(badge.get()));
        Root badge_sprite(get(badge.get(),"get_overrideSprite","UnityEngine.Sprite"));
        check(exact(badge_sprite.get(),"UnityEngine","Sprite")&&unity_alive(badge_sprite.get()));
        Root badge_name(get(badge_sprite.get(),"get_name","System.String"),true);
        check(exact(badge_name.get(),"System","String"));
        const int32_t n=fn<int32_t(*)(void*)>(symbol("string_length"))(badge_name.get());
        const uint16_t *p=fn<const uint16_t*(*)(void*)>(symbol("string_chars"))(badge_name.get());
        check(explorer_badge_name(key.flags,p,n));
        auto screen=class_of("UnityEngine","Screen");
        Root width(invoke(method(screen,"get_width","System.Int32",{},true),nullptr));
        Root height(invoke(method(screen,"get_height","System.Int32",{},true),nullptr));
        int w=unbox<int32_t>(width.get(),"System","Int32"),h=unbox<int32_t>(height.get(),"System","Int32");
        check(w>0&&h>0&&w<=16384&&h<=16384);
        Root bg(explorer_image(view.get(),"background"));
        Bounds base=explorer_bounds(bg.get(),h),box=explorer_bounds(badge.get(),h,badge_sprite.get());
        check(valid_bounds(base,w,h)&&valid_bounds(box,w,h)&&base.r-base.l<=w*.4f&&base.b-base.t<=h*.4f);
        float bw=base.r-base.l,bh=base.b-base.t;
        Bounds rel{(box.l-base.l)/bw,(box.t-base.t)/bh,(box.r-base.l)/bw,(box.b-base.t)/bh};
        check(valid_badge_rect(rel));
        validate_four_floats(class_of("UnityEngine","Color"),"r","g","b","a");
        Color tint=unbox<Color>(get(badge.get(),"get_color","UnityEngine.Color"),"UnityEngine","Color");
        check(color_unit(tint)&&tint.a>0);
        std::vector<uint8_t> rgba;
        check(read_sprite(badge_sprite.get(),crop,rgba,&tint)&&crop.w<=256&&crop.h<=256);
        check(unity_alive(view.get())&&boolean(view.get(),"get_IsVisible"));
        // Typed badge envelope: viewport + measured relative rectangle + original RGBA.
        bytes.resize(24);
        put32(bytes,0,uint32_t(w));put32(bytes,4,uint32_t(h));
        const float values[]={rel.l,rel.t,rel.r,rel.b};
        for(size_t i=0;i<4;i++){uint32_t bits=0;memcpy(&bits,&values[i],4);put32(bytes,8+i*4,bits);}
        bytes.insert(bytes.end(),rgba.begin(),rgba.end());
        return true;
    }
    if(key.kind==EXPLORER_MAP_LAYOUT){
        work.explorerFailure=13;
        auto screen=class_of("UnityEngine","Screen");
        Root width(invoke(method(screen,"get_width","System.Int32",{},true),nullptr));
        Root height(invoke(method(screen,"get_height","System.Int32",{},true),nullptr));
        int w=unbox<int32_t>(width.get(),"System","Int32"),h=unbox<int32_t>(height.get(),"System","Int32");
        check(w>0&&h>0&&w<=16384&&h<=16384);
        Root bg(explorer_image(view.get(),"background"));
        Root icon(explorer_image(view.get(),"icon"));
        ExplorerLayout v{explorer_bounds(bg.get(),h),explorer_bounds(icon.get(),h,sprite.get())};
        check(valid_explorer_layout(v,w,h)&&unity_alive(view.get())&&boolean(view.get(),"get_IsVisible"));
        // A layout packet is eight little-endian float32 values, not an image.
        const float values[]={v.background.l,v.background.t,v.background.r,v.background.b,
                              v.icon.l,v.icon.t,v.icon.r,v.icon.b};
        bytes.resize(sizeof(values));
        for(size_t i=0;i<8;i++){uint32_t bits=0;memcpy(&bits,&values[i],4);put32(bytes,i*4,bits);}
        crop={0,0,w,h};return true;
    }
    return false; // Device art never depends on a live button or its getter.
}
// Exact metadata chain: BaseInteractiveMapButton.animIconVisibilityController
// -> MapGridIconAnimVisibilityController.canvasGroup. This lease is distinct
// from the read-only sprite routes and never calls the game's visibility or
// activation setters, OnClick, SetActive, Dismiss or Bluetooth operations.
void *handoff_ref(void *obj,void *declaring,const char *name,const char *type){
    check(assignable(declaring,obj));
    auto f=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(declaring,name);
    check(f&&!(fn<int(*)(void*)>(boot.meta.field_get_flags)(f)&16)&&
          name_of(fn<const void*(*)(void*)>(boot.meta.field_get_type)(f))==type);
    void *v=nullptr;fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(obj,f,&v);return v;
}
void *handoff_target(uintptr_t h){return h?fn<void*(*)(uintptr_t)>(boot.runtime.gchandle_get_target)(h):nullptr;}
GroupPresentation group_state(void *g){
    return {unbox<float>(get(g,"get_alpha","System.Single"),"System","Single"),
            boolean(g,"get_interactable"),boolean(g,"get_blocksRaycasts")};
}
void group_alpha(void *g,float v){
    void *a[]={&v};invoke(method(klass(g),"set_alpha","System.Void",{"System.Single"}),g,a);
}
void group_flag(void *g,const char *name,bool v){
    uint8_t b=v?1:0;void *a[]={&b};invoke(method(klass(g),name,"System.Void",{"System.Boolean"}),g,a);
}
bool same_or_child(void *component,void *root_transform){
    Root tr(get(component,"get_transform","UnityEngine.Transform"));
    check(assignable(class_of("UnityEngine","Transform"),tr.get())&&unity_alive(tr.get()));
    if(tr.get()==root_transform)return true;
    void *a[]={root_transform};
    return unbox<uint8_t>(invoke(method(klass(tr.get()),"IsChildOf","System.Boolean",{"UnityEngine.Transform"}),tr.get(),a),"System","Boolean")!=0;
}
// Exact source receipt: PgpMapMarkerGuiController selects its SoftSfida
// center graphic in Configure. Both MarkPokemon and MarkPokestop enter the
// same marker presentation routine. Borrow only already visible native art;
// never call Configure, MarkPokemon, MarkPokestop, ClearTarget or UpdateTime.
void *marker_center_image(void *root){
    auto component=class_of("UnityEngine","Component");
    auto graphic=class_of("UnityEngine.UI","Graphic");
    Root type(fn<void*(*)(void*)>(symbol("type_get_object"))(fn<void*(*)(void*)>(boot.meta.class_get_type)(graphic)));
    check(type.get()!=nullptr);
    uint8_t inactive=0;void *args[]={type.get(),&inactive};
    Root arr(invoke(method(klass(root),"GetComponentsInChildren","UnityEngine.Component[]",{"System.Type","System.Boolean"}),root,args),true);
    check(arr.get()!=nullptr);
    auto k=klass(arr.get());
    check(fn<int(*)(void*)>(symbol("class_get_rank"))(k)==1&&
          fn<void*(*)(void*)>(symbol("class_get_element_class"))(k)==component&&
          fn<uintptr_t(*)(void*)>(symbol("array_length"))(arr.get())==1&&
          fn<uint32_t(*)(void*)>(symbol("array_get_byte_length"))(arr.get())==sizeof(void*));
    auto offset=fn<uint32_t(*)()>(symbol("array_object_header_size"))();
    check(offset>=16&&offset<=128&&offset%alignof(void*)==0);
    void *v=nullptr;memcpy(&v,static_cast<const uint8_t*>(arr.get())+offset,sizeof(v));
    Root image(v);
    check((exact(image.get(),"UnityEngine.UI","Image")||exact(image.get(),"UnityEngine.UI","AddressablesImage"))&&unity_alive(image.get()));
    return image.get();
}
Vec2 marker_transform_screen(void *transform,Vec3 point){
    void *world_args[]={&point};
    Root world(invoke(method(klass(transform),"TransformPoint","UnityEngine.Vector3",{"UnityEngine.Vector3"}),transform,world_args));
    Vec3 p=unbox<Vec3>(world.get(),"UnityEngine","Vector3");
    check(std::isfinite(p.x)&&std::isfinite(p.y)&&std::isfinite(p.z));
    void *args[]={nullptr,&p};
    return unbox<Vec2>(invoke(method(class_of("UnityEngine","RectTransformUtility"),"WorldToScreenPoint","UnityEngine.Vector2",{"UnityEngine.Camera","UnityEngine.Vector3"},true),nullptr,args),"UnityEngine","Vector2");
}
bool marker_anchor(void *indicator,Bounds box,int w,int h,float &x,float &y){
    validate_vector(class_of("UnityEngine","Vector3"),{"x","y","z"});
    validate_vector(class_of("UnityEngine","Vector2"),{"x","y"});
    Vec2 a=unbox<Vec2>(get(indicator,"get_anchorMin","UnityEngine.Vector2"),"UnityEngine","Vector2");
    Vec2 b=unbox<Vec2>(get(indicator,"get_anchorMax","UnityEngine.Vector2"),"UnityEngine","Vector2");
    Vec2 p=marker_transform_screen(indicator,{0,0,0});
    if(!std::isfinite(a.x)||!std::isfinite(a.y)||!std::isfinite(b.x)||!std::isfinite(b.y)||
       a.x<0||a.x>1||a.y<0||a.y>1||std::fabs(a.x-b.x)>.0001f||std::fabs(a.y-b.y)>.0001f||
       std::fabs(p.x-a.x*w)>.5f||std::fabs(p.y-a.y*h)>.5f)return false;
    x=(p.x-box.l)/(box.r-box.l);y=(h-p.y-box.t)/(box.b-box.t);
    return valid_marker_anchor(x,y);
}
bool marker_can_rotate(void *controller,void *indicator,void *back,void *center,void *radial){
    Root rotator(handoff_ref(controller,klass(controller),"rotator","UnityEngine.RectTransform"));
    check(exact(rotator.get(),"UnityEngine","RectTransform")&&unity_alive(rotator.get())&&
          same_or_child(rotator.get(),indicator)&&same_or_child(back,rotator.get())&&same_or_child(center,rotator.get())&&
          (!radial||same_or_child(radial,rotator.get())));
    Vec2 a=marker_transform_screen(indicator,{0,0,0}),b=marker_transform_screen(rotator.get(),{0,0,0});
    check(std::fabs(a.x-b.x)<=.25f&&std::fabs(a.y-b.y)<=.25f);
    Root parent(get(rotator.get(),"get_parent","UnityEngine.Transform"));
    check(assignable(class_of("UnityEngine","Transform"),parent.get())&&unity_alive(parent.get()));
    // Only uniform, axis-aligned parent transforms permit equivalent rotation
    // of the measured pixels in Android. Never guess another pivot.
    Vec2 o=marker_transform_screen(parent.get(),{0,0,0}),px=marker_transform_screen(parent.get(),{1,0,0}),
         py=marker_transform_screen(parent.get(),{0,1,0});
    float sx=px.x-o.x,sy=py.y-o.y;
    return std::isfinite(sx)&&std::isfinite(sy)&&sx>0&&sy>0&&
           std::fabs(px.y-o.y)<.001f&&std::fabs(py.x-o.x)<.001f&&std::fabs(sx-sy)<.001f*std::fmax(sx,sy);
}
struct MarkerLayer {Bounds box{};Crop crop{};int depth=0;std::vector<uint8_t> rgba;};
MarkerLayer marker_layer(void *image,int w,int h,bool radial=false){
    check(unity_alive(image)&&boolean(image,"get_isActiveAndEnabled")&&(radial?radial_image(image):simple_image(image)));
    Root renderer(get(image,"get_canvasRenderer","UnityEngine.CanvasRenderer"));
    check(exact(renderer.get(),"UnityEngine","CanvasRenderer")&&unity_alive(renderer.get())&&
          !boolean(renderer.get(),"get_cull")&&!boolean(renderer.get(),"get_hasRectClipping"));
    Root material(get(image,"get_material","UnityEngine.Material"));
    Root standard(get(image,"get_defaultMaterial","UnityEngine.Material"));
    check(exact(material.get(),"UnityEngine","Material")&&unity_alive(material.get())&&material.get()==standard.get());
    Root sprite(get(image,"get_overrideSprite","UnityEngine.Sprite"));
    check(exact(sprite.get(),"UnityEngine","Sprite")&&unity_alive(sprite.get()));
    MarkerLayer layer;
    layer.box=explorer_bounds(image,h,sprite.get(),true,radial);
    check(valid_marker_box(layer.box,w,h));
    layer.depth=unbox<int32_t>(get(image,"get_depth","System.Int32"),"System","Int32");
    check(layer.depth>=0);
    validate_four_floats(class_of("UnityEngine","Color"),"r","g","b","a");
    const Color color=unbox<Color>(get(image,"get_color","UnityEngine.Color"),"UnityEngine","Color");
    check(color_unit(color)&&color.a>0&&read_sprite(sprite.get(),layer.crop,layer.rgba,&color)&&
          layer.crop.w<=256&&layer.crop.h<=256);
    return layer;
}
bool read_explorer_marker(Crop &crop,std::vector<uint8_t> &bytes){
    // Source must already be a live SoftSfida presentation. The original
    // accessory's alternate graphic and any unsupported hierarchy are rejected.
    Root controller(unique_live_visual("Niantic.Holoholo.Pgp","PgpMapMarkerGuiController"));
    check(boolean(controller.get(),"get_IsVisible"));
    auto k=klass(controller.get());
    Root soft(handoff_ref(controller.get(),k,"softSfidaCenterGraphic","UnityEngine.GameObject"));
    Root physical(handoff_ref(controller.get(),k,"sfidaCenterGraphic","UnityEngine.GameObject"));
    Root indicator(handoff_ref(controller.get(),k,"indicator","UnityEngine.RectTransform"));
    Root backdrop(handoff_ref(controller.get(),k,"backdrop","UnityEngine.UI.AddressablesImage"));
    check(exact(soft.get(),"UnityEngine","GameObject")&&exact(physical.get(),"UnityEngine","GameObject")&&
          soft.get()!=physical.get()&&unity_alive(soft.get())&&unity_alive(physical.get())&&
          boolean(soft.get(),"get_activeInHierarchy")&&!boolean(physical.get(),"get_activeInHierarchy")&&
          exact(indicator.get(),"UnityEngine","RectTransform")&&unity_alive(indicator.get())&&
          exact(backdrop.get(),"UnityEngine.UI","AddressablesImage")&&unity_alive(backdrop.get()));
    Root center(marker_center_image(soft.get()));
    check(center.get()!=backdrop.get()&&same_or_child(center.get(),indicator.get())&&same_or_child(backdrop.get(),indicator.get()));
    Root cc(get(center.get(),"get_canvas","UnityEngine.Canvas"));
    Root bc(get(backdrop.get(),"get_canvas","UnityEngine.Canvas"));
    check(exact(cc.get(),"UnityEngine","Canvas")&&unity_alive(cc.get())&&cc.get()==bc.get());
    auto screen=class_of("UnityEngine","Screen");
    Root width(invoke(method(screen,"get_width","System.Int32",{},true),nullptr));
    Root height(invoke(method(screen,"get_height","System.Int32",{},true),nullptr));
    int w=unbox<int32_t>(width.get(),"System","Int32"),h=unbox<int32_t>(height.get(),"System","Int32");
    check(w>0&&h>0&&w<=16384&&h<=16384);
    MarkerLayer a=marker_layer(backdrop.get(),w,h),b=marker_layer(center.get(),w,h);
    check(a.depth<b.depth); // original backdrop must draw first
    Bounds box{std::fmin(a.box.l,b.box.l),std::fmin(a.box.t,b.box.t),std::fmax(a.box.r,b.box.r),std::fmax(a.box.b,b.box.b)};
    check(valid_marker_box(box,w,h));
    float bw=box.r-box.l,bh=box.b-box.t;
    auto relative=[&](Bounds x){return Bounds{(x.l-box.l)/bw,(x.t-box.t)/bh,(x.r-box.l)/bw,(x.b-box.t)/bh};};
    Bounds ar=relative(a.box),br=relative(b.box);
    check(valid_marker_pair(ar,br)&&unity_alive(controller.get())&&boolean(controller.get(),"get_IsVisible")&&
          boolean(soft.get(),"get_activeInHierarchy")&&!boolean(physical.get(),"get_activeInHierarchy"));
    // Optional third layer is the original timer sprite and its verified
    // fill configuration, never a captured progress fraction from another target.
    // A missing/unsupported timer must not invalidate the static base.
    MarkerLayer timer;Bounds tr{};int origin=0,clockwise=0;bool has_timer=false;
    try{
        Root timer_root(handoff_ref(controller.get(),k,"timerRoot","UnityEngine.GameObject"));
        Root radial(handoff_ref(controller.get(),k,"timeLeftRadial","UnityEngine.UI.AddressablesImage"));
        check(exact(timer_root.get(),"UnityEngine","GameObject")&&unity_alive(timer_root.get())&&
              boolean(timer_root.get(),"get_activeInHierarchy")&&exact(radial.get(),"UnityEngine.UI","AddressablesImage")&&
              unity_alive(radial.get())&&radial.get()!=backdrop.get()&&radial.get()!=center.get()&&
              same_or_child(radial.get(),indicator.get()));
        Root rc(get(radial.get(),"get_canvas","UnityEngine.Canvas"));
        check(rc.get()==cc.get()&&radial_image(radial.get()));
        origin=unbox<int32_t>(get(radial.get(),"get_fillOrigin","System.Int32"),"System","Int32");
        clockwise=boolean(radial.get(),"get_fillClockwise")?1:0;
        const float observed=unbox<float>(get(radial.get(),"get_fillAmount","System.Single"),"System","Single");
        check(std::isfinite(observed)&&observed>=0&&observed<=1);
        timer=marker_layer(radial.get(),w,h,true);tr=relative(timer.box);
        // Supported draw order is backdrop -> timer -> center.
        check(a.depth<timer.depth&&timer.depth<b.depth&&valid_marker_radial(tr,bw,bh,origin,clockwise));
        has_timer=true;
    }catch(...){has_timer=false;}
    float anchor_x=0,anchor_y=0;bool has_anchor=false,can_rotate=false;
    try{has_anchor=marker_anchor(indicator.get(),box,w,h,anchor_x,anchor_y);}catch(...){has_anchor=false;}
    if(has_anchor){
        try{
            Root radial(has_timer?handoff_ref(controller.get(),k,"timeLeftRadial","UnityEngine.UI.AddressablesImage"):nullptr);
            can_rotate=marker_can_rotate(controller.get(),indicator.get(),backdrop.get(),center.get(),radial.get());
        }catch(...){can_rotate=false;}
    }
    // Original images plus measured relative rectangles, bounded as a unit.
    bytes.resize(12);
    auto write_float=[&](size_t at,float f){uint32_t bits=0;memcpy(&bits,&f,4);put32(bytes,at,bits);};
    write_float(0,bw);write_float(4,bh);put32(bytes,8,has_timer?3:2);
    auto append=[&](const MarkerLayer &layer,Bounds r){
        size_t at=bytes.size();bytes.resize(at+24);
        write_float(at,r.l);write_float(at+4,r.t);write_float(at+8,r.r);write_float(at+12,r.b);
        put32(bytes,at+16,uint32_t(layer.crop.w));put32(bytes,at+20,uint32_t(layer.crop.h));
        bytes.insert(bytes.end(),layer.rgba.begin(),layer.rgba.end());
    };
    append(a,ar);append(b,br);
    if(has_timer){
        const size_t at=bytes.size();bytes.resize(at+8);
        put32(bytes,at,uint32_t(origin));put32(bytes,at+4,uint32_t(clockwise));append(timer,tr);
    }
    if(has_anchor){
        size_t at=bytes.size();bytes.resize(at+16);
        put32(bytes,at,0x314f4547u);write_float(at+4,anchor_x);write_float(at+8,anchor_y);put32(bytes,at+12,can_rotate?1:0);
    }
    check(bytes.size()<=kBytes);
    if(has_anchor)marker_geometry_epoch=work.epoch;
    crop={0,0,w,h};return true;
}
void *visual_interface_call(void *obj,void *declaring,const char *name,const char *ret,
                            std::initializer_list<const char*> params={},void **args=nullptr){
    check(assignable(declaring,obj));
    auto m=method(declaring,name,ret,params);
    check(m!=nullptr);
    auto impl=fn<void*(*)(void*,void*)>(symbol("object_get_virtual_method"))(obj,m);
    return invoke(impl,obj,args);
}
float visual_float_field(void *obj,const char *name){
    auto f=field(obj,name);
    check(name_of(fn<const void*(*)(void*)>(boot.meta.field_get_type)(f))=="System.Single");
    float v=0;fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(obj,f,&v);
    check(std::isfinite(v));return v;
}
std::string visual_enum_field(void *obj,const char *name,int32_t &value){
    auto f=field(obj,name);
    auto t=fn<const void*(*)(void*)>(boot.meta.field_get_type)(f);
    auto k=fn<void*(*)(const void*)>(boot.meta.class_from_type)(t);
    int align=0;
    check(k&&fn<bool(*)(void*)>(boot.meta.class_is_enum)(k)&&
          fn<int(*)(void*,int*)>(boot.meta.class_value_size)(k,&align)==4&&
          name_of(fn<const void*(*)(void*)>(boot.meta.class_enum_basetype)(k))=="System.Int32");
    fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(obj,f,&value);
    check(enum_value(t,value));return name_of(t);
}
bool project_explorer_target(void *target,bool spin,PgsExplorerTargetProjection &out){
    // These are read-only equivalents of the original baft geometry paths.
    // The target is already rooted by the caller. No native marker controller
    // action, server request, setter, discovery or retention of game objects.
    Root ctrl(unique_live_visual("Niantic.Holoholo.Pgp","PgpMapMarkerGuiController"));
    auto k=klass(ctrl.get());
    Root rig(handoff_ref(ctrl.get(),k,"czov","Niantic.Holoholo.CameraRig.ICameraRig"));
    Root camera(visual_interface_call(rig.get(),class_of("Niantic.Holoholo.Cameras","ICameraStack"),"get_MainCamera","UnityEngine.Camera"));
    check(exact(camera.get(),"UnityEngine","Camera")&&unity_alive(camera.get())&&unity_alive(target));
    validate_vector(class_of("UnityEngine","Vector3"),{"x","y","z"});
    Vec3 point{};
    if(spin){
        auto iface=class_of("Niantic.Holoholo.Map","IMapPlace");
        point=unbox<Vec3>(visual_interface_call(target,iface,"get_MapPlaceLocalPosition","UnityEngine.Vector3"),"UnityEngine","Vector3");
        point.y=visual_float_field(ctrl.get(),"pokestopMarkerOffset");
        check(std::fabs(point.y)<=100);
    }else{
        auto iface=class_of("Niantic.Holoholo.Map","IMapPokemon");
        Root transform(visual_interface_call(target,iface,"get_transform","UnityEngine.Transform"));
        Root holo(visual_interface_call(target,iface,"get_HoloCharacter","Niantic.Holoholo.Assets.Character.HoloCharacter"));
        Root display(visual_interface_call(target,iface,"get_PokemonDisplay","Holoholo.Rpc.PokemonDisplayProto"));
        int32_t id=unbox<int32_t>(visual_interface_call(target,iface,"get_PokemonId","System.Int32"),"System","Int32");
        check(assignable(class_of("UnityEngine","Transform"),transform.get())&&unity_alive(transform.get())&&
              assignable(class_of("Niantic.Holoholo.Assets.Character","HoloCharacter"),holo.get())&&unity_alive(holo.get())&&
              exact(display.get(),"Holoholo.Rpc","PokemonDisplayProto")&&id>0&&id<=100000);
        int32_t form=0,temp=0,modifier=0;
        auto form_type=visual_enum_field(display.get(),"Form",form);
        auto temp_type=visual_enum_field(display.get(),"CurrentTempEvolution",temp);
        auto modifier_type=visual_enum_field(display.get(),"BreadModeEnum",modifier);
        Root scale_service(handoff_ref(ctrl.get(),k,"czow","Niantic.Holoholo.Assets.Character.IPokemonScaleService"));
        void *args[]={&id,&form,&temp,&modifier};
        Root cylinder(visual_interface_call(scale_service.get(),class_of("Niantic.Holoholo.Assets.Character","IPokemonScaleService"),
            "CameraCylinder","Niantic.Holoholo.Assets.Character.CameraCylinder",
            {"System.Int32",form_type.c_str(),temp_type.c_str(),modifier_type.c_str()},args));
        validate_vector(class_of("Niantic.Holoholo.Assets.Character","CameraCylinder"),{"radiusM","heightM","groundM"});
        Vec3 size=unbox<Vec3>(cylinder.get(),"Niantic.Holoholo.Assets.Character","CameraCylinder");
        float scale=unbox<float>(get(holo.get(),"get_OriginWorldScale","System.Single"),"System","Single");
        point=unbox<Vec3>(get(transform.get(),"get_position","UnityEngine.Vector3"),"UnityEngine","Vector3");
        check(pokemon_marker_height(visual_float_field(ctrl.get(),"pokemonMarkerOffset"),size.y,size.z,scale,point.y));
    }
    check(std::isfinite(point.x)&&std::isfinite(point.y)&&std::isfinite(point.z));
    auto screen=class_of("UnityEngine","Screen");
    int w=unbox<int32_t>(invoke(method(screen,"get_width","System.Int32",{},true),nullptr),"System","Int32");
    int h=unbox<int32_t>(invoke(method(screen,"get_height","System.Int32",{},true),nullptr),"System","Int32");
    check(w>0&&h>0&&w<=16384&&h<=16384);
    validate_four_floats(class_of("UnityEngine","Rect"),"m_XMin","m_YMin","m_Width","m_Height");
    Rect vp=unbox<Rect>(get(camera.get(),"get_pixelRect","UnityEngine.Rect"),"UnityEngine","Rect");
    check(vp.x==0&&vp.y==0&&vp.w==w&&vp.h==h);
    void *args[]={&point};
    Vec3 p=unbox<Vec3>(invoke(method(klass(camera.get()),"WorldToViewportPoint","UnityEngine.Vector3",{"UnityEngine.Vector3"}),camera.get(),args),"UnityEngine","Vector3");
    check(std::isfinite(p.z)&&p.z>0&&unity_alive(target)&&unity_alive(camera.get()));
    return marker_direction(p.x,1.-p.y,w,h,out);
}
bool single_component(void *root,void *wanted_class,void *expected){
    Root type(fn<void*(*)(void*)>(symbol("type_get_object"))(fn<void*(*)(void*)>(boot.meta.class_get_type)(wanted_class)));
    check(type.get()!=nullptr);
    uint8_t inactive=1;void *a[]={type.get(),&inactive};
    Root arr(invoke(method(klass(root),"GetComponentsInChildren","UnityEngine.Component[]",{"System.Type","System.Boolean"}),root,a),true);
    check(arr.get()!=nullptr);
    auto k=klass(arr.get());
    if(fn<int(*)(void*)>(symbol("class_get_rank"))(k)!=1||
       fn<void*(*)(void*)>(symbol("class_get_element_class"))(k)!=class_of("UnityEngine","Component")||
       fn<uintptr_t(*)(void*)>(symbol("array_length"))(arr.get())!=1||
       fn<uint32_t(*)(void*)>(symbol("array_get_byte_length"))(arr.get())!=sizeof(void*))return false;
    auto offset=fn<uint32_t(*)()>(symbol("array_object_header_size"))();
    check(offset>=16&&offset<=128&&offset%alignof(void*)==0);
    void *v=nullptr;memcpy(&v,static_cast<const uint8_t*>(arr.get())+offset,sizeof(v));return v==expected;
}
bool same_native_slot(void *view,const HandoffIntent &intent){
    auto screen=class_of("UnityEngine","Screen");
    Root width(invoke(method(screen,"get_width","System.Int32",{},true),nullptr));
    Root height(invoke(method(screen,"get_height","System.Int32",{},true),nullptr));
    int w=unbox<int32_t>(width.get(),"System","Int32"),h=unbox<int32_t>(height.get(),"System","Int32");
    if(w!=intent.w||h!=intent.h)return false;
    Root bg(explorer_image(view,"background"));
    Bounds b=explorer_bounds(bg.get(),h);
    return valid_handoff_slot(b,w,h)&&same_handoff_slot(b,intent.slot);
}
// Pulse provenance is the exact 0.439.0 circlePulseParticles child, not a
// new animation or a call to SoftSfidaMapButton.cbmc on the real device.
// Restrict cloning to an inactive, isolated visual leaf, with no scripts,
// other components, subemitters, custom simulation transform or stop action.
struct PulseParts {void *transform=nullptr,*particles=nullptr,*renderer=nullptr;};
PulseParts pulse_parts(void *obj){
    check(exact(obj,"UnityEngine","GameObject")&&unity_alive(obj));
    Root tr(get(obj,"get_transform","UnityEngine.Transform"));
    check(assignable(class_of("UnityEngine","Transform"),tr.get())&&unity_alive(tr.get())&&
          unbox<int32_t>(get(tr.get(),"get_childCount","System.Int32"),"System","Int32")==0);
    auto component=class_of("UnityEngine","Component");
    Root type(fn<void*(*)(void*)>(symbol("type_get_object"))(fn<void*(*)(void*)>(boot.meta.class_get_type)(component)));
    check(type.get()!=nullptr);
    uint8_t inactive=1;void *a[]={type.get(),&inactive};
    Root arr(invoke(method(klass(obj),"GetComponentsInChildren","UnityEngine.Component[]",{"System.Type","System.Boolean"}),obj,a),true);
    check(arr.get()!=nullptr);
    auto k=klass(arr.get());
    check(fn<int(*)(void*)>(symbol("class_get_rank"))(k)==1&&
          fn<void*(*)(void*)>(symbol("class_get_element_class"))(k)==component&&
          fn<uintptr_t(*)(void*)>(symbol("array_length"))(arr.get())==3&&
          fn<uint32_t(*)(void*)>(symbol("array_get_byte_length"))(arr.get())==3*sizeof(void*));
    auto offset=fn<uint32_t(*)()>(symbol("array_object_header_size"))();
    check(offset>=16&&offset<=128&&offset%alignof(void*)==0);
    PulseParts parts{};
    for(unsigned i=0;i<3;i++){
        void *v=nullptr;memcpy(&v,static_cast<const uint8_t*>(arr.get())+offset+i*sizeof(v),sizeof(v));
        check(unity_alive(v));
        if(v==tr.get()){check(!parts.transform);parts.transform=v;}
        else if(exact(v,"UnityEngine","ParticleSystem")){check(!parts.particles);parts.particles=v;}
        else if(exact(v,"UnityEngine","ParticleSystemRenderer")){check(!parts.renderer);parts.renderer=v;}
        else check(false);
    }
    check(parts.transform&&parts.particles&&parts.renderer);return parts;
}
void pulse_set_active(void *obj,bool active){
    uint8_t b=active?1:0;void *a[]={&b};
    invoke(method(klass(obj),"SetActive","System.Void",{"System.Boolean"}),obj,a);
}
void pulse_destroy(void *obj){
    void *a[]={obj};invoke(method(class_of("UnityEngine","Object"),"Destroy","System.Void",{"UnityEngine.Object"},true),nullptr,a);
}
void release_pulse(){
    auto old=pulse_lease;pulse_lease=PulseLease{};
    if(!old.object)return;
    // Stop only our clone, never the original particle system.
    try{
        auto obj=handoff_target(old.object),ps=handoff_target(old.particles);
        if(unity_alive(ps)){
            try{
                // Clear the owned clone before hiding it; the original asset remains untouched.
                uint8_t children=1;int32_t clear=1;void *a[]={&children,&clear};
                auto m=method(klass(ps),"Stop","System.Void",{"System.Boolean","UnityEngine.ParticleSystemStopBehavior"});
                if(m)invoke(m,ps,a);
            }catch(...){}
        }
        if(unity_alive(obj)){
            try{pulse_set_active(obj,false);}catch(...){}
            try{pulse_destroy(obj);}catch(...){}
        }
    }catch(...){}
    for(auto h:{old.object,old.particles})if(h)reinterpret_cast<void(*)(uintptr_t)>(boot.runtime.gchandle_free)(h);
}
void check_pulse_modules(void *ps){
    // Exact nested return identities are checked by the existing resolver.
    // The source UI method is known, but its actual prefab is not assumed.
    Root main(get(ps,"get_main","UnityEngine.ParticleSystem.MainModule"));
    Root subs(get(ps,"get_subEmitters","UnityEngine.ParticleSystem.SubEmittersModule"));
    check(main.get()&&subs.get());
    Root stop(get(main.get(),"get_stopAction","UnityEngine.ParticleSystemStopAction"));
    Root space(get(main.get(),"get_simulationSpace","UnityEngine.ParticleSystemSimulationSpace"));
    check(enum_literal(stop.get(),"UnityEngine","ParticleSystemStopAction","None")&&
          enum_literal(space.get(),"UnityEngine","ParticleSystemSimulationSpace","Local"));
    float duration=unbox<float>(get(main.get(),"get_duration","System.Single"),"System","Single");
    int max=unbox<int32_t>(get(main.get(),"get_maxParticles","System.Int32"),"System","Int32");
    int count=unbox<int32_t>(get(subs.get(),"get_subEmittersCount","System.Int32"),"System","Int32");
    check(pulse_budget(duration,max,count));
}
void acquire_pulse(void *source,uint64_t serial){
    // Reject before reading boxed ParticleSystem modules or instantiating.
    // The stripped metadata receipt does not establish collision/trigger
    // settings or the value-type invocation ABI on the physical device.
    check(kPulsePrefabRuntimeValidated);
    check(exact(source,"UnityEngine","ParticleSystem")&&unity_alive(source));
    Root source_obj(get(source,"get_gameObject","UnityEngine.GameObject"));
    check(exact(source_obj.get(),"UnityEngine","GameObject")&&unity_alive(source_obj.get())&&
          !boolean(source_obj.get(),"get_activeSelf")&&!boolean(source,"get_isPlaying")&&!boolean(source,"get_isEmitting"));
    uint8_t children=1;void *alive_args[]={&children};
    check(!unbox<uint8_t>(invoke(method(klass(source),"IsAlive","System.Boolean",{"System.Boolean"}),source,alive_args),"System","Boolean"));
    auto original=pulse_parts(source_obj.get());check(original.particles==source);
    check_pulse_modules(source);
    Root parent(get(original.transform,"get_parent","UnityEngine.Transform"));
    check(assignable(class_of("UnityEngine","Transform"),parent.get())&&unity_alive(parent.get()));
    Root parent_obj(get(parent.get(),"get_gameObject","UnityEngine.GameObject"));
    check(exact(parent_obj.get(),"UnityEngine","GameObject")&&unity_alive(parent_obj.get())&&boolean(parent_obj.get(),"get_activeInHierarchy"));
    Root material(get(original.renderer,"get_sharedMaterial","UnityEngine.Material"));
    check(exact(material.get(),"UnityEngine","Material")&&unity_alive(material.get()));
    // Preflight all construction and cleanup signatures before allocating.
    auto object=class_of("UnityEngine","Object");
    auto instantiate=method(object,"Instantiate","UnityEngine.Object",{"UnityEngine.Object","UnityEngine.Transform","System.Boolean"},true);
    check(instantiate&&method(object,"Destroy","System.Void",{"UnityEngine.Object"},true)&&
          method(klass(source_obj.get()),"SetActive","System.Void",{"System.Boolean"})&&
          method(klass(source),"Play","System.Void",{"System.Boolean"})&&
          method(klass(source),"Stop","System.Void",{"System.Boolean","UnityEngine.ParticleSystemStopBehavior"}));
    uint8_t world=0;void *args[]={source_obj.get(),parent.get(),&world};
    Root clone(invoke(instantiate,nullptr,args));
    // Clone must be a different object. A failed root acquisition is caught
    // by the caller; no original object is ever destroyed or activated.
    check(clone.get()&&clone.get()!=source_obj.get());
    pulse_lease.object=clone.detach();pulse_lease.serial=serial;
    auto obj=handoff_target(pulse_lease.object);
    check(exact(obj,"UnityEngine","GameObject")&&unity_alive(obj)&&!boolean(obj,"get_activeSelf"));
    auto copy=pulse_parts(obj);
    check(copy.particles!=source&&copy.renderer!=original.renderer);
    Root copy_parent(get(copy.transform,"get_parent","UnityEngine.Transform"));
    Root copy_material(get(copy.renderer,"get_sharedMaterial","UnityEngine.Material"));
    check(copy_parent.get()==parent.get()&&copy_material.get()==material.get());
    check_pulse_modules(copy.particles);
    Root ps(copy.particles);pulse_lease.particles=ps.detach();
    // Follow the native visual sequence without calling the gadget controller.
    pulse_set_active(obj,true);
    auto particle=handoff_target(pulse_lease.particles);
    check(boolean(obj,"get_activeInHierarchy"));
    if(!boolean(particle,"get_isPlaying")){
        void *a[]={&children};invoke(method(klass(particle),"Play","System.Void",{"System.Boolean"}),particle,a);
    }
}
void tick_pulse(const HandoffIntent &intent,void *source,uint64_t now){
    // This optional effect never changes whether the handoff is acknowledged.
    // A missing prefab/signature/isolated leaf leaves only the existing icon.
    if(!intent.pulse||!kPulsePrefabRuntimeValidated){release_pulse();return;}
    try{
        Root obj(get(source,"get_gameObject","UnityEngine.GameObject"));
        bool inactive=exact(obj.get(),"UnityEngine","GameObject")&&unity_alive(obj.get())&&!boolean(obj.get(),"get_activeSelf");
        if(!pulse_allowed(intent.pulse,true,inactive,boolean(source,"get_isPlaying"),kPulsePrefabRuntimeValidated)){release_pulse();return;}
        if(pulse_lease.object&&pulse_lease.serial!=intent.serial)release_pulse();
        if(pulse_lease.object){
            auto copy=handoff_target(pulse_lease.object);
            if(unity_alive(copy)&&boolean(copy,"get_activeInHierarchy"))return;
            release_pulse();pulse_retry=now+5000;return;
        }
        if(now<pulse_retry)return;
        // Do not continually allocate in a non-looping or unsupported scene.
        pulse_retry=now+5000;acquire_pulse(source,intent.serial);
    }catch(...){release_pulse();pulse_retry=now+5000;}
}
// Original anchored toast presentation. Only the independently allocated
// parameter object is written. Never invoke SoftSfidaMapButton.ShowMessage,
// append to its error/message queue, or issue a reward/device action.
int32_t outcome_int_field(void *obj,const char *name){
    auto f=field(obj,name);
    check(name_of(fn<const void*(*)(void*)>(boot.meta.field_get_type)(f))=="System.Int32");
    int32_t value=0;fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(obj,f,&value);return value;
}
std::vector<uint16_t> localized_outcome_species(void *view,int32_t id){
    if(id<=0||id>100000)return {};
    Root i18n(handoff_ref(view,klass(view),"dzxn","Niantic.Holoholo.Internationalization.II18n"));
    auto iface=class_of("Niantic.Holoholo.Internationalization","II18n");
    auto species=class_of("Holoholo.Rpc","HoloPokemonId");
    check(assignable(iface,i18n.get()));
    auto type=fn<const void*(*)(void*)>(boot.meta.class_get_type)(species);
    check(enum_value(type,id));
    void *args[]={&id};
    Root text(visual_interface_call(i18n.get(),iface,"PokemonName","System.String",{"Holoholo.Rpc.HoloPokemonId"},args));
    check(exact(text.get(),"System","String"));
    int32_t n=fn<int32_t(*)(void*)>(symbol("string_length"))(text.get());
    const uint16_t *p=fn<const uint16_t*(*)(void*)>(symbol("string_chars"))(text.get());
    if(!p||n<1||n>40)return {};
    std::vector<uint16_t> name(p,p+n);return valid_outcome_name(name)?name:std::vector<uint16_t>{};
}
void *toast_field(void *obj,void *declaring,const char *name,const char *type){
    check(assignable(declaring,obj));
    auto f=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(declaring,name);
    check(f&&!(fn<int(*)(void*)>(boot.meta.field_get_flags)(f)&16)&&
          same_type(name_of(fn<const void*(*)(void*)>(boot.meta.field_get_type)(f)),type));
    return f;
}
template<class T>void toast_value(void *obj,void *declaring,const char *name,const char *type,T value){
    auto f=toast_field(obj,declaring,name,type);
    auto t=fn<const void*(*)(void*)>(boot.meta.field_get_type)(f);
    auto k=fn<void*(*)(const void*)>(boot.meta.class_from_type)(t);
    int align=0;
    check(k&&fn<bool(*)(void*)>(boot.meta.class_is_valuetype)(k)&&
          fn<int(*)(void*,int*)>(boot.meta.class_value_size)(k,&align)==sizeof(T));
    fn<void(*)(void*,void*,void*)>(boot.runtime.field_set_value)(obj,f,&value);
}
void toast_ref(void *obj,void *declaring,const char *name,const char *type,void *value){
    auto f=toast_field(obj,declaring,name,type);
    auto t=fn<const void*(*)(void*)>(boot.meta.field_get_type)(f);
    auto k=fn<void*(*)(const void*)>(boot.meta.class_from_type)(t);
    check(k&&!fn<bool(*)(void*)>(boot.meta.class_is_valuetype)(k)&&(!value||assignable(k,value)));
    fn<void(*)(void*,void*,void*)>(symbol("field_set_value_object"))(obj,f,value);
}
// Read only the same three LootProto fields used by the original foreground
// Explorer Gadget's GatherBubbleData(FortSearchOutProto). Items, egg, gift and
// other response fields are not a second source of inventory item counts.
void *reward_ref(void *obj,const char *name,const char *type){
    auto f=toast_field(obj,klass(obj),name,type);
    auto t=fn<const void*(*)(void*)>(boot.meta.field_get_type)(f);
    auto k=fn<void*(*)(const void*)>(boot.meta.class_from_type)(t);
    check(k&&!fn<bool(*)(void*)>(boot.meta.class_is_valuetype)(k));
    void *value=nullptr;fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(obj,f,&value);
    check(!value||assignable(k,value));return value;
}
int32_t reward_enum_literal(void *k,const char *name){
    check(fn<bool(*)(void*)>(boot.meta.class_is_enum)(k)&&
          name_of(fn<const void*(*)(void*)>(boot.meta.class_enum_basetype)(k))=="System.Int32");
    auto f=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(k,name);
    check(f&&(fn<int(*)(void*)>(boot.meta.field_get_flags)(f)&0x8050)==0x8050);
    int32_t value=0;fn<void(*)(void*,void*)>(boot.runtime.field_static_get_value)(f,&value);return value;
}
std::vector<int32_t> basic_reward_items(){
    auto k=class_of("Holoholo.Rpc","Item");
    std::vector<int32_t> ids;
    // Only confirmed ordinary inventory items with an exact runtime enum
    // literal. RareCandy/XlRareCandy are already checked by event_collector;
    // the three raid-ticket names are already resolved by the raid module.
    // The renderer is presentation only, never a ticket or candy action.
    for(const char *name:{"PokeBall","GreatBall","UltraBall","Potion","SuperPotion","HyperPotion","MaxPotion",
                         "Revive","MaxRevive","RazzBerry","NanabBerry","PinapBerry","GoldenRazzBerry",
                         "GoldenPinapBerry","SilverPinapBerry","RareCandy","XlRareCandy",
                         "FreeRaidTicket","PaidRaidTicket","RemoteRaidTicket"}){
        try{add_reward_item_id(ids,reward_enum_literal(k,name));}catch(...){/* optional missing literal */}
    }
    return ids;
}
bool basic_reward_item(const std::vector<int32_t>& ids,int32_t id){
    for(int32_t v:ids)if(v==id)return true;
    return false;
}
std::vector<RewardNotice> read_spin_rewards(void *result,uint64_t start,SpecialSpinRewards &special){
    check(exact(result,"Holoholo.Rpc","FortSearchOutProto"));
    std::vector<int32_t> ids;
    try{ids=basic_reward_items();}catch(...){/* sticker-only data may still be usable */}
    Root normal(reward_ref(result,"Loot","Holoholo.Rpc.LootProto"));
    Root bonus(reward_ref(result,"BonusLoot","Holoholo.Rpc.LootProto"));
    Root team(reward_ref(result,"TeamBonusLoot","Holoholo.Rpc.LootProto"));
    // Verify both container identity and the repeated-field identity.
    // Different LootProto wrappers may refer to the same collection.
    check(distinct_reward_sources(normal.get(),bonus.get(),team.get()));
    auto collection=[&](void *loot)->void*{
        if(!loot)return nullptr;
        check(exact(loot,"Holoholo.Rpc","LootProto"));
        auto rows=reward_ref(loot,"LootItem","Niantic.Protobuf.Collections.RepeatedField`1<Holoholo.Rpc.LootItemProto>");
        check(rows!=nullptr);return rows;
    };
    Root normal_rows(collection(normal.get())),bonus_rows(collection(bonus.get())),team_rows(collection(team.get()));
    check(distinct_reward_sources(normal_rows.get(),bonus_rows.get(),team_rows.get()));
    std::vector<RewardNotice> out;
    Root *collections[]={&normal_rows,&bonus_rows,&team_rows};
    int observed=0;bool sticker_ok=true,item_ok=true;
    std::vector<StickerNotice> stickers;
    for(int category=0;category<3;category++){
        Root &rows=*collections[category];
        if(!rows.get())continue;
        auto count=unbox<int32_t>(get(rows.get(),"get_Count","System.Int32"),"System","Int32");
        check(count>=0&&count<=24&&observed+count<=24);observed+=count;
        auto element=method(klass(rows.get()),"get_Item","Holoholo.Rpc.LootItemProto",{"System.Int32"});
        check(element!=nullptr);
        for(int32_t i=0;i<count;i++){
            auto now=now_ms();check(now>=start&&now-start<=120);
            void *args[]={&i};Root entry(invoke(element,rows.get(),args));
            check(exact(entry.get(),"Holoholo.Rpc","LootItemProto"));
            if(!boolean(entry.get(),"get_HasItem")){
                // The original ToastItems dispatches stickers separately,
                // ignoring the inventory award category for this oneof case.
                if(sticker_ok)try{
                    if(boolean(entry.get(),"get_HasStickerId")){
                        Root key(get(entry.get(),"get_StickerId","System.String"));
                        check(exact(key.get(),"System","String"));
                        auto n=fn<int32_t(*)(void*)>(symbol("string_length"))(key.get());
                        auto chars=fn<const uint16_t*(*)(void*)>(symbol("string_chars"))(key.get());
                        check(chars&&n>0&&n<=96);
                        check(append_sticker(stickers,{std::vector<uint16_t>(chars,chars+n),outcome_int_field(entry.get(),"Count")}));
                    }
                }catch(...){sticker_ok=false;stickers.clear();}
                continue;
            }
            // A malformed or oversize ordinary batch must not discard the
            // separately validated stickers from these same source rows.
            if(item_ok)try{
                int32_t id=unbox<int32_t>(get(entry.get(),"get_Item","Holoholo.Rpc.Item"),"Holoholo.Rpc","Item");
                if(!basic_reward_item(ids,id))continue;
                int32_t amount=outcome_int_field(entry.get(),"Count");
                check(append_reward(out,{id,amount,category}));
            }catch(...){item_ok=false;out.clear();}
        }
        check(unbox<int32_t>(get(rows.get(),"get_Count","System.Int32"),"System","Int32")==count);
    }
    if(sticker_ok)special.stickers=std::move(stickers);
    return out;
}
void read_spin_special_fields(void *result,SpecialSpinRewards& out){
    // Only the separately populated FortSearchOutProto fields. Do not also
    // translate a generic Loot item/egg into a second presentation.
    try{
        Root gift(reward_ref(result,"GiftBox","Holoholo.Rpc.GiftBoxProto"));
        if(exact(gift.get(),"Holoholo.Rpc","GiftBoxProto")){
            auto f=field(gift.get(),"GiftboxId");
            check(name_of(fn<const void*(*)(void*)>(boot.meta.field_get_type)(f))=="System.UInt64");
            uint64_t id=0;fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(gift.get(),f,&id);
            out.gift=id!=0; // never retain the gift identifier or sender data
        }
    }catch(...){}
    try{
        Root egg(reward_ref(result,"EggPokemon","Holoholo.Rpc.PokemonProto"));
        if(exact(egg.get(),"Holoholo.Rpc","PokemonProto")&&boolean(egg.get(),"get_IsEgg")){
            double target=unbox<double>(get(egg.get(),"get_EggKmWalkedTarget","System.Double"),"System","Double");
            double start=unbox<double>(get(egg.get(),"get_EggKmWalkedStart","System.Double"),"System","Double");
            out.egg_km=reward_egg_distance(target,start);
        }
    }catch(...){}
}
bool reward_list_idle(void *service){
    Root list(reward_ref(service,"<cumy>k__BackingField","Niantic.Holoholo.UI.IRewardItemToastListGuiController"));
    if(!list.get())return true;
    check(exact(list.get(),"Niantic.Holoholo.UI","RewardItemToastListGuiController")&&unity_alive(list.get()));
    if(boolean(list.get(),"get_IsVisible"))return false;
    Root entries(reward_ref(list.get(),"ecme","System.Collections.Generic.List`1<Niantic.Holoholo.UI.RewardItemToastItem>"));
    return entries.get()&&unbox<int32_t>(get(entries.get(),"get_Count","System.Int32"),"System","Int32")==0;
}
std::vector<int32_t> read_score_rows(void *scores,const char *name,uint64_t start){
    Root rows(reward_ref(scores,name,"Niantic.Protobuf.Collections.RepeatedField`1<System.Int32>"));
    check(rows.get());
    auto count=unbox<int32_t>(get(rows.get(),"get_Count","System.Int32"),"System","Int32");
    check(count>=0&&count<=64);
    auto element=method(klass(rows.get()),"get_Item","System.Int32",{"System.Int32"});
    check(element!=nullptr);
    std::vector<int32_t> out;out.reserve(size_t(count));
    for(int32_t i=0;i<count;i++){
        const uint64_t now=now_ms();check(now>=start&&now-start<=120);
        void *args[]={&i};out.push_back(unbox<int32_t>(invoke(element,rows.get(),args),"System","Int32"));
    }
    check(unbox<int32_t>(get(rows.get(),"get_Count","System.Int32"),"System","Int32")==count);
    return out;
}
int32_t captured_family(void *view,void *result,void *bag){
    auto f=field(result,"CapturedPokemonId");
    check(name_of(fn<const void*(*)(void*)>(boot.meta.field_get_type)(f))=="System.UInt64");
    uint64_t id=0;fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(result,f,&id);
    check(id&&bag);
    auto bag_iface=class_of("Niantic.Holoholo","IPokemonBag");
    check(assignable(bag_iface,bag));
    void *args[]={&id};
    Root pokemon(visual_interface_call(bag,bag_iface,"GetPokemon","Holoholo.Rpc.PokemonProto",{"System.UInt64"},args));
    check(exact(pokemon.get(),"Holoholo.Rpc","PokemonProto")&&
          unbox<uint64_t>(get(pokemon.get(),"get_Id","System.UInt64"),"System","UInt64")==id&&
          !boolean(pokemon.get(),"get_IsEgg"));
    int32_t species=unbox<int32_t>(get(pokemon.get(),"get_PokemonId","System.Int32"),"System","Int32");
    check(species>0&&species<=100000);
    Root gm(handoff_ref(view,klass(view),"dzxs","IGameMasterData"));
    auto iface=class_of("","IGameMasterData");
    uint8_t use_display=0;void *query[]={pokemon.get(),&use_display};
    Root settings(visual_interface_call(gm.get(),iface,"Get_PokemonSettings","Holoholo.Rpc.PokemonSettingsProto",
                                        {"Holoholo.Rpc.PokemonProto","System.Boolean"},query));
    check(exact(settings.get(),"Holoholo.Rpc","PokemonSettingsProto")&&
          unbox<int32_t>(get(settings.get(),"get_UniqueId","Holoholo.Rpc.HoloPokemonId"),"Holoholo.Rpc","HoloPokemonId")==species);
    int32_t family=unbox<int32_t>(get(settings.get(),"get_FamilyId","Holoholo.Rpc.HoloPokemonFamilyId"),"Holoholo.Rpc","HoloPokemonFamilyId");
    check(family>0&&family<=100000);
    return family;
}
CaptureRewardTotals read_capture_rewards(void *view,void *result,void *bag,uint64_t start){
    CaptureRewardTotals out;
    check(exact(result,"Holoholo.Rpc","CatchPokemonOutProto"));
    Root score(reward_ref(result,"Scores","Holoholo.Rpc.CaptureScoreProto"));
    check(exact(score.get(),"Holoholo.Rpc","CaptureScoreProto"));
    auto exp=read_score_rows(score.get(),"Exp",start);
    Root temp(reward_ref(score.get(),"TempEvoScoreInfo","TempEvoScoreInfo"));
    int bonus_xp=0,bonus_candy=0;
    if(temp.get()){
        check(exact(temp.get(),"","TempEvoScoreInfo"));
        bonus_xp=outcome_int_field(temp.get(),"ExperienceFromActiveTempEvo");
        bonus_candy=outcome_int_field(temp.get(),"CandyFromActiveTempEvo");
    }
    out.xp=capture_xp(exp,bonus_xp,outcome_int_field(score.get(),"ExperienceFromActiveMega"));
    try{out.dust=capture_dust(exp,read_score_rows(score.get(),"Stardust",start));}catch(...){}
    try{out.candy=capture_candy(read_score_rows(score.get(),"Candy",start),bonus_candy,outcome_int_field(score.get(),"CandyFromActiveMega"));}catch(...){}
    try{out.xl=bounded_score_sum(read_score_rows(score.get(),"XlCandy",start),100000);}catch(...){}
    if(out.candy>0||out.xl>0)try{out.family=captured_family(view,result,bag);}catch(...){}
    return out;
}
void present_capture_rewards(const HandoffIntent &intent,void *service,CaptureRewardTotals r,uint64_t sampled){
    if(!has_capture_rewards(r))return;
    try{
        check(exact(service,"Niantic.Holoholo.UI","ToastService")&&reward_list_idle(service));
        auto iface=class_of("Niantic.Holoholo.UI","IToastService");
        auto permitted=[&](){
            const uint64_t now=now_ms();
            {std::lock_guard<std::mutex> lock(mailbox);
             check(current_visual_lease(intent.epoch,intent.serial,handoff_intent.until,handoff_ack,handoff_ack_until,
                                        generation,handoff_intent.serial,now,sampled));}
            check(pgs_map_hud_visible&&pgs_map_hud_visible());
        };
        // Presentation only: the response was already confirmed. No inventory
        // credits, player-service setters, or catch/award calls are involved.
        if(r.dust>0&&valid_reward_xp(r.dust)){
            permitted();int32_t n=r.dust;void *args[]={&n};
            visual_interface_call(service,iface,"RewardItemStardust","System.Void",{"System.Int32"},args);
        }
        if(r.family>0&&r.family<=100000){
            auto family_toast=[&](const char *name,int count){
                if(count<=0||count>100000)return;
                permitted();int32_t f=r.family,n=count;void *args[]={&f,&n};
                visual_interface_call(service,iface,name,"System.Void",{"Holoholo.Rpc.HoloPokemonFamilyId","System.Int32"},args);
            };
            family_toast("RewardItemCandy",r.candy);
            family_toast("RewardItemXlCandy",r.xl);
        }
    }catch(...){/* Optional native presentation; never replay. */}
}
// Request ownership mirrors the original ToastItems path: the individual
// sprite request is passed to the native renderer and released once afterward.
struct OwnedRewardSprite {
    Root root;
    explicit OwnedRewardSprite(void *request):root(request){}
    ~OwnedRewardSprite(){
        try{if(root.get()&&!boolean(root.get(),"get_Released"))
            invoke(method(klass(root.get()),"Release","System.Void",{}),root.get());}catch(...){}
    }
};
void present_spin_rewards(const HandoffIntent &intent,void *toast,void *view,const PgsSharedMetadataOutput &md,
                          const std::vector<RewardNotice>& rows,const SpecialSpinRewards& special,uint64_t sampled){
    if(!valid_reward_batch(rows)&&!has_special_spin_rewards(special))return;
    try{
        check(exact(toast,"Niantic.Holoholo.UI","ToastService")&&reward_list_idle(toast));
        auto iface=class_of("Niantic.Holoholo.UI","IToastService");
        auto award=class_of("Niantic.Holoholo.UI","AwardType");
        int32_t categories[]={reward_enum_literal(award,"Normal"),reward_enum_literal(award,"Bonus"),reward_enum_literal(award,"TeamBonus")};
        check(categories[0]!=categories[1]&&categories[0]!=categories[2]&&categories[1]!=categories[2]);
        auto permitted=[&](){
            const uint64_t now=now_ms();
            {std::lock_guard<std::mutex> lock(mailbox);
             check(current_visual_lease(intent.epoch,intent.serial,handoff_intent.until,handoff_ack,handoff_ack_until,
                                        generation,handoff_intent.serial,now,sampled));}
            check(pgs_map_hud_visible&&pgs_map_hud_visible());
        };
        auto item_toast=[&](int32_t id,int32_t count,int32_t category){
            permitted();void *args[]={&id,&count,&category};
            visual_interface_call(toast,iface,"RewardItem","System.Void",{"Holoholo.Rpc.Item","System.Int32","Niantic.Holoholo.UI.AwardType"},args);
        };
        // Do not require basic item enum resolution for a special-only receipt.
        if(valid_reward_batch(rows))try{
            auto ids=basic_reward_items();
            for(auto r:rows)check(basic_reward_item(ids,r.item));
            for(auto r:rows)item_toast(r.item,r.count,categories[r.category]);
        }catch(...){}
        if(valid_stickers(special.stickers))try{
            for(const auto &r:special.stickers){
                permitted();
                Root id(fn<void*(*)(const uint16_t*,int32_t)>(symbol("string_new_utf16"))(r.id.data(),int32_t(r.id.size())));
                check(exact(id.get(),"System","String"));
                int32_t count=r.count;void *args[]={id.get(),&count};
                visual_interface_call(toast,iface,"RewardSticker","System.Void",{"System.String","System.Int32"},args);
            }
        }catch(...){}
        if(special.gift)try{
            // The exact 0.439.0 GatherBubbleData branch requests item 1405
            // (FriendGiftBox) once, independently of the Loot collections.
            int32_t gift=reward_enum_literal(class_of("Holoholo.Rpc","Item"),"FriendGiftBox");
            check(gift>0&&gift<=100000);
            item_toast(gift,1,categories[0]);
        }catch(...){}
        if(std::isfinite(special.egg_km)&&special.egg_km>=.5f&&special.egg_km<=50.f)try{
            permitted();
            Root i18n(handoff_ref(view,klass(view),"dzxn","Niantic.Holoholo.Internationalization.II18n"));
            Root key(fn<void*(*)(const char*)>(boot.runtime.string_new)("inventory_egg"));
            check(exact(key.get(),"System","String"));
            void *text_args[]={key.get()};
            Root name(visual_interface_call(i18n.get(),class_of("Niantic.Titan.Core.I18n","ITitanI18n"),"Text","System.String",{"System.String"},text_args));
            check(exact(name.get(),"System","String"));
            auto n=fn<int32_t(*)(void*)>(symbol("string_length"))(name.get());
            auto chars=fn<const uint16_t*(*)(void*)>(symbol("string_chars"))(name.get());
            check(chars&&n>0&&n<=40);
            std::vector<uint16_t> label(chars,chars+n);
            check(valid_outcome_name(label));
            const std::vector<uint16_t> untranslated={'i','n','v','e','n','t','o','r','y','_','e','g','g'};
            check(label!=untranslated);
            Root eggs(service(md,"Niantic.Holoholo.Eggs","IEggAssetLookup"));
            auto egg_iface=class_of("Niantic.Holoholo.Eggs","IEggAssetLookup");
            constexpr const char *request_type="Niantic.Holoholo.AssetRequests.IAssetRequest`1<UnityEngine.Sprite>";
            check(method(iface,"RewardItem","System.Void",{"UnityEngine.Sprite",request_type,"System.String","System.Int32","Niantic.Holoholo.UI.AwardType"}));
            float km=special.egg_km;void *egg_args[]={&km};
            OwnedRewardSprite request(visual_interface_call(eggs.get(),egg_iface,"GetEggSprite",request_type,{"System.Single"},egg_args));
            check(request.root.get()&&!boolean(request.root.get(),"get_Released")&&method(klass(request.root.get()),"Release","System.Void",{}));
            permitted();int32_t count=1,category=categories[0];
            // Same request-backed presentation as the original; never pass
            // another reward's cached pixels or fabricate an egg sprite.
            void *args[]={nullptr,request.root.get(),name.get(),&count,&category};
            visual_interface_call(toast,iface,"RewardItem","System.Void",
                                  {"UnityEngine.Sprite",request_type,"System.String","System.Int32","Niantic.Holoholo.UI.AwardType"},args);
        }catch(...){}
    }catch(...){/* One-shot optional visuals; no retry or shared list mutation. */}
}
void toast_duration(void *obj,void *base,float duration){
    // Nullable<Single> layout is verified from the running metadata; no
    // assumed managed object offset or raw write to the original device.
    auto f=toast_field(obj,base,"DisplaySecondsOverride","System.Nullable`1<System.Single>");
    auto t=fn<const void*(*)(void*)>(boot.meta.field_get_type)(f);
    auto k=fn<void*(*)(const void*)>(boot.meta.class_from_type)(t);
    int align=0;
    check(k&&fn<bool(*)(void*)>(boot.meta.class_is_valuetype)(k)&&
          fn<int(*)(void*,int*)>(boot.meta.class_value_size)(k,&align)==8);
    auto find=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name);
    auto has=find(k,"hasValue"),value=find(k,"value");
    check(has&&value&&!(fn<int(*)(void*)>(boot.meta.field_get_flags)(has)&16)&&
          !(fn<int(*)(void*)>(boot.meta.field_get_flags)(value)&16)&&
          name_of(fn<const void*(*)(void*)>(boot.meta.field_get_type)(has))=="System.Boolean"&&
          name_of(fn<const void*(*)(void*)>(boot.meta.field_get_type)(value))=="System.Single");
    auto off=fn<size_t(*)(void*)>(boot.meta.field_get_offset);
    size_t h=off(has),v=off(value);
    check((h==0||h==16)&&v==h+4);
    uint8_t data[8]={1,0,0,0,0,0,0,0};memcpy(data+4,&duration,sizeof(duration));
    fn<void(*)(void*,void*,void*)>(boot.runtime.field_set_value)(obj,f,data);
}
void release_outcome(){
    auto old=outcome_lease;outcome_lease={};
    if(!old.receipt)return;
    // The game may pool or dismiss controllers. Dismiss only when the exact
    // currently visible anchored controller still owns our receipt.
    try{
        auto receipt=handoff_target(old.receipt);
        Root toast(unique_live_visual("Niantic.Holoholo.UI","AnchoredPgoToastGuiController"));
        if(receipt&&boolean(toast.get(),"get_IsVisible")&&
           get(toast.get(),"get_Receipt","Niantic.Holoholo.UI.IToastReceipt")==receipt){
            visual_interface_call(receipt,class_of("Niantic.Holoholo.UI","IToastReceipt"),"DismissToastImmediately","System.Void");
        }
    }catch(...){}
    reinterpret_cast<void(*)(uintptr_t)>(boot.runtime.gchandle_free)(old.receipt);
}
void tick_outcome(const HandoffIntent &intent,void *view,uint64_t now,const PgsSharedMetadataOutput &md){
    if(outcome_lease.receipt&&now>=outcome_lease.until)release_outcome();
    OutcomeIntent item;
    {std::lock_guard<std::mutex> lock(mailbox);
     if(!outcome_intent.serial)return;
     item=std::move(outcome_intent);outcome_intent={};}
    if(item.epoch!=intent.epoch||item.lease!=intent.serial||!fresh_outcome(now,item.sample)||
       !valid_outcome_text(item.text)||outcome_lease.receipt)return;
    try{
        check(unity_alive(view)&&boolean(view,"get_IsVisible")&&!boolean(view,"get_IsActivated"));
        auto cls=klass(view);
        Root service(handoff_ref(view,cls,"dzyj","Niantic.Holoholo.UI.IToastService"));
        auto iface=class_of("Niantic.Holoholo.UI","IToastService");
        check(service.get()&&assignable(iface,service.get())&&
              !unbox<uint8_t>(visual_interface_call(service.get(),iface,"get_AreAnyToastsActive","System.Boolean"),"System","Boolean"));
        // Preserve the game's own pending/visible toast receipt and queue.
        check(!handoff_ref(view,cls,"dzyo","Niantic.Holoholo.UI.IToastReceipt"));
        Root anchor(handoff_ref(view,cls,"mapButtonToastAnchor","UnityEngine.RectTransform"));
        check(exact(anchor.get(),"UnityEngine","RectTransform")&&unity_alive(anchor.get()));
        Root anchor_obj(get(anchor.get(),"get_gameObject","UnityEngine.GameObject"));
        check(unity_alive(anchor_obj.get())&&boolean(anchor_obj.get(),"get_activeInHierarchy"));
        float duration=visual_float_field(view,"messageDisplayTimeS"),
              offset=visual_float_field(view,"mapButtonToastHorizontalOffset"),scale=visual_float_field(view,"mapButtonToastScale");
        check(valid_toast_parameters(duration,offset,scale));
        auto base=class_of("Niantic.Holoholo.UI","ToastParams");
        auto params_class=class_of("Niantic.Holoholo.UI","AnchoredPgoToastParams");
        auto receipt_class=class_of("Niantic.Holoholo.UI","IToastReceipt");
        check(method(iface,"AnchoredOneLine","Niantic.Holoholo.UI.IToastReceipt",{"System.String","Niantic.Holoholo.UI.AnchoredPgoToastParams"})&&
              method(receipt_class,"DismissToastImmediately","System.Void",{}));
        Root params(fn<void*(*)(void*)>(boot.runtime.object_new)(params_class));
        check(params.get()&&klass(params.get())==params_class&&assignable(base,params.get()));
        invoke(method(params_class,".ctor","System.Void",{}),params.get());
        validate_vector(class_of("UnityEngine","Vector2"),{"x","y"});
        validate_four_floats(class_of("UnityEngine","Color"),"r","g","b","a");
        // Configured original anchor branch of ShowMessage: (1, 0.5).
        // Native toast service owns its own parent/zone, fonts and rendering.
        toast_ref(params.get(),params_class,"ToastTarget","UnityEngine.RectTransform",anchor.get());
        toast_value(params.get(),params_class,"TargetAnchor","UnityEngine.Vector2",Vec2{1.f,.5f});
        toast_value(params.get(),params_class,"FollowTarget","System.Boolean",uint8_t(1));
        toast_value(params.get(),params_class,"Scale","System.Single",scale);
        toast_value(params.get(),base,"HorizontalOffset","System.Single",offset);
        toast_value(params.get(),base,"TextColor","UnityEngine.Color",Color{1,1,1,1});
        toast_value(params.get(),base,"AutoDismiss","System.Boolean",uint8_t(1));
        toast_value(params.get(),base,"DismissOnClick","System.Boolean",uint8_t(0));
        toast_value(params.get(),base,"TransitionsBlockInput","System.Boolean",uint8_t(0));
        toast_duration(params.get(),base,duration);
        check(!handoff_ref(params.get(),base,"OnClick","System.Action")&&
              !handoff_ref(params.get(),base,"OnDismissalAction","System.Action"));
        Root message(fn<void*(*)(const uint16_t*,int32_t)>(symbol("string_new_utf16"))(item.text.data(),int32_t(item.text.size())));
        check(exact(message.get(),"System","String"));
        toast_ref(params.get(),base,"Message","System.String",message.get());
        // Recheck the current clock and acknowledged ownership immediately
        // before presentation, not the tick's older time sample.
        {std::lock_guard<std::mutex> lock(mailbox);
         check(current_visual_lease(intent.epoch,intent.serial,handoff_intent.until,handoff_ack,handoff_ack_until,
                                    generation,handoff_intent.serial,now_ms(),item.sample));}
        check(pgs_map_hud_visible&&pgs_map_hud_visible());
        void *args[]={message.get(),params.get()};
        Root receipt(visual_interface_call(service.get(),iface,"AnchoredOneLine","Niantic.Holoholo.UI.IToastReceipt",
            {"System.String","Niantic.Holoholo.UI.AnchoredPgoToastParams"},args));
        check(receipt.get()&&assignable(receipt_class,receipt.get()));
        outcome_lease={receipt.detach(),now+uint64_t(duration*1000.f)+250};
        // The existing anchored notice/XP remains intact. The separate native
        // item-toast list is optional and must have been idle.
        present_spin_rewards(intent,service.get(),view,md,item.rewards,item.special,item.sample);
        present_capture_rewards(intent,service.get(),item.capture,item.sample);
    }catch(...){/* Optional native notice; existing status/notification stays. */}
}
void clear_handoff_ack(){
    std::lock_guard<std::mutex> lock(mailbox);handoff_ack=handoff_ack_until=0;
}
void release_handoff(){
    clear_handoff_ack();release_pulse();release_outcome();
    {std::lock_guard<std::mutex> lock(mailbox);outcome_intent={};outcome_detail={};}
    if(!handoff_lease.group)return;
    auto old=handoff_lease;handoff_lease=HandoffLease{};
    // Restore only our own values on the same surviving native group. If its
    // native controller has become logically hidden, it owns the transition;
    // forcing alpha=1 there would reveal a button over the game's menus.
    try{
        auto g=handoff_target(old.group),v=handoff_target(old.view),c=handoff_target(old.controller);
        if(unity_alive(g)&&unity_alive(v)&&unity_alive(c)){
            // The original controller's immediate Show/Hide paths explicitly
            // set alpha, interactable and blocksRaycasts. Do not overwrite a
            // native hidden transition or a replacement controller/group.
            auto base=class_of("Niantic.Holoholo.UI","BaseInteractiveMapButton");
            auto controller_class=class_of("Niantic.Holoholo.UI","MapGridIconAnimVisibilityController");
            if(handoff_ref(v,base,"animIconVisibilityController","Niantic.Holoholo.UI.MapGridIconAnimVisibilityController")==c&&
               handoff_ref(c,controller_class,"canvasGroup","UnityEngine.CanvasGroup")==g){
                unsigned mask=restore_group(old.writes,group_state(g),bool_field(c,"isVisible"));
                try{if(mask&WRITE_ALPHA)group_alpha(g,1.f);}catch(...){}
                try{if(mask&WRITE_INTERACTABLE)group_flag(g,"set_interactable",true);}catch(...){}
                try{if(mask&WRITE_RAYCASTS)group_flag(g,"set_blocksRaycasts",true);}catch(...){}
            }
        }
    }catch(...){}
    for(auto h:{old.view,old.controller,old.group,old.particles})
        if(h)reinterpret_cast<void(*)(uintptr_t)>(boot.runtime.gchandle_free)(h);
}
void acquire_handoff(const HandoffIntent &intent,uint64_t now){
    Root view(explorer_button());
    check(boolean(view.get(),"get_IsVisible")&&!boolean(view.get(),"get_IsActivated")&&same_native_slot(view.get(),intent));
    auto base=class_of("Niantic.Holoholo.UI","BaseInteractiveMapButton");
    auto controller_class=class_of("Niantic.Holoholo.UI","MapGridIconAnimVisibilityController");
    auto group_class=class_of("UnityEngine","CanvasGroup");
    Root controller(handoff_ref(view.get(),base,"animIconVisibilityController","Niantic.Holoholo.UI.MapGridIconAnimVisibilityController"));
    check(controller.get()&&klass(controller.get())==controller_class&&unity_alive(controller.get())&&bool_field(controller.get(),"isVisible"));
    Root group(handoff_ref(controller.get(),controller_class,"canvasGroup","UnityEngine.CanvasGroup"));
    check(group.get()&&klass(group.get())==group_class&&unity_alive(group.get())&&available_group(group_state(group.get()))&&!boolean(group.get(),"get_ignoreParentGroups"));
    // Require the CanvasGroup to be the exact button's own root, and prove
    // there are no other interactive map buttons or nested CanvasGroups there.
    Root root(get(view.get(),"get_gameObject","UnityEngine.GameObject"));
    Root group_root(get(group.get(),"get_gameObject","UnityEngine.GameObject"));
    check(exact(root.get(),"UnityEngine","GameObject")&&root.get()==group_root.get()&&unity_alive(root.get())&&
          single_component(root.get(),base,view.get())&&single_component(root.get(),group_class,group.get()));
    Root transform(get(root.get(),"get_transform","UnityEngine.Transform"));
    check(assignable(class_of("UnityEngine","Transform"),transform.get())&&unity_alive(transform.get()));
    for(const char *name:{"background","icon","badge"}){
        Root image(explorer_image(view.get(),name));
        check(exact(image.get(),"UnityEngine.UI","Image")&&unity_alive(image.get())&&same_or_child(image.get(),transform.get()));
    }
    auto particles_class=class_of("UnityEngine","ParticleSystem");
    Root particles(handoff_ref(view.get(),klass(view.get()),"circlePulseParticles","UnityEngine.ParticleSystem"));
    check(particles.get()&&klass(particles.get())==particles_class&&unity_alive(particles.get())&&
          same_or_child(particles.get(),transform.get())&&!boolean(particles.get(),"get_isPlaying"));
    // All roots transfer before any mutation; failed writes are rolled back.
    handoff_lease={intent.epoch,intent.serial,view.detach(),controller.detach(),group.detach(),particles.detach(),now+500};
    auto g=handoff_target(handoff_lease.group);
    handoff_lease.writes|=WRITE_INTERACTABLE;group_flag(g,"set_interactable",false);
    handoff_lease.writes|=WRITE_RAYCASTS;group_flag(g,"set_blocksRaycasts",false);
    handoff_lease.writes|=WRITE_ALPHA;group_alpha(g,0.f);
    check(suppressed_group(group_state(g)));
}
void tick_handoff(uint64_t current,uint64_t now,const PgsSharedMetadataOutput &md){
    HandoffIntent intent;
    {std::lock_guard<std::mutex> lock(mailbox);intent=handoff_intent;}
    const bool requested=current&&intent.epoch==current&&intent.serial&&now&&now<intent.until;
    if(!requested||!bound||!pgs_map_hud_visible){release_handoff();return;}
    try{
        check(fn<void*(*)()>(boot.runtime.thread_current)()!=nullptr&&pgs_map_hud_visible());
        if(handoff_lease.group&&(handoff_lease.serial!=intent.serial||handoff_lease.epoch!=current))release_handoff();
        if(!handoff_lease.group){
            if(now<handoff_retry)return;
            acquire_handoff(intent,now);
        }
        auto v=handoff_target(handoff_lease.view),c=handoff_target(handoff_lease.controller),
             g=handoff_target(handoff_lease.group),p=handoff_target(handoff_lease.particles);
        check(unity_alive(v)&&unity_alive(c)&&unity_alive(g)&&unity_alive(p)&&
              bool_field(c,"isVisible")&&boolean(v,"get_IsVisible")&&!boolean(v,"get_IsActivated")&&
              !boolean(p,"get_isPlaying")&&suppressed_group(group_state(g)));
        // A live object alone is insufficient: a scene transition may
        // replace the controller or group without destroying the old object.
        auto base=class_of("Niantic.Holoholo.UI","BaseInteractiveMapButton");
        auto controller_class=class_of("Niantic.Holoholo.UI","MapGridIconAnimVisibilityController");
        Root linked_controller(handoff_ref(v,base,"animIconVisibilityController","Niantic.Holoholo.UI.MapGridIconAnimVisibilityController"));
        check(linked_controller.get()==c);
        Root linked_group(handoff_ref(c,controller_class,"canvasGroup","UnityEngine.CanvasGroup"));
        check(same_handoff_identity(c,g,linked_controller.get(),linked_group.get())&&
              handoff_ref(v,klass(v),"circlePulseParticles","UnityEngine.ParticleSystem")==p);
        if(now>=handoff_lease.next_geometry){
            // Recheck unique native control ownership as well as geometry.
            Root current_view(explorer_button());
            check(current_view.get()==v&&same_native_slot(v,intent));handoff_lease.next_geometry=now+500;
        }
        bool current_intent=false;
        {std::lock_guard<std::mutex> lock(mailbox);
         current_intent=generation==current&&handoff_intent.serial==intent.serial&&now<handoff_intent.until;
         if(current_intent){handoff_ack=intent.serial;handoff_ack_until=now+350;}}
        if(!current_intent)release_handoff();else{tick_pulse(intent,p,now);tick_outcome(intent,v,now,md);}
    }catch(...){release_handoff();handoff_retry=now+1000;}
}
constexpr const char *kRequest="Niantic.Holoholo.AssetRequests.IAssetRequest`1<UnityEngine.Sprite>";
// Exact 0.439.0 catalog: the GUID maps to one Sprite and one Texture2D.
// Resolve the game's own RequestAsset<Sprite>(Object,IAssetRequest<Sprite>),
// not the item SKU lookup, a generic texture, or the current visible widget.
// The method is closed through the managed reflection API; no guessed offsets,
// generic code pointer, or arbitrary addressable key is accepted.
void *explorer_sprite_request(const PgsSharedMetadataOutput &md,const Key &key){
    check(key.kind==EXPLORER_MAP_DEVICE&&valid_key(key));
    work.explorerFailure=17;
    Root svc(service(md,"Niantic.Holoholo.Assets","IAddressablesService"));
    check(exact(svc.get(),"Niantic.Holoholo.Assets","AddressablesService"));
    work.explorerFailure=21;
    check(boolean(svc.get(),"get_AddressablesInitializedSuccessfully"));
    work.explorerFailure=22;
    auto string_new=fn<void*(*)(const char*)>(boot.runtime.string_new);
    Root primary(string_new(kExplorerDeviceAddress)),guid(string_new(key.name.c_str()));
    check(exact(primary.get(),"System","String")&&exact(guid.get(),"System","String"));
    auto validator=method(klass(svc.get()),"IsAddressValid","System.Boolean",{"System.String"});
    check(validator);
    // The original catalog independently proves the primary key and GUID
    // identify the same Sprite location. Never accept an unvalidated alias.
    auto choice=choose_explorer_address([&](ExplorerAddress alias){
        void *valid_args[]={alias==ExplorerAddress::primary?primary.get():guid.get()};
        return unbox<uint8_t>(invoke(validator,svc.get(),valid_args),"System","Boolean")!=0;
    });
    work.explorerFailure=23;
    check(choice!=ExplorerAddress::unavailable);
    work.explorerFailure=19;
    auto k=klass(svc.get());void *iter=nullptr,*definition=nullptr;
    unsigned count=0;
    while(auto m=fn<void*(*)(void*,void**)>(boot.meta.class_get_methods)(k,&iter)){
        check(++count<=4096);
        const char *n=fn<const char*(*)(void*)>(boot.meta.method_get_name)(m);
        if(!n||strcmp(n,"RequestAsset")||fn<unsigned(*)(void*)>(boot.meta.method_get_param_count)(m)!=2||
           !fn<bool(*)(void*)>(boot.meta.method_is_generic)(m))continue;
        uint32_t impl=0;
        if((fn<uint32_t(*)(void*,uint32_t*)>(boot.meta.method_get_flags)(m,&impl)&16)||
           fn<void*(*)(void*)>(boot.meta.method_get_class)(m)!=k)continue;
        auto first=fn<const void*(*)(void*,unsigned)>(boot.meta.method_get_param)(m,0);
        auto second=fn<const void*(*)(void*,unsigned)>(boot.meta.method_get_param)(m,1);
        auto result_type=fn<const void*(*)(void*)>(boot.meta.method_get_return_type)(m);
        auto byref=fn<bool(*)(const void*)>(symbol("type_is_byref"));
        if(!first||!second||!result_type||byref(first)||byref(second)||byref(result_type)||
           name_of(first)!="System.Object")continue;
        // Select a single generic request overload by its actual metadata
        // signature. A metadata token from another game build is not identity.
        const std::string param=name_of(second),ret=name_of(result_type);
        const std::string prefix="Niantic.Holoholo.AssetRequests.IAssetRequest";
        if(param!=ret||param.compare(0,prefix.size(),prefix)!=0)continue;
        check(!definition);definition=m;
    }
    check(definition);
    Root reflected(fn<void*(*)(void*,void*)>(symbol("method_get_object"))(definition,k));
    check(assignable(class_of("System.Reflection","MethodInfo"),reflected.get())&&boolean(reflected.get(),"get_IsGenericMethodDefinition"));
    Root generic_args(get(reflected.get(),"GetGenericArguments","System.Type[]"));
    check(generic_args.get()!=nullptr&&fn<uintptr_t(*)(void*)>(symbol("array_length"))(generic_args.get())==1&&
          fn<void*(*)(void*)>(symbol("class_get_element_class"))(klass(generic_args.get()))==class_of("System","Type"));
    auto sprite_class=class_of("UnityEngine","Sprite");
    Root sprite_type(fn<void*(*)(void*)>(symbol("type_get_object"))(fn<void*(*)(void*)>(boot.meta.class_get_type)(sprite_class)));
    auto type_class=class_of("System","Type");
    check(assignable(type_class,sprite_type.get()));
    Root types(fn<void*(*)(void*,uintptr_t)>(symbol("array_new"))(type_class,1));
    check(types.get()!=nullptr&&fn<uintptr_t(*)(void*)>(symbol("array_length"))(types.get())==1&&
          fn<void*(*)(void*)>(symbol("class_get_element_class"))(klass(types.get()))==type_class);
    int32_t index=0;void *set_args[]={sprite_type.get(),&index};
    invoke(method(klass(types.get()),"SetValue","System.Void",{"System.Object","System.Int32"}),types.get(),set_args);
    void *close_args[]={types.get()};
    Root closed(invoke(method(klass(reflected.get()),"MakeGenericMethod","System.Reflection.MethodInfo",{"System.Type[]"}),reflected.get(),close_args));
    check(assignable(class_of("System.Reflection","MethodInfo"),closed.get())&&
          !boolean(closed.get(),"get_ContainsGenericParameters"));
    auto m=fn<void*(*)(void*)>(symbol("method_get_from_reflection"))(closed.get());
    const auto token=fn<uint32_t(*)(void*)>(symbol("method_get_token"));
    check(m&&fn<bool(*)(void*)>(symbol("method_is_inflated"))(m)&&
          fn<void*(*)(void*)>(boot.meta.method_get_class)(m)==k&&
          token(definition)!=0&&token(m)==token(definition)&&
          fn<unsigned(*)(void*)>(boot.meta.method_get_param_count)(m)==2);
    auto rt=fn<const void*(*)(void*)>(boot.meta.method_get_return_type)(m);
    auto p0=fn<const void*(*)(void*,unsigned)>(boot.meta.method_get_param)(m,0);
    auto p1=fn<const void*(*)(void*,unsigned)>(boot.meta.method_get_param)(m,1);
    check(rt&&p0&&p1&&!fn<bool(*)(const void*)>(symbol("type_is_byref"))(rt)&&
          !fn<bool(*)(const void*)>(symbol("type_is_byref"))(p0)&&!fn<bool(*)(const void*)>(symbol("type_is_byref"))(p1)&&
          same_type(name_of(rt),kRequest)&&name_of(p0)=="System.Object"&&same_type(name_of(p1),kRequest));
    auto rc=fn<void*(*)(const void*)>(boot.meta.class_from_type)(rt);
    check(rc&&method(rc,"Release","System.Void",{})&&method(rc,"get_Released","System.Boolean",{}));
    work.explorerFailure=20;
    // Null previous request allocates our own request, exactly as the species
    // loader does. It is rooted, polled and released by the shared mailbox.
    void *args[]={choice==ExplorerAddress::primary?primary.get():guid.get(),nullptr};
    return invoke(m,svc.get(),args);
}
// Acquire individual requests, never GetCachedSprite or ReleaseCachedSprites.
void *request(const PgsSharedMetadataOutput &md,const Key &key,bool &direct){
    direct=false;
    if(key.kind==EXPLORER_MAP_DEVICE)return explorer_sprite_request(md,key);
    const char *ns=nullptr,*cls=nullptr,*name=nullptr;
    int32_t id=key.id;float km=float(id);uint8_t b0=key.flags&1,b1=(key.flags>>1)&1;
    void *args[4]={};void *method_info=nullptr;direct=false;
    switch(key.kind){
      case ITEM: ns="Niantic.Holoholo.Items";cls="IItemSpriteLookup";name="GetSprite";break;
      case TYPE: ns="Niantic.Holoholo.Items";cls="IItemSpriteLookup";name="GetTypeIconSprite";break;
      case SPECIES_BASE:ns="Niantic.Holoholo.AssetBundles";cls="IPokemonAssetManager";name="RequestSprite";break;
      case EGG:case EGG_IN_INCUBATOR:ns="Niantic.Holoholo.Eggs";cls="IEggAssetLookup";name=key.kind==EGG?"GetEggSprite":"GetEggInIncubatorSprite";break;
      case BUDDY_EMOTION:case BEST_BUDDY:case SOUVENIR:ns="Niantic.Holoholo.Buddy";cls="IBuddyAssetManager";
        name=key.kind==BUDDY_EMOTION?"RequestBuddyEmotion":key.kind==BEST_BUDDY?"RequestBestBuddySprite":"RequestBuddySouvenirSprite";break;
      case GYM_BADGE:ns="Niantic.Holoholo.GymBadges";cls="IGymBadgeService";name="SpriteForBadgeRank";direct=true;break;
      case QUEST_ICON:ns="Niantic.Holoholo.NpcAssets";cls="IQuestDialogueAssetManager";name="RequestQuestIconSprite";break;
      case BADGE:ns="Niantic.Holoholo";cls="IBadgeAssetManager";name="RequestBadgeSprite";break;
      case EFFECT_BANNER:ns="Niantic.Holoholo.AdventureEffect";cls="IAdventureEffectService";name="GetBannerAsset";break;
      case RAID_EGG:ns="Niantic.Holoholo.Assets";cls="IRaidAssetService";name="RequestRaidEggSprite";break;
      default:throw Failed{};
    }
    Root svc(service(md,ns,cls));if(!svc.get())return nullptr;
    void *k=klass(svc.get());
    Root text((key.kind==QUEST_ICON||key.kind==BADGE)?fn<void*(*)(const char*)>(boot.runtime.string_new)(key.name.c_str()):nullptr);
    const char *ret=direct?"UnityEngine.Sprite":kRequest;
    switch(key.kind){
      case ITEM:method_info=method(k,name,ret,{"Holoholo.Rpc.Item"});break;
      case TYPE:method_info=method(k,name,ret,{"Holoholo.Rpc.HoloPokemonType","System.Boolean","System.Boolean"});break;
      case SPECIES_BASE:method_info=method(k,name,ret,{"System.Int32","Holoholo.Rpc.PokemonDisplayProto","System.Boolean",kRequest});break;
      case EGG:case EGG_IN_INCUBATOR:method_info=method(k,name,ret,{"System.Single"});break;
      case BUDDY_EMOTION:method_info=method(k,name,ret,{"Holoholo.Rpc.BuddyEmotionLevel"});break;
      case BEST_BUDDY:method_info=method(k,name,ret,{});break;
      case SOUVENIR:method_info=method(k,name,ret,{"Holoholo.Rpc.SouvenirTypeId"});break;
      case GYM_BADGE:method_info=method(k,name,ret,{"Holoholo.Rpc.GymBadgeType"});break;
      case QUEST_ICON:method_info=method(k,name,ret,{"System.String"});break;
      case BADGE:method_info=method(k,name,ret,{"System.String","System.Int32"});break;
      case EFFECT_BANNER:method_info=method(k,name,ret,{"Holoholo.Rpc.HoloPokemonMove"});break;
      case RAID_EGG:method_info=method(k,name,ret,{"Holoholo.Rpc.RaidLevel"});break;
    }
    check(method_info!=nullptr);
    if(!direct){
        auto rt=fn<const void*(*)(void*)>(boot.meta.method_get_return_type)(method_info);
        auto rc=fn<void*(*)(const void*)>(boot.meta.class_from_type)(rt);
        check(rc&&method(rc,"Release","System.Void",{})&&method(rc,"get_Released","System.Boolean",{}));
    }
    if(key.kind==ITEM||key.kind==TYPE||key.kind==BUDDY_EMOTION||key.kind==SOUVENIR||key.kind==GYM_BADGE||key.kind==EFFECT_BANNER||key.kind==RAID_EGG){
        check(enum_value(fn<const void*(*)(void*,unsigned)>(boot.meta.method_get_param)(method_info,0),id));args[0]=&id;
        if(key.kind==TYPE){args[1]=&b0;args[2]=&b1;}
    }else if(key.kind==EGG||key.kind==EGG_IN_INCUBATOR)args[0]=&km;
    else if(key.kind==SPECIES_BASE){b0=0;args[0]=&id;args[1]=nullptr;args[2]=&b0;args[3]=nullptr;}
    else if(key.kind==BADGE||key.kind==QUEST_ICON){check(text.get()!=nullptr);args[0]=text.get();args[1]=&id;}
    return invoke(method_info,svc.get(),args);
}
void *target(uintptr_t h){return h?fn<void*(*)(uintptr_t)>(boot.runtime.gchandle_get_target)(h):nullptr;}
void release_request(){
    if(!work.request)return;
    auto h=work.request;work.request=0;
    try{if(void *o=target(h)){if(!boolean(o,"get_Released"))invoke(method(klass(o),"Release","System.Void",{}),o);}}catch(...){}
    reinterpret_cast<void(*)(uintptr_t)>(boot.runtime.gchandle_free)(h);
}
void *loaded(void *req){
    check(req&&!boolean(req,"get_Released"));
    Root promise(ref_field(req,"_assetPromise"));check(promise.get()!=nullptr);
    check(!bool_field(promise.get(),"errorCalled"));
    if(!bool_field(promise.get(),"completeCalled"))return nullptr;
    void *sprite=ref_field(promise.get(),"completedValue");check(exact(sprite,"UnityEngine","Sprite"));return sprite;
}
bool read_sprite(void *sprite,Crop &r,std::vector<uint8_t> &bytes,const Color *tint){
    Root s(sprite);check(exact(s.get(),"UnityEngine","Sprite"));
    // Only full rectangular, unrotated sprites. Tight meshes/rotation fall back.
    work.explorerFailure=8;
    if(boolean(s.get(),"get_packed")){
        Root mode(get(s.get(),"get_packingMode","UnityEngine.SpritePackingMode"));
        Root rotation(get(s.get(),"get_packingRotation","UnityEngine.SpritePackingRotation"));
        check(enum_literal(mode.get(),"UnityEngine","SpritePackingMode","Rectangle")&&
              enum_literal(rotation.get(),"UnityEngine","SpritePackingRotation","None"));
    }
    // Separate alpha textures require a verified compositor, not an opaque copy.
    work.explorerFailure=9;
    auto split=method(klass(s.get()),"get_associatedAlphaSplitTexture","UnityEngine.Texture2D",{});
    if(split)check(!invoke(split,s.get()));
    work.explorerFailure=10;
    validate_four_floats(class_of("UnityEngine","Rect"),"m_XMin","m_YMin","m_Width","m_Height");
    Rect tr=unbox<Rect>(get(s.get(),"get_textureRect","UnityEngine.Rect"),"UnityEngine","Rect");
    Rect lr=unbox<Rect>(get(s.get(),"get_rect","UnityEngine.Rect"),"UnityEngine","Rect");
    Root texture(get(s.get(),"get_texture","UnityEngine.Texture2D"));check(exact(texture.get(),"UnityEngine","Texture2D"));
    check(boolean(texture.get(),"get_isReadable"));
    int32_t tw=unbox<int32_t>(get(texture.get(),"get_width","System.Int32"),"System","Int32");
    int32_t th=unbox<int32_t>(get(texture.get(),"get_height","System.Int32"),"System","Int32");
    work.explorerFailure=11;
    check(crop(tr,lr,tw,th,r));
    work.explorerFailure=12;
    int32_t mip=0;void *args[]={&r.x,&r.y,&r.w,&r.h,&mip};
    auto m=method(klass(texture.get()),"GetPixels","UnityEngine.Color[]",{"System.Int32","System.Int32","System.Int32","System.Int32","System.Int32"});
    Root arr(invoke(m,texture.get(),args),true);check(arr.get()!=nullptr);
    auto ak=klass(arr.get());auto color=class_of("UnityEngine","Color");
    check(fn<int(*)(void*)>(symbol("class_get_rank"))(ak)==1&&fn<void*(*)(void*)>(symbol("class_get_element_class"))(ak)==color);
    size_t n=size_t(r.w)*size_t(r.h);
    check(fn<uintptr_t(*)(void*)>(symbol("array_length"))(arr.get())==n);
    check(fn<uint32_t(*)(void*)>(symbol("array_get_byte_length"))(arr.get())==n*sizeof(Color));
    validate_four_floats(color,"r","g","b","a");
    auto offset=fn<uint32_t(*)()>(symbol("array_object_header_size"))();
    // The verified game exports the array-header size. Never hard-code an array pointer offset.
    check(offset>=16&&offset<=128&&offset%alignof(Color)==0);
    bytes.resize(n*4);
    auto *src=reinterpret_cast<const Color*>(static_cast<const uint8_t*>(arr.get())+offset);
    return pixels(src,n,bytes.data(),bytes.size(),tint);
}
void finish(const Crop &r,const std::vector<uint8_t> &bytes){
    release_request();
    std::vector<uint8_t> frame(kHeader+work.key.name.size()+bytes.size());
    put32(frame,0,kMagic);put32(frame,4,uint32_t(work.key.kind));put32(frame,8,uint32_t(work.key.id));
    put32(frame,12,uint32_t(work.key.flags));put32(frame,16,uint32_t(r.w));
    // Only Explorer requests can carry the bounded stage in an empty error frame.
    // Ordinary artwork and every successful payload keep the original wire contract.
    const bool explorer=work.key.kind==EXPLORER_MAP_DEVICE||work.key.kind==EXPLORER_MAP_BACKGROUND||
        work.key.kind==EXPLORER_MAP_LAYOUT||work.key.kind==EXPLORER_MAP_BADGE||work.key.kind==EXPLORER_TARGET_ART;
    put32(frame,20,uint32_t(explorer&&r.w==0&&r.h==0&&bytes.empty()?work.explorerFailure:r.h));
    put32(frame,24,uint32_t(work.key.name.size()));
    if(!work.key.name.empty())memcpy(frame.data()+kHeader,work.key.name.data(),work.key.name.size());
    if(!bytes.empty())memcpy(frame.data()+kHeader+work.key.name.size(),bytes.data(),bytes.size());
    {std::lock_guard<std::mutex> lock(mailbox);
     if(generation==work.epoch&&running){result=std::move(frame);running=false;}}
    work=Work{};
}
void cancel(){release_request();work=Work{};}
}
namespace pgs_artwork {
bool valid(const Key &key){return valid_key(key);}
bool start(uint64_t epoch){
    if(!epoch)return false;std::lock_guard<std::mutex> lock(mailbox);
    if(epoch==generation)return true;
    generation=epoch;pending=running=false;queued=Key{};result.clear();handoff_intent={};outcome_intent={};outcome_detail={};outcome_seen=0;handoff_ack=handoff_ack_until=0;return true;
}
bool submit(uint64_t epoch,const Key &key){
    if(!valid(key))return false;std::lock_guard<std::mutex> lock(mailbox);
    if(!epoch||generation!=epoch||pending||running||!result.empty())return false;
    queued=key;pending=true;return true;
}
bool take(uint64_t epoch,std::vector<uint8_t> &out){
    std::lock_guard<std::mutex> lock(mailbox);
    if(!epoch||generation!=epoch||result.empty())return false;
    out=std::move(result);result.clear();return true;
}
void reset(uint64_t epoch){
    std::lock_guard<std::mutex> lock(mailbox);
    if(generation!=epoch)return;
    generation=0;pending=running=false;queued=Key{};result.clear();handoff_intent={};outcome_intent={};outcome_detail={};outcome_seen=0;handoff_ack=handoff_ack_until=0;
}
bool explorer_handoff(uint64_t epoch,bool wanted,int w,int h,float l,float t,float r,float b,bool pulse){
    uint64_t now=now_ms();Bounds slot{l,t,r,b};std::lock_guard<std::mutex> lock(mailbox);
    if(!epoch||epoch!=generation)return false;
    if(!wanted||!now||!valid_handoff_slot(slot,w,h)){handoff_intent={};outcome_intent={};outcome_detail={};handoff_ack=handoff_ack_until=0;return false;}
    if(handoff_intent.epoch!=epoch||now>=handoff_intent.until||handoff_intent.w!=w||handoff_intent.h!=h||!same_handoff_slot(handoff_intent.slot,slot)){
        if(++handoff_serial==0)++handoff_serial;
        handoff_intent={epoch,handoff_serial,0,w,h,slot};outcome_intent={};outcome_detail={};handoff_ack=handoff_ack_until=0;
    }
    handoff_intent.until=now+900;handoff_intent.pulse=pulse;
    return handoff_ack==handoff_intent.serial&&now<handoff_ack_until;
}
bool explorer_outcome(uint64_t epoch,uint64_t serial,uint64_t sampled,const std::vector<uint16_t> &text,int kind,bool success){
    uint64_t now=now_ms();if(!serial||!fresh_outcome(now,sampled)||!valid_outcome_text(text))return false;
    std::lock_guard<std::mutex> lock(mailbox);
    if(!epoch||epoch!=generation||handoff_intent.epoch!=epoch||!handoff_intent.serial||
       now>=handoff_intent.until||handoff_ack!=handoff_intent.serial||now>=handoff_ack_until||serial<=outcome_seen)return false;
    auto detail=std::move(outcome_detail);outcome_detail={};
    const bool matched=detail.epoch==epoch&&detail.lease==handoff_intent.serial&&
        fresh_outcome(now,detail.sample)&&outcome_detail_matches(detail.result_serial,serial,detail.sample,sampled,detail.kind,kind,detail.success,success);
    auto message=matched?outcome_text(text,detail.name,detail.xp,success):text;
    std::vector<RewardNotice> rewards;
    if(matched&&kind==2&&success&&valid_reward_batch(detail.rewards))rewards=std::move(detail.rewards);
    CaptureRewardTotals capture;
    if(matched&&kind==1&&success)capture=detail.capture;
    SpecialSpinRewards special;
    if(matched&&kind==2&&success&&has_special_spin_rewards(detail.special))special=std::move(detail.special);
    outcome_seen=serial;outcome_intent={epoch,handoff_intent.serial,serial,sampled,std::move(message),std::move(rewards),capture,std::move(special)};return true;
}
}
bool pgs_native_explorer_marker_project(void *target,bool spin,PgsExplorerTargetProjection *out){
    if(out)*out={};
    if(!out||!target||!bound||inside||!owner||owner!=uint64_t(gettid())||!pgs_map_hud_visible)return false;
    uint64_t epoch=0;{std::lock_guard<std::mutex> lock(mailbox);epoch=generation;}
    if(!epoch||marker_geometry_epoch!=epoch)return false;
    struct Guard{Guard(){inside=true;}~Guard(){inside=false;}}guard;
    try{
        check(fn<void*(*)()>(boot.runtime.thread_current)()!=nullptr&&pgs_map_hud_visible());
        PgsExplorerTargetProjection value{};
        if(!project_explorer_target(target,spin,value))return false;
        {std::lock_guard<std::mutex> lock(mailbox);if(generation!=epoch)return false;}
        *out=value;return true;
    }catch(...){return false;}
}
void pgs_native_explorer_outcome_detail(void *response,void *target,void *bag,bool spin,bool success,uint64_t result_serial){
    if(!bound||inside||!owner||owner!=uint64_t(gettid())||!result_serial)return;
    OutcomeDetail detail;detail.result_serial=result_serial;const uint64_t start=now_ms();
    {std::lock_guard<std::mutex> lock(mailbox);
     outcome_detail={};
     if(!generation||!handoff_intent.serial||handoff_intent.epoch!=generation||
        start>=handoff_intent.until||handoff_ack!=handoff_intent.serial||start>=handoff_ack_until)return;
     detail.epoch=generation;detail.lease=handoff_intent.serial;}
    if(!response||!pgs_map_hud_visible)return;
    struct Guard{Guard(){inside=true;}~Guard(){inside=false;}}guard;
    try{
        check(fn<void*(*)()>(boot.runtime.thread_current)()!=nullptr&&pgs_map_hud_visible());
        auto view=handoff_target(handoff_lease.view);
        check(unity_alive(view)&&boolean(view,"get_IsVisible")&&!boolean(view,"get_IsActivated"));
        Root result(response);
        detail.kind=spin?2:1;detail.success=success;
        if(spin){
            check(exact(result.get(),"Holoholo.Rpc","FortSearchOutProto"));
            if(success){
                int xp=outcome_int_field(result.get(),"XpAwarded");
                if(valid_reward_xp(xp))detail.xp=xp;
                try{detail.rewards=read_spin_rewards(result.get(),start,detail.special);}catch(...){detail.rewards.clear();detail.special.stickers.clear();}
                read_spin_special_fields(result.get(),detail.special);
            }
        }else{
            check(exact(result.get(),"Holoholo.Rpc","CatchPokemonOutProto"));
            // The confirmed response's display species is preferred on success.
            // Never substitute the caught instance's 64-bit inventory identifier.
            int id=success?outcome_int_field(result.get(),"DisplayPokedexId"):0;
            if(!success&&target&&unity_alive(target)){
                auto iface=class_of("Niantic.Holoholo.Map","IMapPokemon");
                id=unbox<int32_t>(visual_interface_call(target,iface,"get_PokemonId","System.Int32"),"System","Int32");
            }
            try{detail.name=localized_outcome_species(view,id);}catch(...){}
            if(success)try{detail.capture=read_capture_rewards(view,result.get(),bag,start);detail.xp=detail.capture.xp;}catch(...){}
        }
        if(detail.name.empty()&&detail.xp<0&&detail.rewards.empty()&&!has_capture_rewards(detail.capture)&&!has_special_spin_rewards(detail.special))return;
        detail.sample=now_ms();
        std::lock_guard<std::mutex> lock(mailbox);
        if(generation==detail.epoch&&handoff_intent.serial==detail.lease&&detail.sample>=start&&
           detail.sample-start<=250&&detail.sample<handoff_intent.until)outcome_detail=std::move(detail);
    }catch(...){/* Optional presentation only, never disrupt completion. */}
}
void pgs_native_artwork_tick(uint64_t tid,const void *metadata){
    if(!metadata||!tid||tid!=uint64_t(gettid())||(owner&&owner!=tid)||inside)return;
    struct Guard{Guard(){inside=true;}~Guard(){inside=false;}}guard;owner=tid;
    try{
        uint64_t current=0;
        {std::lock_guard<std::mutex> lock(mailbox);current=generation;}
        if(work.epoch&&work.epoch!=current){
            if(work.request&&(!bound||!fn<void*(*)()>(boot.runtime.thread_current)()))return;
            cancel();
        }
        uint64_t now=now_ms();
        // Release even when the artwork epoch is revoked or no art is queued.
        if(!current){release_handoff();return;}
        if(!now||now<next_tick)return;next_tick=now+100;
        tick_handoff(current,now,*static_cast<const PgsSharedMetadataOutput*>(metadata));
        if(!work.epoch){
            std::lock_guard<std::mutex> lock(mailbox);
            if(!pending||running||generation!=current)return;
            work.epoch=current;work.key=std::move(queued);pending=false;running=true;work.deadline=now+3500;
        }
        if(!bound){
            const auto *api=static_cast<const PgsBootApi*>(pgs_runtime_bootstrap_api(1));
            boot.version=1;boot.size=sizeof(boot);
            check(api&&api->snapshot(&boot)==0&&boot.handle&&boot.runtime.gchandle_new&&boot.runtime.gchandle_free);
            bound=true;
        }
        work.explorerFailure=2;
        check(fn<void*(*)()>(boot.runtime.thread_current)()!=nullptr);
        if(now>=work.deadline){work.explorerFailure=15;finish({},{});return;}
        if(work.key.kind==EXPLORER_TARGET_ART){
            work.explorerFailure=16;
            Crop c{};std::vector<uint8_t> out;
            check(pgs_map_hud_visible&&pgs_map_hud_visible()&&read_explorer_marker(c,out));finish(c,out);return;
        }
        if(work.key.kind==EXPLORER_MAP_BACKGROUND||work.key.kind==EXPLORER_MAP_LAYOUT||work.key.kind==EXPLORER_MAP_BADGE){
            Crop c{};std::vector<uint8_t> out;
            check(read_explorer(work.key,c,out));finish(c,out);return;
        }
        if(!work.request){
            bool direct=false;Root req(request(*static_cast<const PgsSharedMetadataOutput*>(metadata),work.key,direct));
            if(!req.get()){finish({},{});return;}
            if(direct){Crop c{};std::vector<uint8_t> out;check(read_sprite(req.get(),c,out));finish(c,out);return;}
            work.request=req.detach();
        }
        if(work.key.kind==EXPLORER_MAP_DEVICE)work.explorerFailure=20;
        void *sprite=loaded(target(work.request));
        if(sprite){
            // Identity derives from the exact typed catalog request, not from
            // the display name of whichever widget happens to be visible.
            Root art(sprite);
            if(work.key.kind==EXPLORER_MAP_DEVICE)check(unity_alive(art.get()));
            Crop c{};std::vector<uint8_t> out;check(read_sprite(art.get(),c,out));finish(c,out);
        }
    }catch(...){
        if(work.epoch){try{finish({},{});}catch(...){cancel();std::lock_guard<std::mutex> lock(mailbox);running=false;}}
    }
}
void pgs_native_artwork_stop(uint64_t tid){
    if(!tid||tid!=uint64_t(gettid())||(owner&&owner!=tid)||inside)return;
    release_handoff();cancel();std::lock_guard<std::mutex> lock(mailbox);generation=0;pending=running=false;queued=Key{};result.clear();handoff_intent={};outcome_intent={};outcome_detail={};outcome_seen=0;handoff_ack=handoff_ack_until=0;
}
