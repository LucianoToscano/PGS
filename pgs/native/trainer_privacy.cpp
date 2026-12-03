#include "trainer_privacy_policy.h"
#include "runtime_bootstrap.h"
#include "runtime_metadata.h"
#include "runtime_transport.h"
#include "shared_metadata.h"
#include <cstring>
#include <dlfcn.h>
#include <initializer_list>
#include <time.h>
#include <unistd.h>
#include <vector>
#include <utility>
#include <optional>

namespace {
using namespace pgs_privacy;
using namespace pgs_shared_meta;
struct Unavailable{};
void require(bool yes){if(!yes)throw Unavailable{};}
template<class T>T fn(void *p){require(p!=nullptr);return reinterpret_cast<T>(p);}
PgsBootBinding boot{};
bool bound=false;
uint64_t owner=0,next_scan=0;
int last_status=-1,last_probe=-1;
uint64_t next_probe=0;
constexpr size_t ledger_cap=256,batch_cap=128,collection_cap=10000;
Config applied;
std::u16string identity;
struct Entry{uintptr_t object=0;void *get=nullptr,*set=nullptr;std::u16string original,masked;};
std::vector<Entry> ledger;
uintptr_t cursors[2]{};
const PgsRuntimeTransportApi *transport(){return static_cast<const PgsRuntimeTransportApi*>(pgs_runtime_transport_api(1));}
void status(int value){
    if(value==last_status)return;
    auto tr=transport();if(!tr)return;
    const char digit=char('0'+value);
    PgsRuntimeTransportString s[]={{"trainer-privacy",15},{&digit,1}};
    if(tr->emit(19,nullptr,0,s,2)==0)last_status=value;
}
void probe_status(int value){
    if(value==last_probe)return;
    auto tr=transport();if(!tr)return;
    const char digit=char('0'+value);
    PgsRuntimeTransportString s[]={{"trainer-streamer-probe",22},{&digit,1}};
    if(tr->emit(19,nullptr,0,s,2)==0)last_probe=value;
}
uint64_t millis(){timespec t{};if(clock_gettime(CLOCK_BOOTTIME,&t))return 0;return uint64_t(t.tv_sec)*1000+t.tv_nsec/1000000;}
void *sym(const char *name){std::string full="il2cpp_";full+=name;return dlsym(boot.handle,full.c_str());}
void *klass(void *object){require(object);return fn<void*(*)(void*)>(boot.runtime.object_get_class)(object);}
void *class_of(const char *ns,const char *name){
    const auto *api=static_cast<const PGS_MetaApi*>(pgs_runtime_metadata_api(1));
    PGS_MetaClassQuery q{};q.version=1;q.size=sizeof(q);q.name_space=ns;q.name=name;q.canonical_match=PGS_MD_MATCH_EXACT;
    PGS_MetaClassResult r{};return api&&api->resolve_class(&q,&r)==0?const_cast<void*>(r.klass):nullptr;
}
std::string type_name(const void *type){
    require(type!=nullptr);char *value=fn<char*(*)(const void*)>(boot.meta.type_get_name)(type);require(value!=nullptr);
    struct Free{char *v;~Free(){reinterpret_cast<void(*)(void*)>(boot.meta.mem_free)(v);}} free{value};
    require(strnlen(value,512)<512);return value;
}
bool type_matches(const void *type,const char *wanted){
    return type&&!fn<bool(*)(const void*)>(sym("type_is_byref"))(type)&&type_name(type)==wanted;
}
// Resolve exact overloads and return signatures; reject generic, inflated, ambiguous and byref methods.
void *method(void *k,const char *name,const char *ret,std::initializer_list<const char*> params,bool stat=false){
    for(unsigned depth=0;k&&depth<16;depth++,k=fn<void*(*)(void*)>(sym("class_get_parent"))(k)){
        void *iterator=nullptr,*result=nullptr;unsigned count=0;
        while(void *m=fn<void*(*)(void*,void**)>(boot.meta.class_get_methods)(k,&iterator)){
            require(++count<=4096);
            const char *n=fn<const char*(*)(void*)>(boot.meta.method_get_name)(m);
            if(!n||strcmp(n,name)||fn<unsigned(*)(void*)>(boot.meta.method_get_param_count)(m)!=params.size()||
                fn<bool(*)(void*)>(boot.meta.method_is_generic)(m)||fn<bool(*)(void*)>(boot.meta.method_is_inflated)(m))continue;
            uint32_t impl=0;uint32_t flags=fn<uint32_t(*)(void*,uint32_t*)>(boot.meta.method_get_flags)(m,&impl);
            if(((flags&16)!=0)!=stat||fn<void*(*)(void*)>(boot.meta.method_get_class)(m)!=k)continue;
            if(!type_matches(fn<const void*(*)(void*)>(boot.meta.method_get_return_type)(m),ret))continue;
            unsigned i=0;bool match=true;
            for(const char *p:params)if(!type_matches(fn<const void*(*)(void*,unsigned)>(boot.meta.method_get_param)(m,i++),p)){match=false;break;}
            if(match){require(!result);result=m;}
        }
        if(result)return result;
    }
    return nullptr;
}
struct Root{
    uintptr_t h=0;
    explicit Root(void *p=nullptr){if(p){h=fn<uintptr_t(*)(void*,int)>(boot.runtime.gchandle_new)(p,0);require(h!=0);}}
    Root(const Root&)=delete;Root& operator=(const Root&)=delete;
    ~Root(){if(h)reinterpret_cast<void(*)(uintptr_t)>(boot.runtime.gchandle_free)(h);}
    void *get()const{return h?fn<void*(*)(uintptr_t)>(boot.runtime.gchandle_get_target)(h):nullptr;}
};
void *invoke(void *m,void *receiver,void **args=nullptr){
    require(m!=nullptr);void *exception=nullptr;
    void *value=fn<void*(*)(void*,void*,void**,void**)>(boot.runtime.runtime_invoke)(m,receiver,args,&exception);
    require(exception==nullptr);return value;
}
// Metadata inspection ONLY: never invokes these getters or changes StreamerMode state.
void probe_streamer_metadata(){
    void *service=class_of("Niantic.Holoholo.StreamerMode","StreamerModeService");
    if(!service){probe_status(1);return;}
    void *active=method(service,"get_IsActive","System.Boolean",{});
    void *panel=method(service,"get_IsHiddenInfoPanelEnabled","System.Boolean",{});
    probe_status(active&&panel?3:2);
}
void *type_object(void *k){require(k);return fn<void*(*)(void*)>(sym("type_get_object"))(fn<void*(*)(void*)>(boot.meta.class_get_type)(k));}
std::u16string text(void *s,size_t limit){
    if(!s)return {};
    require(klass(s)==class_of("System","String"));
    int n=fn<int(*)(void*)>(sym("string_length"))(s);
    require(n>=0&&size_t(n)<=limit);
    const auto *chars=fn<const char16_t*(*)(void*)>(boot.runtime.string_chars)(s);
    require(n==0||chars!=nullptr);return n?std::u16string(chars,size_t(n)):std::u16string{};
}
void *managed(const std::u16string &s){
    void *v=fn<void*(*)(const char16_t*,int32_t)>(sym("string_new_utf16"))(s.c_str(),static_cast<int32_t>(s.size()));
    require(v);return v;
}
struct Identity{std::u16string id,name;};
Identity player(const PgsSharedMetadataOutput *md){
    if(!md)return {};
    auto handle=[&](unsigned i){return const_cast<void*>(md->opt_handles[i]);};
    if(!handle(H_IL_MAP)||!handle(H_IL_FIND_M)||!handle(H_IL_CONTAINER_M)||!handle(H_IL_RESOLVE_M))return {};
    Root map_type(type_object(handle(H_IL_MAP)));void *map_args[]={map_type.get()};
    Root map(invoke(handle(H_IL_FIND_M),nullptr,map_args));if(!map.get())return {};
    Root container(invoke(handle(H_IL_CONTAINER_M),map.get()));if(!container.get())return {};
    void *contract=class_of("Niantic.Holoholo","IPlayerService");if(!contract)return {};
    Root type(type_object(contract));void *args[]={type.get()};
    Root service(invoke(handle(H_IL_RESOLVE_M),container.get(),args));if(!service.get())return {};
    void *k=klass(service.get());
    Root id(invoke(method(k,"get_PlayerId","System.String",{}),service.get()));
    Root name(invoke(method(k,"get_PlayerName","System.String",{}),service.get()));
    return {text(id.get(),256),text(name.get(),max_name)};
}
void erase(size_t i){
    if(ledger[i].object)reinterpret_cast<void(*)(uintptr_t)>(boot.runtime.gchandle_free)(ledger[i].object);
    ledger.erase(ledger.begin()+i);
}
void forget(){while(!ledger.empty())erase(ledger.size()-1);identity.clear();applied=Config{};cursors[0]=cursors[1]=0;}
bool alive(void *object,void *alive_method){
    if(!object)return false;
    void *args[]={object};Root value(invoke(alive_method,nullptr,args));
    require(value.get()&&klass(value.get())==class_of("System","Boolean"));
    int alignment=0;require(fn<int(*)(void*,int*)>(boot.meta.class_value_size)(klass(value.get()),&alignment)==1);
    const auto *p=fn<const uint8_t*(*)(void*)>(boot.runtime.object_unbox)(value.get());require(p);
    return *p!=0;
}
void *alive_method(){
    return method(class_of("UnityEngine","Object"),"op_Implicit","System.Boolean",{"UnityEngine.Object"},true);
}
// Text inside editable input fields is not an output surface. If the parent check cannot
// be performed with a compatible method, skip the candidate instead of altering it.
bool editable_or_unknown(void *object){
    void *component=class_of("UnityEngine","Component");
    void *parent=method(component,"GetComponentInParent","UnityEngine.Component",{"System.Type","System.Boolean"});
    bool include=true;
    if(!parent)parent=method(component,"GetComponentInParent","UnityEngine.Component",{"System.Type"});
    if(!parent)return true;
    unsigned argc=fn<unsigned(*)(void*)>(boot.meta.method_get_param_count)(parent);
    for(const auto &pair:{std::pair<const char*,const char*>{"UnityEngine.UI","InputField"},{"TMPro","TMP_InputField"}}){
        void *input=class_of(pair.first,pair.second);if(!input)continue;
        Root type(type_object(input));if(!type.get())return true;
        void *args[]={type.get(),&include};
        Root found(invoke(parent,object,args));
        if(found.get())return true;
    }
    (void)argc; // runtime_invoke consumes exactly the validated method's parameter count.
    return false;
}
void write(void *object,void *setter,const std::u16string &value){
    Root string(managed(value));void *args[]={string.get()};invoke(setter,object,args);
}
std::optional<std::u16string> read(void *object,void *getter){
    Root string(invoke(getter,object));
    // A cleared/null field is not proof that our deliberately empty string is still present.
    if(!string.get())return std::nullopt;
    return text(string.get(),max_text);
}
// Reclaim destroyed or game-updated objects. Restore only if the current text is exactly our last write.
bool maintain(void *alive_m,bool restore){
    bool complete=true;
    for(size_t i=0;i<ledger.size();){
        Entry &e=ledger[i];
        try{
            void *target=fn<void*(*)(uintptr_t)>(boot.runtime.gchandle_get_target)(e.object);Root object(target);
            if(!alive(object.get(),alive_m)){erase(i);continue;}
            const auto current=read(object.get(),e.get);
            if(!current||!may_restore(*current,e.masked,true)){erase(i);continue;}
            if(restore){
                write(object.get(),e.set,e.original);
                if(read(object.get(),e.get)==e.original){erase(i);continue;}
                complete=false;
            }
        }catch(...){complete=false;}
        ++i;
    }
    return complete;
}
bool tracked(void *object){
    for(const auto &e:ledger)if(fn<void*(*)(uintptr_t)>(boot.runtime.gchandle_get_target)(e.object)==object)return true;
    return false;
}
bool scan_family(const char *ns,const char *name,size_t family,const std::u16string &real,const Config &config,void *alive_m,bool &masked){
    void *family_class=class_of(ns,name);if(!family_class)return false;
    void *finder=method(class_of("UnityEngine","Object"),"FindObjectsOfType","UnityEngine.Object[]",{"System.Type"},true);
    void *get_item=method(class_of("System","Array"),"GetValue","System.Object",{"System.Int32"});
    require(finder&&get_item);
    Root type(type_object(family_class));void *args[]={type.get()};Root array(invoke(finder,nullptr,args));
    require(array.get());
    uintptr_t count=fn<uintptr_t(*)(void*)>(sym("array_length"))(array.get());
    if(count>collection_cap)return false;
    if(!count){cursors[family]=0;return true;}
    uintptr_t start=cursors[family]%count,limit=count<batch_cap?count:batch_cap;
    bool complete=true;
    for(uintptr_t offset=0;offset<limit;offset++){
        int32_t index=static_cast<int32_t>((start+offset)%count);void *item_args[]={&index};
        try{
            Root obj(invoke(get_item,array.get(),item_args));
            if(!alive(obj.get(),alive_m)||!fn<bool(*)(void*,void*)>(boot.meta.class_is_assignable_from)(family_class,klass(obj.get()))||tracked(obj.get()))continue;
            void *getter=method(klass(obj.get()),"get_text","System.String",{});
            if(!getter)continue;
            auto original=read(obj.get(),getter);std::u16string replacement;
            if(!original||!replace(*original,real,config,replacement))continue;
            if(editable_or_unknown(obj.get())){complete=false;continue;}
            if(ledger.size()>=ledger_cap){complete=false;continue;}
            void *setter=method(klass(obj.get()),"set_text","System.Void",{"System.String"});if(!setter){complete=false;continue;}
            uintptr_t weak=fn<uintptr_t(*)(void*,int)>(boot.runtime.gchandle_new_weakref)(obj.get(),0);if(!weak){complete=false;continue;}
            try{ledger.push_back({weak,getter,setter,*original,replacement});}
            catch(...){reinterpret_cast<void(*)(uintptr_t)>(boot.runtime.gchandle_free)(weak);throw;}
            // Retain the restoration entry even if the setter throws after mutating.
            write(obj.get(),setter,replacement);
            if(read(obj.get(),getter)==replacement)masked=true;else complete=false;
        }catch(...){complete=false;}
    }
    cursors[family]=(start+limit)%count;
    return complete;
}
}
void pgs_trainer_privacy_tick(uint64_t tid,const PgsSharedMetadataOutput *md){
    if(!tid||tid!=uint64_t(gettid())||(owner&&owner!=tid))return;
    auto tr=transport();PGSRuntimeTransportSample sample{};char wire[64];uint32_t n=0;
    if(!tr||tr->sample(&sample)||!sample.snapshot_fresh||sample.fault||tr->get_string(PGS_TRANSPORT_TRAINER_PRIVACY_SLOT,wire,sizeof(wire),&n)||n>sizeof(wire))return;
    Config config=parse(std::string_view(wire,n));
    if(!config.valid){if(bound)status(4);return;}
    if(config.mode==3){status(5);return;}
    if(config.mode==0&&ledger.empty()){if(bound&&last_status!=3)status(0);return;}
    uint64_t now=millis();if(!now||now<next_scan)return;
    next_scan=now+1000;
    try{
        if(!bound){
            const auto *api=static_cast<const PgsBootApi*>(pgs_runtime_bootstrap_api(1));
            boot.version=1;boot.size=sizeof(boot);if(!api||api->snapshot(&boot)!=0){status(4);return;}
            require(boot.runtime.gchandle_new_weakref&&boot.runtime.gchandle_free&&boot.runtime.gchandle_get_target&&sym("string_new_utf16"));
            owner=tid;bound=true;
        }
        require(fn<void*(*)()>(boot.runtime.thread_current)()!=nullptr);
        if(config.mode!=0&&now>=next_probe){
            next_probe=now+10000;
            try{probe_streamer_metadata();}catch(...){probe_status(2);}
        }
        Identity current=player(md);
        if(current.id.empty()||current.name.empty()){status(5);return;}
        if(!identity.empty()&&current.id!=identity)forget(); // never restore previous account's name into another session
        identity=current.id;
        void *live=alive_method();require(live);
        if(config.mode==0||config!=applied){
            bool ok=maintain(live,true);
            if(!ok||!ledger.empty()){status(4);return;}
            applied=config;cursors[0]=cursors[1]=0;
            if(config.mode==0){identity.clear();status(3);return;}
        }
        bool ok=maintain(live,false),masked=false;
        bool tmp=scan_family("TMPro","TMP_Text",0,current.name,config,live,masked);
        bool ui=scan_family("UnityEngine.UI","Text",1,current.name,config,live,masked);
        status(!ok||!tmp||!ui?4:masked||!ledger.empty()?2:1);
    }catch(...){status(4);}
}
void pgs_trainer_privacy_stop(uint64_t tid){
    if(!bound||tid!=owner||tid!=uint64_t(gettid()))return;
    // Stop may follow identity loss; release the private weak roots without exposing old names.
    // Explicit OFF during a verified session is the restoration path.
    forget();status(0);
}
