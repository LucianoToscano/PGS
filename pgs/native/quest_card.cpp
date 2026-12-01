#include "quest_card.h"
#include "quest_preview.h"
#include "quest_card_policy.h"
#include "game_bindings.h"
#include "hook_engine.h"
#include "runtime_bootstrap.h"
#include "runtime_metadata.h"
#include "runtime_transport.h"
#include "research_policy.h"
#include "shared_metadata.h"
#include <atomic>
#include <cstring>
#include <deque>
#include <dlfcn.h>
#include <unistd.h>
#include <string>
#include <time.h>

namespace pgs_pvp {
int species_count() __attribute__((weak));
int species_dex(int index) __attribute__((weak));
const char *species_name(int index) __attribute__((weak));
bool species_base(int index) __attribute__((weak));
}
// One hook, per actual QuestRewardItem receiver. Never search a different card by species.
namespace {
struct Failure {const char *where;};
void require(bool ok,const char *where){if(!ok)throw Failure{where};}
template<class F>F fn(void *p){require(p,"missing runtime export");return reinterpret_cast<F>(p);}
PgsBootBinding boot{};uint64_t owner=0;bool ready=false,busy=false;
std::atomic<bool> enabled{false},installed{false},faulted{false};

void *exp(const char *name){std::string n="il2cpp_";n+=name;void *p=dlsym(boot.handle,n.c_str());require(p,name);return p;}
void *klass(void *o){require(o,"null object");return fn<void*(*)(void*)>(boot.runtime.object_get_class)(o);}
std::string typename_of(const void *type){char *p=fn<char*(*)(const void*)>(boot.meta.type_get_name)(type);require(p,"type name");std::string s=p;fn<void(*)(void*)>(boot.meta.mem_free)(p);return s;}
void *field_info(void *o,const char *name){void *f=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(klass(o),name);require(f,name);require(!(fn<int(*)(void*)>(boot.meta.field_get_flags)(f)&0x10),name);return f;}
template<class T>T field(void *o,const char *name,const char *type){
 void *f=field_info(o,name);require(typename_of(fn<void*(*)(void*)>(boot.meta.field_get_type)(f))==type,name);
 T v{};fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(o,f,&v);return v;}
// A reference field: a class (0x12) or a generic class instance such as List<T> (0x15, not a value type).
void *reference_field(void *o,const char *name){
 void *f=field_info(o,name);const void *type=fn<void*(*)(void*)>(boot.meta.field_get_type)(f);
 const int kind=fn<int(*)(const void*)>(exp("type_get_type"))(type);
 require(kind==0x12||(kind==0x15&&!fn<bool(*)(void*)>(exp("class_is_valuetype"))(fn<void*(*)(const void*)>(boot.meta.class_from_type)(type))),name);
 void *v=nullptr;fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(o,f,&v);return v;}
// A member this build may legitimately not have: absent is not an error, but it is also never guessed.
void *optional_reference_field(void *o,const char *name){if(!o)return nullptr;try{return reference_field(o,name);}catch(const Failure&){return nullptr;}}
void *method(void *o,const char *name,int count){void *m=fn<void*(*)(void*,const char*,int)>(boot.meta.class_get_method_from_name)(klass(o),name,count);require(m,name);return m;}
void *invoke(void *m,void *o,void **args=nullptr){void *ex=nullptr;void *v=fn<void*(*)(void*,void*,void**,void**)>(boot.runtime.runtime_invoke)(m,o,args,&ex);require(!ex,"managed call failed");return v;}
void *call(void *o,const char *name,int n=0,void **args=nullptr){return invoke(method(o,name,n),o,args);}
template<class T>T unbox(void *o){require(o,"boxed value");T v{};auto p=fn<void*(*)(void*)>(boot.runtime.object_unbox)(o);require(p,"boxed value");std::memcpy(&v,p,sizeof(v));return v;}

void *managed_string(const std::string &s){void *v=fn<void*(*)(const char*)>(boot.runtime.string_new)(s.c_str());require(v,"string");return v;}
void *class_type_object(void *k){return fn<void*(*)(void*)>(exp("type_get_object"))(fn<void*(*)(void*)>(boot.meta.class_get_type)(k));}
void *class_of(const char *ns,const char *name){
 const auto *api=static_cast<const PGS_MetaApi*>(pgs_runtime_metadata_api(1));require(api,"metadata API");
 PGS_MetaClassQuery q{};q.version=1;q.size=sizeof(q);q.name_space=ns;q.name=name;q.canonical_match=PGS_MD_MATCH_EXACT;
 PGS_MetaClassResult out{};require(api->resolve_class(&q,&out)==0&&out.klass,name);
 return const_cast<void*>(out.klass);}

const PgsSharedMetadataOutput *md=nullptr;
struct Root {
 uintptr_t h=0;
 Root()=default;explicit Root(void *v){if(v)h=fn<uintptr_t(*)(void*,int)>(boot.runtime.gchandle_new)(v,0);}
 Root(const Root&)=delete;Root& operator=(const Root&)=delete;
 ~Root(){if(h)fn<void(*)(uintptr_t)>(boot.runtime.gchandle_free)(h);}
 void *get()const{return h?fn<void*(*)(uintptr_t)>(boot.runtime.gchandle_get_target)(h):nullptr;}
};
void *handle(unsigned id){require(md,"metadata");void *p=const_cast<void*>(md->opt_handles[id]);require(p,"game services");return p;}
// A game service from its own container, as the research reader resolves them.
void *service(const char *ns,const char *name){
 using namespace pgs_shared_meta;
 Root type(class_type_object(handle(H_IL_MAP)));void *args[]={type.get()};
 Root map(invoke(handle(H_IL_FIND_M),nullptr,args));if(!map.get())return nullptr;
 Root container(invoke(handle(H_IL_CONTAINER_M),map.get()));if(!container.get())return nullptr;
 Root want(class_type_object(class_of(ns,name)));void *resolve_args[]={want.get()};
 return invoke(handle(H_IL_RESOLVE_M),container.get(),resolve_args);}

const PgsRuntimeTransportApi *transport(){return static_cast<const PgsRuntimeTransportApi*>(pgs_runtime_transport_api(1));}
void event(const std::string &json){auto tr=transport();if(!tr)return;PgsRuntimeTransportString strings[]={{"quest-card",uint32_t(sizeof("quest-card")-1)},{json.c_str(),uint32_t(json.size())}};tr->emit(19,nullptr,0,strings,2);}

std::string last_card_status,last_card_error;
void status(const char *state,const std::string &message){
 if(std::strcmp(state,"error")==0)last_card_error=message;
 const std::string key=std::string(state)+":"+message;if(key==last_card_status)return;last_card_status=key;
 std::string json="{\"state\":\"";json+=state;json+="\",\"message\":\"";
 for(char c:message){if(c=='"'||c=='\\')json+='\\';if(uint8_t(c)>=0x20)json+=c;}
 json+="\"}";event(json);}

uintptr_t weak(void *o){return o?fn<uintptr_t(*)(void*,int)>(boot.runtime.gchandle_new_weakref)(o,0):0;}
void *target(uintptr_t h){return h?fn<void*(*)(uintptr_t)>(boot.runtime.gchandle_get_target)(h):nullptr;}
void free_handle(uintptr_t &h){if(h){fn<void(*)(uintptr_t)>(boot.runtime.gchandle_free)(h);h=0;}}


using namespace pgs_quest_card;
using Update=void(*)(void*,void*,const void*);
std::atomic<Update> original_update{nullptr};
void *reward_class=nullptr,*data_class=nullptr,*request_method=nullptr;
uintptr_t asset_manager=0;
std::string active_session;
uint64_t next_pass=0;
unsigned failures=0;
uint64_t clock_ms(){timespec t{};clock_gettime(CLOCK_BOOTTIME,&t);return uint64_t(t.tv_sec)*1000+t.tv_nsec/1000000;}
uintptr_t strong(void *o){return o?fn<uintptr_t(*)(void*,int)>(boot.runtime.gchandle_new)(o,0):0;}
bool exact(void *o,const char *ns,const char *name){return o&&klass(o)==class_of(ns,name);}
bool assignable(void *o,const char *ns,const char *name){
 return o&&fn<bool(*)(void*,void*)>(exp("class_is_assignable_from"))(class_of(ns,name),klass(o));
}
std::string configured_session(){
 auto tr=transport();PGSRuntimeTransportSample a{},b{};
 char buf[pgs_research::kMaxTemplates*(pgs_research::kMaxTemplateBytes+1)+32];uint32_t n=0;
 if(!tr||tr->sample(&a)||!a.snapshot_fresh||a.fault||tr->get_string(13,buf,sizeof(buf),&n)||n>=sizeof(buf))return {};
 if(tr->sample(&b)||!b.snapshot_fresh||b.fault||a.snapshot_seq!=b.snapshot_seq)return {};
 pgs_research::Config c;
 return pgs_research::parse(buf,n,c)&&c.valid&&c.preview?c.preview_session:std::string();
}
void *typed_reference(void *o,const char *name,const char *ns,const char *type){
 void *v=reference_field(o,name);require(!v||exact(v,ns,type),name);return v;
}
bool enum_is(void *o,const char *name,const char *type,const char *literal){
 void *f=field_info(o,name);const void *t=fn<void*(*)(void*)>(boot.meta.field_get_type)(f);
 require(typename_of(t)==type,name);
 void *k=fn<void*(*)(const void*)>(boot.meta.class_from_type)(t);
 require(k&&fn<bool(*)(void*)>(exp("class_is_enum"))(k),name);
 void *constant=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(k,literal);
 require(constant&&(fn<int(*)(void*)>(boot.meta.field_get_flags)(constant)&0x8050)==0x8050,literal);
 int32_t value=0,want=0;
 fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(o,f,&value);
 fn<void(*)(void*,void*)>(boot.runtime.field_static_get_value)(constant,&want);
 return value==want;
}
// PokemonProto.pokemonId_ is a managed enum in the inspected game. Like the shared reader,
 // accept only Int32 or an actual Int32-backed enum, not an arbitrary object representation.
int species_field(void *pokemon){
 void *f=field_info(pokemon,"pokemonId_");
 const void *type=fn<void*(*)(void*)>(boot.meta.field_get_type)(f);
 if(typename_of(type)!="System.Int32"){
  void *k=fn<void*(*)(const void*)>(boot.meta.class_from_type)(type);
  require(k&&fn<bool(*)(void*)>(exp("class_is_enum"))(k),"PokemonId enum");
  const void *under=fn<void*(*)(void*)>(boot.meta.class_enum_basetype)(k);
  require(under&&typename_of(under)=="System.Int32","PokemonId underlying type");
 }
 int32_t value=0;fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(pokemon,f,&value);
 return value;
}
bool boolean(void *value){require(exact(value,"System","Boolean"),"boolean return");return unbox<uint8_t>(value)!=0;}
std::string name_for(int dex){
 if(pgs_pvp::species_count&&pgs_pvp::species_dex&&pgs_pvp::species_name&&pgs_pvp::species_base){
  for(int i=0,n=pgs_pvp::species_count();i<n;i++)if(pgs_pvp::species_dex(i)==dex&&pgs_pvp::species_base(i)){
   const char *n=pgs_pvp::species_name(i);if(n&&*n)return n;}
 }
 return "#"+std::to_string(dex);
}
struct Reward {int species=0;void *display=nullptr;IvTriplet ivs{};std::string name;};
bool same_id(void *a,void *b){
 if(!exact(a,"System","String")||!exact(b,"System","String"))return false;
 int n=fn<int(*)(void*)>(exp("string_length"))(a);
 if(n<=0||n>512||n!=fn<int(*)(void*)>(exp("string_length"))(b))return false;
 auto chars=fn<const uint16_t*(*)(void*)>(boot.runtime.string_chars);
 const auto *x=chars(a),*y=chars(b);return x&&y&&std::memcmp(x,y,size_t(n)*sizeof(uint16_t))==0;
}
int list_count(void *list,int cap){
 if(!list)return 0;
 void *n=call(list,"get_Count");require(exact(n,"System","Int32"),"collection count");
 int count=unbox<int>(n);require(count>=0&&count<=cap,"collection bound");return count;
}
void *list_item(void *list,int i){void *a[]={&i};return call(list,"get_Item",1,a);}
// A full Pokemon in the game's existing encounter list is usable only for a unique,
// exactly matched ChallengeQuest and unique reward slot. This never requests an encounter.
void read_existing_encounter(void *quest,void *reward,Reward &out){
 try{
  Root list(reference_field(quest,"QuestRewards"));
  int n=list_count(list.get(),16),count=0;bool matched=false;
  for(int i=0;i<n;i++){
   Root slot(list_item(list.get(),i));
   if(!exact(slot.get(),"Holoholo.Rpc","QuestRewardProto"))return;
   if(enum_is(slot.get(),"Type","Holoholo.Rpc.QuestRewardProto.Types.Type","PokemonEncounter")){
    ++count;matched=matched||slot.get()==reward;
   }
  }
  if(count!=1||!matched)return;
  Root id(field<void*>(quest,"QuestId","System.String"));
  if(!id.get())return;
  Root svc(service("Niantic.Holoholo.Quests","IQuestService"));
  if(!svc.get())return;
  Root qp(call(svc.get(),"get_QuestsProto"));
  if(!exact(qp.get(),"Holoholo.Rpc","QuestsProto"))return;
  Root waiting(reference_field(qp.get(),"QuestPokemonEncounter"));
  int wn=list_count(waiting.get(),128),matches=0;
  IvTriplet candidate{};int candidate_species=0;void *candidate_display=nullptr;
  for(int i=0;i<wn;i++){
   Root entry(list_item(waiting.get(),i));
   if(!exact(entry.get(),"Holoholo.Rpc","QuestPokemonEncounterProto"))return;
   Root entry_id(field<void*>(entry.get(),"QuestId","System.String"));
   if(!same_id(id.get(),entry_id.get()))continue;
   if(++matches!=1)return;
   if(!enum_is(entry.get(),"EncounterType","Holoholo.Rpc.EncounterType","ChallengeQuest"))return;
   if(field<bool>(entry.get(),"IsHiddenDitto","System.Boolean"))return;
   Root pokemon(typed_reference(entry.get(),"Pokemon","Holoholo.Rpc","PokemonProto"));
   if(!pokemon.get())return;
   int species=species_field(pokemon.get());
   int cp=field<int>(pokemon.get(),"cp_","System.Int32");
   if(!valid_species(species)||(out.species>0&&species!=out.species)||cp<=0)return;
   candidate_species=species;
   try{candidate_display=typed_reference(pokemon.get(),"pokemonDisplay_","Holoholo.Rpc","PokemonDisplayProto");}catch(const Failure&){}
   candidate={field<int>(pokemon.get(),"individualAttack_","System.Int32"),
              field<int>(pokemon.get(),"individualDefense_","System.Int32"),
              field<int>(pokemon.get(),"individualStamina_","System.Int32")};
  }
  if(matches==1&&valid_species(candidate_species)){
   out.species=candidate_species;
   if(candidate_display)out.display=candidate_display;
   if(valid_ivs(candidate))out.ivs=candidate;
  }
 }catch(const Failure&){} // A missing or ambiguous full encounter is not a preview failure.
}

Reward read_reward(void *data){
 Reward out;
 if(!data||klass(data)!=data_class)return out;
 Root quest(optional_reference_field(data,"AssociatedQuest"));
 Root reward(reference_field(data,"Reward"));
 if(!reward.get())return out;
 PgsQuestCardRead result;
 if(!pgs_quest_preview_read_card(owner,md,active_session,quest.get(),reward.get(),result)){
  status("waiting","Quest card: reward not matched by research reader");return out;
 }
 out.species=result.species;out.display=result.display;out.name=result.name;
 out.ivs={result.attack,result.defense,result.stamina};
 // Only use a full existing encounter for the identical reward when it is available.
 if(quest.get()){
  try{
   if(enum_is(quest.get(),"QuestContext","Holoholo.Rpc.QuestProto.Types.Context","ChallengeQuest"))
    read_existing_encounter(quest.get(),reward.get(),out);
  }catch(const Failure&){} // Do not apply field encounter assumptions to other contexts.
 }
 if(!valid_species(out.species))status("waiting","Quest card: species not disclosed");
 return out;
}
void *request_icon(int species,void *display){
 void *manager=target(asset_manager);
 if(!manager){free_handle(asset_manager);manager=service("Niantic.Holoholo.AssetBundles","IPokemonAssetManager");
  require(manager,"Pokemon asset manager");asset_manager=weak(manager);request_method=nullptr;}
 if(!request_method){
  void *m=method(manager,"RequestSprite",4);
  auto param=[&](unsigned i){return fn<const void*(*)(void*,unsigned)>(exp("method_get_param"))(m,i);};
  require(typename_of(param(0))=="System.Int32"&&typename_of(param(1))=="Holoholo.Rpc.PokemonDisplayProto"&&typename_of(param(2))=="System.Boolean","RequestSprite parameters");
  const void *last=param(3);
  require(last&&!fn<bool(*)(const void*)>(exp("type_is_byref"))(last),"RequestSprite existing request ABI");
  const int kind=fn<int(*)(const void*)>(exp("type_get_type"))(last);
  void *last_class=fn<void*(*)(const void*)>(boot.meta.class_from_type)(last);
  require(last_class&&reference_kind(kind,fn<bool(*)(void*)>(exp("class_is_valuetype"))(last_class)),"RequestSprite existing request reference");
  request_method=m;
 }
 bool flag=false;void *args[]={&species,display,&flag,nullptr};return invoke(request_method,manager,args);
}
void *loaded_icon(void *request){
 void *promise=reference_field(request,"_assetPromise");require(promise,"icon promise");
 require(!field<bool>(promise,"errorCalled","System.Boolean"),"icon load failed");
 if(!field<bool>(promise,"completeCalled","System.Boolean"))return nullptr;
 return reference_field(promise,"completedValue");
}
struct Color4 {float r,g,b,a;};
struct Card {
 uintptr_t cell=0,display=0,request=0,shown=0,marker=0,art=0,grass=0,label=0;
 int species=0;
 IvTriplet ivs{};
 std::string name;
 Color4 marker_before{};
 bool marker_hidden=false;
};
void *instantiate_label=nullptr,*destroy_object=nullptr,*new_game_object=nullptr,*set_parent=nullptr;
std::deque<Card> cards;
constexpr size_t kCards=64;
void set_ref(void *o,const char *setter,void *value){void *a[]={value};call(o,setter,1,a);}
void set_active(void *go,bool value){void *a[]={&value};call(go,"SetActive",1,a);}
void remove_clone(uintptr_t &h){
 try{
  if(void *clone=target(h)){
   void *go=call(clone,"get_gameObject");set_active(go,false);
   if(destroy_object){void *a[]={go};invoke(destroy_object,nullptr,a);}
  }
 }catch(...){}
 free_handle(h);
}
void set_color(void *graphic,Color4 color){void *a[]={&color};call(graphic,"set_color",1,a);}
// Only our preview objects are destroyed. Every original child and sprite remains intact.
void restore(Card &c){
 try{
  if(c.marker_hidden){
   if(void *marker=target(c.marker)){
    Color4 current=unbox<Color4>(call(marker,"get_color"));
    if(current.a==0.f&&current.r==c.marker_before.r&&current.g==c.marker_before.g&&current.b==c.marker_before.b)
     set_color(marker,c.marker_before);
   }
  }
 }catch(...){}
 c.marker_hidden=false;
 remove_clone(c.label);remove_clone(c.grass);remove_clone(c.art);free_handle(c.marker);free_handle(c.shown);
}
void release(Card &c){
 restore(c);
 free_handle(c.request);free_handle(c.display);free_handle(c.cell);
}
void clear_cards(){for(auto &c:cards)release(c);cards.clear();free_handle(asset_manager);request_method=nullptr;}
void forget(void *self){
 for(auto it=cards.begin();it!=cards.end();){if(!target(it->cell)||target(it->cell)==self){release(*it);it=cards.erase(it);}else ++it;}
}
void set_vec2(void *t,const char *setter,float x,float y){float v[2]={x,y};void *a[]={v};call(t,setter,1,a);}
void *object_overload(const char *name,const char *p0,const char *p1=nullptr){
 void *k=class_of("UnityEngine","Object"),*it=nullptr;
 while(void *m=fn<void*(*)(const void*,void**)>(exp("class_get_methods"))(k,&it)){
  if(std::strcmp(fn<const char*(*)(void*)>(exp("method_get_name"))(m),name)!=0)continue;
  if(fn<bool(*)(void*)>(boot.meta.method_is_generic)(m)||fn<unsigned(*)(void*)>(boot.meta.method_get_param_count)(m)!=(p1?2u:1u))continue;
  uint32_t flags=0;if(!(fn<uint32_t(*)(void*,uint32_t*)>(boot.meta.method_get_flags)(m,&flags)&0x10))continue;
  auto param=[&](unsigned i){return typename_of(fn<const void*(*)(void*,unsigned)>(exp("method_get_param"))(m,i));};
  if(param(0)==p0&&(!p1||param(1)==p1))return m;
 }
 return nullptr;
}
// Clone the actual reward font as Egg Preview does; never edit the original itemName.
void show_label(void *cell,Card &c){
 if(c.label)return;
 try{
  void *source=reference_field(cell,"itemName");
  void *image=target(c.art);
  // Actual ItemName is HoloText : UnityEngine.UI.Text (serialized script 5700).
  if(!assignable(source,"UnityEngine.UI","Text")||!image)return;
  void *parent=call(call(image,"get_transform"),"get_parent");
  if(!exact(parent,"UnityEngine","RectTransform"))return;
  if(!instantiate_label)instantiate_label=object_overload("Instantiate","UnityEngine.Object","UnityEngine.Transform");
  if(!destroy_object)destroy_object=object_overload("Destroy","UnityEngine.Object");
  if(!instantiate_label||!destroy_object)return;
  std::string name=c.name.empty()?name_for(c.species):c.name;
  if(void *display=target(c.display)){
   try{
    const void *type=fn<void*(*)(void*)>(boot.meta.field_get_type)(field_info(display,"Gender"));
    const std::string type_name=typename_of(type);
    if(enum_is(display,"Gender",type_name.c_str(),"Male"))name+=" \u2642";
    else if(enum_is(display,"Gender",type_name.c_str(),"Female"))name+=" \u2640";
   }catch(const Failure&){}
  }
  name+=iv_label(c.ivs); // Same percentage and tier colors as the egg labels; empty when unavailable.
  void *args[]={source,parent};Root label(invoke(instantiate_label,nullptr,args));
  if(!label.get())return;
  c.label=strong(label.get());require(c.label,"label handle");
  require(klass(label.get())==klass(source),"label clone type");
  void *go=call(label.get(),"get_gameObject");
  set_ref(go,"set_name",managed_string("PGSQuestPreviewLabel"));
  bool no=false,yes=true;void *n[]={&no},*y[]={&yes};
  call(label.get(),"set_raycastTarget",1,n);call(label.get(),"set_supportRichText",1,y);
  // Cloned decoration must not intercept taps or retain unrelated descendants.
  void *clone_transform=call(label.get(),"get_transform");
  int children=unbox<int>(call(clone_transform,"get_childCount"));require(children>=0&&children<=16,"label children");
  for(int i=0;i<children;i++){void *idx[]={&i};set_active(call(call(clone_transform,"GetChild",1,idx),"get_gameObject"),false); }
  call(label.get(),"set_enabled",1,y);
  void *t=call(label.get(),"get_transform");
  // Separate, unscaled label below the enlarged Pokemon. Never cover the delete control.
  set_vec2(t,"set_anchorMin",-0.30f,-0.76f);set_vec2(t,"set_anchorMax",1.30f,-0.24f);
  set_vec2(t,"set_pivot",0.5f,0.5f);set_vec2(t,"set_sizeDelta",0,0);set_vec2(t,"set_anchoredPosition",0,0);
  float one[3]={1,1,1};void *scale[]={one};call(t,"set_localScale",1,scale);
  int middle=4;void *align[]={&middle};call(label.get(),"set_alignment",1,align);
  int base_font=unbox<int>(call(source,"get_fontSize"));
  int max_font=base_font<10?10:base_font>40?40:base_font,min_font=8;
  void *maxargs[]={&max_font},*minargs[]={&min_font};
  call(label.get(),"set_resizeTextForBestFit",1,y);
  call(label.get(),"set_resizeTextMinSize",1,minargs);call(label.get(),"set_resizeTextMaxSize",1,maxargs);
  float dark[4]={0.20f,0.24f,0.26f,1};void *color[]={dark};call(label.get(),"set_color",1,color);
  call(t,"SetAsLastSibling");set_active(go,true);
  set_ref(label.get(),"set_text",managed_string(name));
 }catch(const Failure&){remove_clone(c.label);status("warning","Quest card: label unavailable");}
}
// Same exact constructor and parenting overloads as Egg Preview.
void *instance_overload(const char *owner,const char *name,const char *p0,const char *p1=nullptr){
 void *k=class_of("UnityEngine",owner),*it=nullptr;
 while(void *m=fn<void*(*)(const void*,void**)>(exp("class_get_methods"))(k,&it)){
  if(std::strcmp(fn<const char*(*)(void*)>(exp("method_get_name"))(m),name)!=0)continue;
  if(fn<bool(*)(void*)>(boot.meta.method_is_generic)(m)||fn<unsigned(*)(void*)>(boot.meta.method_get_param_count)(m)!=(p1?2u:1u))continue;
  uint32_t flags=0;if(fn<uint32_t(*)(void*,uint32_t*)>(boot.meta.method_get_flags)(m,&flags)&0x10)continue;
  auto param=[&](unsigned i){return typename_of(fn<const void*(*)(void*,unsigned)>(exp("method_get_param"))(m,i));};
  if(param(0)==p0&&(!p1||param(1)==p1))return m;
 }
 return nullptr;
}
void *marker_get_component=nullptr;
void *marker_component(void *transform){
 require(marker_get_component,"GetComponent(System.Type)");
 Root type(class_type_object(class_of("UnityEngine.UI","Image")));
 void *a[]={type.get()};return invoke(marker_get_component,transform,a);
}
struct Stock {void *root=nullptr,*transform=nullptr,*marker=nullptr;};
Stock find_stock(void *cell){
 Stock out;
 void *root=typed_reference(cell,"hiddenPokemonRoot","UnityEngine","GameObject");
 if(!root||!boolean(call(root,"get_activeInHierarchy")))return out;
 void *t=call(root,"get_transform");if(!exact(t,"UnityEngine","RectTransform"))return out;
 void *marker=marker_component(t);
 if(!assignable(marker,"UnityEngine.UI","Image")||!boolean(call(marker,"get_enabled")))return out;
 // No stock sprite load, child name or grass sprite gate. Preserve all stock children.
 out.root=root;out.transform=t;out.marker=marker;return out;
}
bool name_is(void *o,const char *name){
 if(!o)return false;
 Root s(call(o,"get_name"));if(!exact(s.get(),"System","String"))return false;
 int n=fn<int(*)(void*)>(exp("string_length"))(s.get());
 if(n<0||size_t(n)!=std::strlen(name))return false;
 auto p=fn<const uint16_t*(*)(void*)>(boot.runtime.string_chars)(s.get());
 if(!p)return false;
 for(int i=0;i<n;i++)if(p[i]!=uint8_t(name[i]))return false;
 return true;
}
// In the inspected 0.439.0 prefab the stock Hidding root has a separate Pokemon/Image
// child with ic_grass. The owner explicitly requires grass BEHIND the Pokemon.
// Keep the original background when visible; otherwise copy only that verified graphic.
// Missing or ambiguous grass never blocks the art.
void ensure_background_grass(const Stock &stock,Card &c){
 try{
  void *grass=nullptr;int count=unbox<int>(call(stock.transform,"get_childCount"));
  if(count<1||count>16)return;
  for(int i=0;i<count;i++){
   void *args[]={&i};void *child=call(stock.transform,"GetChild",1,args);
   if(!name_is(call(child,"get_gameObject"),"Pokemon"))continue;
   void *image=marker_component(child);
   if(!exact(image,"UnityEngine.UI","Image"))continue;
   void *sprite=call(image,"get_overrideSprite");if(!sprite)sprite=call(image,"get_sprite");
   if(!name_is(sprite,"ic_grass"))continue;
   if(grass){remove_clone(c.grass);return;}
   grass=image;
  }
  if(!grass){remove_clone(c.grass);return;}
  void *grass_go=call(grass,"get_gameObject");
  Color4 color=unbox<Color4>(call(grass,"get_color"));
  const bool original_visible=boolean(call(grass_go,"get_activeInHierarchy"))&&
   boolean(call(grass,"get_enabled"))&&color.a>0.f;
  if(original_visible){remove_clone(c.grass);return;} // original grass stays untouched
  if(c.grass)return;
  // Clone only the verified leaf Image (no unrelated children) and keep it noninteractive.
  if(unbox<int>(call(call(grass,"get_transform"),"get_childCount"))!=0)return;
  void *args[]={grass,stock.transform};Root clone(invoke(instantiate_label,nullptr,args));
  if(!clone.get())return;
  c.grass=strong(clone.get());require(c.grass,"grass handle");
  require(exact(clone.get(),"UnityEngine.UI","Image"),"grass clone type");
  void *go=call(clone.get(),"get_gameObject");set_ref(go,"set_name",managed_string("PGSQuestPreviewGrass"));
  bool no=false,yes=true;void *n[]={&no},*y[]={&yes};
  call(clone.get(),"set_raycastTarget",1,n);call(clone.get(),"set_enabled",1,y);
  color.a=1.f;set_color(clone.get(),color);
  call(call(clone.get(),"get_transform"),"SetAsFirstSibling");set_active(go,true);
 }catch(...){remove_clone(c.grass);}
}
// Unity UI draws later siblings on top. Preserve stock sibling order; move only our own
// preview objects. Recheck after asynchronous children appear or the card is refreshed.
void order_preview_layers(const Stock &stock,Card &c){
 void *art=target(c.art);if(!art)return;
 void *t=call(art,"get_transform");
 void *label=target(c.label);
 void *lt=label?call(label,"get_transform"):nullptr;
 if(lt&&call(lt,"get_parent")!=stock.transform)lt=nullptr;
 int count=unbox<int>(call(stock.transform,"get_childCount"));
 if(count<1)return;
 int art_index=unbox<int>(call(t,"GetSiblingIndex"));
 if(lt){
  int label_index=unbox<int>(call(lt,"GetSiblingIndex"));
  if(art_index!=count-2||label_index!=count-1){
   call(t,"SetAsLastSibling");
   call(lt,"SetAsLastSibling");
  }
 }else if(art_index!=count-1)call(t,"SetAsLastSibling");
}
void *new_preview_object(void *parent){
 // Egg Preview's GameObject(string, Type[]) pattern with the managed array write barrier.
 Root types(fn<void*(*)(void*,uintptr_t)>(boot.runtime.array_new)(class_of("System","Type"),2));
 require(types.get(),"art types");
 int i=0;
 for(const char *component:{"RectTransform","Image"}){
  Root type(class_type_object(class_of(i==0?"UnityEngine":"UnityEngine.UI",component)));
  require(type.get(),"art component type");
  void **slot=reinterpret_cast<void**>(static_cast<char*>(types.get())+32+i++*8);
  fn<void(*)(void*,void**,void*)>(exp("gc_wbarrier_set_field"))(types.get(),slot,type.get());
 }
 Root go(fn<void*(*)(void*)>(boot.runtime.object_new)(class_of("UnityEngine","GameObject")));
 require(go.get(),"art object");
 Root name(managed_string("PGSQuestPreviewSprite"));
 void *ctor_args[]={name.get(),types.get()};invoke(new_game_object,go.get(),ctor_args);
 try{
  set_active(go.get(),false);
  bool keep_world=false;void *parent_args[]={parent,&keep_world};
  invoke(set_parent,call(go.get(),"get_transform"),parent_args);
  return go.get();
 }catch(...){try{void *args[]={go.get()};invoke(destroy_object,nullptr,args);}catch(...){}throw;}
}
void draw(Card &c){
 void *cell=target(c.cell);if(!cell)return;
 Stock stock=find_stock(cell);
 if(!stock.marker){
  if(c.art)restore(c);
  status("waiting","Quest card: waiting for active reward area");return;
 }
 if(c.art){
  void *art=target(c.art);
  if(target(c.marker)==stock.marker&&art&&call(art,"get_sprite")==target(c.shown)){
   Color4 current=unbox<Color4>(call(stock.marker,"get_color"));
   if(current.a>0.f){c.marker_before=current;current.a=0.f;set_color(stock.marker,current);c.marker_hidden=true;}
   ensure_background_grass(stock,c);show_label(cell,c);order_preview_layers(stock,c);return;
  }
  restore(c);
 }
 if(!may_replace(c.species,true,true,true))return;
 if(!c.request){c.request=strong(request_icon(c.species,target(c.display)));require(c.request,"icon request");status("waiting","Quest card: loading sprite");}
 void *sprite=loaded_icon(target(c.request));if(!sprite)return;
 require(exact(sprite,"UnityEngine","Sprite"),"loaded sprite");
 c.marker=weak(stock.marker);c.shown=strong(sprite);require(c.marker&&c.shown,"stock handles");
 Root go(new_preview_object(stock.transform));require(go.get(),"sprite object");
 try{
  Root art(marker_component(call(go.get(),"get_transform")));
  require(art.get(),"sprite component");c.art=strong(art.get());require(c.art,"sprite handle");
  require(exact(art.get(),"UnityEngine.UI","Image"),"sprite component type");
  bool no=false,yes=true;void *n[]={&no},*y[]={&yes};
  call(art.get(),"set_raycastTarget",1,n);call(art.get(),"set_preserveAspect",1,y);
  set_color(art.get(),Color4{1,1,1,1});set_ref(art.get(),"set_sprite",sprite);
  void *t=call(art.get(),"get_transform");
  set_vec2(t,"set_anchorMin",0,0);set_vec2(t,"set_anchorMax",1,1);
  set_vec2(t,"set_pivot",0.5f,0.5f);set_vec2(t,"set_sizeDelta",0,0);set_vec2(t,"set_anchoredPosition",0,0);
  float enlarged[3]={kSpriteScale,kSpriteScale,1.f};void *scale[]={enlarged};call(t,"set_localScale",1,scale);
  call(t,"SetAsLastSibling");call(art.get(),"set_enabled",1,y);set_active(go.get(),true);
  // Hide only the original question-mark graphic after the new sprite is ready.
  c.marker_before=unbox<Color4>(call(stock.marker,"get_color"));
  Color4 hidden=c.marker_before;hidden.a=0.f;set_color(stock.marker,hidden);c.marker_hidden=true;
  ensure_background_grass(stock,c);
  show_label(cell,c);
  order_preview_layers(stock,c);
  status("ready",valid_ivs(c.ivs)?"Quest card: sprite and IVs displayed":"Quest card: sprite displayed; IVs not disclosed");
 }catch(...){if(!c.art){try{void *args[]={go.get()};invoke(destroy_object,nullptr,args);}catch(...){}}throw;}
}
void fault(const char *why){
 status("warning",std::string("Quest card: ")+why);
 if(++failures>=3){enabled.store(false);faulted.store(true);clear_cards();status("error",std::string("Quest card preview stopped: ")+why);}
}
void hook_do_update(void *self,void *data,const void *info){
 const auto orig=original_update.load(std::memory_order_acquire);
 // Hook engine installs synchronously on the Unity owner thread. Never draw on a foreign thread.
 if(!orig)return;
 const bool ours=self&&owner==uint64_t(gettid())&&!busy;
 if(ours){try{forget(self);}catch(...){}}
 orig(self,data,info);
 if(!ours||!enabled.load(std::memory_order_acquire)||faulted.load(std::memory_order_acquire))return;
 struct Guard{Guard(){busy=true;}~Guard(){busy=false;}}guard;
 try{
  if(configured_session()!=active_session)return;
  if(klass(self)!=reward_class)return;
  status("waiting","Quest card: original reward received");
  Root data_root(data);
  Reward r=read_reward(data_root.get());if(!valid_species(r.species))return;
  if(cards.size()>=kCards){release(cards.front());cards.pop_front();}
  cards.emplace_back();Card &c=cards.back();c.cell=weak(self);c.species=r.species;c.ivs=r.ivs;c.name=r.name;c.display=strong(r.display);
  require(c.cell,"cell handle");draw(c);failures=0;
 }catch(const Failure &f){forget(self);fault(f.where);}
 catch(...){forget(self);fault("native failure");}
}
void install(){
 const auto *api=static_cast<const PGS_MetaApi*>(pgs_runtime_metadata_api(1));
 require(api&&api->validate_method&&boot.module_base,"metadata API");
 require(boot.runtime.gchandle_new&&boot.runtime.gchandle_new_weakref&&boot.runtime.gchandle_get_target&&boot.runtime.gchandle_free,"GC handles");
 reward_class=class_of("Niantic.Holoholo.Quests","QuestRewardItem");
 static const uint8_t bytes[]=PGS_GAME_QUEST_CARD_CPP_REWARD_DO_UPDATE_FINGERPRINT;
 static_assert(sizeof(bytes)==24,"24-byte prologue");
 PGS_MetaMethodQuery q{};q.version=1;q.size=sizeof(q);q.owner=reward_class;q.name="DoUpdate";
 q.return_type="System.Void";q.return_match=PGS_MD_MATCH_EXACT;q.param_count=1;
 q.expected_code=static_cast<const char*>(boot.module_base)+PGS_GAME_QUEST_CARD_CPP_REWARD_DO_UPDATE_RVA;
 q.prologue=bytes;q.prologue_len=sizeof(bytes);
 PGS_MetaMethodResult r{};const int rc=api->validate_method(&q,&r);
 static std::string why;why="DoUpdate metadata (code "+std::to_string(rc)+")";require(rc==0&&r.code,why.c_str());
 const void *type=fn<const void*(*)(const void*,unsigned)>(exp("method_get_param"))(r.method,0);
 require(type&&!fn<bool(*)(const void*)>(exp("type_is_byref"))(type)&&fn<int(*)(const void*)>(exp("type_get_type"))(type)==0x12,"Data reference ABI");
 data_class=fn<void*(*)(const void*)>(boot.meta.class_from_type)(type);
 require(data_class&&!fn<bool(*)(void*)>(exp("class_is_valuetype"))(data_class)&&
  fn<void*(*)(void*)>(exp("class_get_declaring_type"))(data_class)==reward_class&&
  std::strcmp(fn<const char*(*)(void*)>(exp("class_get_name"))(data_class),"Data")==0,"QuestRewardItem.Data");
 new_game_object=instance_overload("GameObject",".ctor","System.String","System.Type[]");
 set_parent=instance_overload("Transform","SetParent","UnityEngine.Transform","System.Boolean");
 marker_get_component=instance_overload("Component","GetComponent","System.Type");
 instantiate_label=object_overload("Instantiate","UnityEngine.Object","UnityEngine.Transform");
 destroy_object=object_overload("Destroy","UnityEngine.Object");
 require(new_game_object&&set_parent&&marker_get_component&&instantiate_label&&destroy_object&&boot.runtime.array_new&&boot.runtime.object_new,"preview art construction");
 // No second hook: there is no partial two-hook install and the real MethodInfo is forwarded.
 void *orig=nullptr;const int hr=pgs_hook(const_cast<void*>(r.code),reinterpret_cast<void*>(hook_do_update),&orig);
 if(orig)original_update.store(reinterpret_cast<Update>(orig),std::memory_order_release);
 require(hr==0&&orig,"DoUpdate hook");
 installed.store(true,std::memory_order_release);status("ready","Quest card preview ready");
}
} // namespace

void pgs_quest_card_tick(uint64_t tid,const void *metadata){
 if(busy||!tid||tid!=uint64_t(gettid())||(owner&&owner!=tid))return;
 struct Guard{Guard(){busy=true;}~Guard(){busy=false;}}guard;owner=tid;
 md=static_cast<const PgsSharedMetadataOutput*>(metadata);
 const std::string session=configured_session();
 if(session!=active_session){clear_cards();active_session=session;last_card_status.clear();
  if(!session.empty()&&installed.load(std::memory_order_acquire))status("waiting","Quest card: waiting for original research cards");
 }
 enabled.store(!session.empty(),std::memory_order_release);
 if(faulted.load(std::memory_order_acquire)){if(!session.empty())status("error",last_card_error.empty()?"Quest card: stopped; restart required":last_card_error);return;}
 if(!installed.load(std::memory_order_acquire)){
  try{
   if(!ready){auto api=static_cast<const PgsBootApi*>(pgs_runtime_bootstrap_api(1));boot.version=1;boot.size=sizeof(boot);require(api&&api->snapshot(&boot)==0,"Runtime unavailable");ready=true;}
   install();
  }catch(const Failure &f){faulted.store(true);status("error",std::string("Quest card preview unavailable: ")+f.where);return;}
  catch(...){faulted.store(true);status("error","Quest card preview unavailable");return;}
 }
 if(session.empty())return;
 const uint64_t now=clock_ms();if(now<next_pass)return;next_pass=now+150;
 for(auto it=cards.begin();it!=cards.end();){
  if(!target(it->cell)||!valid_species(it->species)){release(*it);it=cards.erase(it);continue;}
  try{draw(*it);++it;}catch(const Failure &f){status("warning",std::string("Quest card: ")+f.where);release(*it);it=cards.erase(it);if(++failures>=3){faulted.store(true);enabled.store(false);clear_cards();status("error",f.where);break;}}
  catch(...){release(*it);it=cards.erase(it);if(++failures>=3){faulted.store(true);enabled.store(false);clear_cards();status("error","native failure");break;}}
 }
}
void pgs_quest_card_stop(uint64_t tid){
 if(owner&&owner!=tid)return;
 enabled.store(false,std::memory_order_release);clear_cards();active_session.clear();last_card_status.clear();
}
