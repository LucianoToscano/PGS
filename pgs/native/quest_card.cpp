#include "quest_card.h"
#include "quest_preview.h"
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
#include <vector>
// Reward preview on the game's own field-research card (PGS #525).
//
// The game builds one QuestListChallengeItemView per field research card; each card owns rewardItems,
// one QuestRewardItem per reward. A quest whose reward is a Pokemon encounter draws a question mark
// (missingSpriteQuestionMark) over a hidden Pokemon area (hiddenPokemonRoot) until the reward is
// claimed. This module labels that card instead, following Egg Preview exactly:
//
//   * QuestListChallengeItemView.ResetData(Object) is hooked and signature-validated against the game's
//     own metadata (RVA + 24-byte prologue from the generated profile) before installing, so a build
//     that differs is refused rather than corrupted. ResetData is what the game calls when a card is
//     (re)bound or recycled, which is precisely when a label must be recomputed.
//   * The species is the one the read-only reader already published for that quest instance
//     ("quest-preview"), matched by QuestId. Nothing is derived from task text, template, map or web.
//   * The sprite comes from the game's own IPokemonAssetManager.RequestSprite, as Egg Preview does, and
//     only the game's loaded asset is shown. No bundled art, no guessed species, no invented CP/IV.
//   * The game's own question mark is hidden only while a correct sprite is actually drawn, and restored
//     on reuse, on stop and when the setting is turned off.
//
// While the setting is off the hook still tracks cards but draws nothing, so turning it on reaches
// cards that were built before it (the reason the egg hook is installed early too).
namespace {
struct Failure {const char *where;};
void require(bool ok,const char *where){if(!ok)throw Failure{where};}
template<class F>F fn(void *p){require(p,"missing runtime export");return reinterpret_cast<F>(p);}
PgsBootBinding boot{};uint64_t owner=0;bool ready=false,busy=false;
std::atomic<bool> enabled{false},installed{false},faulted{false};
int install_failures=0;

void *exp(const char *name){std::string n="il2cpp_";n+=name;void *p=dlsym(boot.handle,n.c_str());require(p,name);return p;}
void *klass(void *o){require(o,"null object");return fn<void*(*)(void*)>(boot.runtime.object_get_class)(o);}
std::string typename_of(const void *type){char *p=fn<char*(*)(const void*)>(boot.meta.type_get_name)(type);require(p,"type name");std::string s=p;fn<void(*)(void*)>(boot.meta.mem_free)(p);return s;}
std::string class_name(void *o){return fn<const char*(*)(void*)>(exp("class_get_name"))(klass(o));}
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
void *optional_method(void *o,const char *name,int count){return o?fn<void*(*)(void*,const char*,int)>(boot.meta.class_get_method_from_name)(klass(o),name,count):nullptr;}
void *invoke(void *m,void *o,void **args=nullptr){void *ex=nullptr;void *v=fn<void*(*)(void*,void*,void**,void**)>(boot.runtime.runtime_invoke)(m,o,args,&ex);require(!ex,"managed call failed");return v;}
void *call(void *o,const char *name,int n=0,void **args=nullptr){return invoke(method(o,name,n),o,args);}
void *try_call(void *o,const char *name,int n=0,void **args=nullptr){
 if(!o)return nullptr;
 void *m=fn<void*(*)(void*,const char*,int)>(boot.meta.class_get_method_from_name)(klass(o),name,n);
 if(!m||fn<unsigned(*)(void*)>(boot.meta.method_get_param_count)(m)!=unsigned(n))return nullptr;
 void *ex=nullptr;void *v=fn<void*(*)(void*,void*,void**,void**)>(boot.runtime.runtime_invoke)(m,o,args,&ex);
 return ex?nullptr:v;}
template<class T>T unbox(void *o){require(o,"boxed value");T v{};auto p=fn<void*(*)(void*)>(boot.runtime.object_unbox)(o);require(p,"boxed value");std::memcpy(&v,p,sizeof(v));return v;}
int unbox_int(void *o){if(!o)return 0;try{return unbox<int>(o);}catch(const Failure&){return 0;}}
void *class_of(const char *ns,const char *name);
void status(const char *state,const std::string &message);
void *managed_string(const std::string &s){void *v=fn<void*(*)(const char*)>(boot.runtime.string_new)(s.c_str());require(v,"string");return v;}
// UTF-16 managed string to UTF-8, bounded. Only used for identities and names, never for tasks.
std::string text_of(void *o){
 if(!o)return {};
 if(klass(o)!=class_of("System","String"))return {};
 const int n=fn<int(*)(void*)>(exp("string_length"))(o);
 if(n<=0||n>512)return {};
 const uint16_t *p=fn<const uint16_t*(*)(void*)>(boot.runtime.string_chars)(o);
 if(!p)return {};
 std::string out;out.reserve(size_t(n));
 for(int i=0;i<n;i++){const uint32_t c=p[i];
  if(c<0x80)out+=char(c);
  else if(c<0x800){out+=char(0xc0|(c>>6));out+=char(0x80|(c&0x3f));}
  else{out+=char(0xe0|(c>>12));out+=char(0x80|((c>>6)&0x3f));out+=char(0x80|(c&0x3f));}}
 return out;}
void *class_type_object(void *k){return fn<void*(*)(void*)>(exp("type_get_object"))(fn<void*(*)(void*)>(boot.meta.class_get_type)(k));}
void *class_of(const char *ns,const char *name){
 const auto *api=static_cast<const PGS_MetaApi*>(pgs_runtime_metadata_api(1));require(api,"metadata API");
 PGS_MetaClassQuery q{};q.version=1;q.size=sizeof(q);q.name_space=ns;q.name=name;q.canonical_match=PGS_MD_MATCH_EXACT;
 PGS_MetaClassResult out{};require(api->resolve_class(&q,&out)==0&&out.klass,name);
 return const_cast<void*>(out.klass);}

// The survey delivered the class and method names (QuestListChallengeItemView, ResetData) but not the
// namespace they live in, and the resolver looks a class up per assembly by (namespace, name). The
// namespaces below are only search HINTS; the class found is accepted only if its full type name really
// ends in ".QuestListChallengeItemView", so a wrong hint can fail to find it but can never select a
// different type. Which hint matched is reported, so the list can be narrowed from evidence later.
void *view_class(){
 const auto *api=static_cast<const PGS_MetaApi*>(pgs_runtime_metadata_api(1));require(api,"metadata API");
 static const char *const hints[]={"Niantic.Holoholo.Quests","Niantic.Holoholo","Niantic",""};
 for(const char *hint:hints){
  PGS_MetaClassQuery q{};q.version=1;q.size=sizeof(q);q.name_space=hint;q.name="QuestListChallengeItemView";
  q.canonical=".QuestListChallengeItemView";q.canonical_match=PGS_MD_MATCH_SUFFIX;
  PGS_MetaClassResult out{};
  if(api->resolve_class(&q,&out)==0&&out.klass){
   static std::string note;const std::string found=hint[0]?hint:"(global)";
   if(note!=found){note=found;status("ready",std::string("Quest card class in ")+found);}
   return const_cast<void*>(out.klass);}
 }
 require(false,"QuestListChallengeItemView");
 return nullptr;}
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
void event(const std::string &json){auto tr=transport();if(!tr)return;PgsRuntimeTransportString strings[]={{"quest-card",11},{json.c_str(),uint32_t(json.size())}};tr->emit(19,nullptr,0,strings,2);}
// The setting rides on the research config string the native side already reads: R3|preview|... keeps
// the whole R2 body, so an R2 build (preview off) means this hook draws nothing.
bool configured(){
 auto tr=transport();if(!tr)return false;
 PGSRuntimeTransportSample a{};char s[1024];uint32_t n=0;
 if(tr->sample(&a)||!a.snapshot_fresh||a.fault)return false;
 if(tr->get_string(13,s,sizeof(s),&n)||n>=sizeof(s))return false;
 pgs_research::Config c;
 return n!=0&&pgs_research::parse(s,n,c)&&c.valid&&c.preview;
}

void status(const char *state,const std::string &message){
 std::string json="{\"state\":\"";json+=state;json+="\",\"message\":\"";
 for(char c:message){if(c=='"'||c=='\\')json+='\\';if(uint8_t(c)>=0x20)json+=c;}
 json+="\"}";event(json);}

uintptr_t weak(void *o){return o?fn<uintptr_t(*)(void*,int)>(boot.runtime.gchandle_new_weakref)(o,0):0;}
void *target(uintptr_t h){return h?fn<void*(*)(uintptr_t)>(boot.runtime.gchandle_get_target)(h):nullptr;}
void free_handle(uintptr_t &h){if(h){fn<void(*)(uintptr_t)>(boot.runtime.gchandle_free)(h);h=0;}}

// ---- the reveal ------------------------------------------------------------------------------
// The reader (quest_preview.cpp) owns the single decision of what a card may show. Nothing is parsed,
// re-derived or guessed here: an ambiguous, absent or unreadable encounter stays 0 and the card keeps the
// game's "?".
int revealed_species(const std::string &quest_id){
 if(quest_id.empty())return 0;
 int species=0;
 return pgs_quest_preview_species(quest_id.c_str(),&species)?species:0;}

// ---- the game's own sprite -------------------------------------------------------------------
void *request_method=nullptr;uintptr_t asset_manager=0;
void *request_icon(int species){
 void *manager=target(asset_manager);
 if(!manager){
  free_handle(asset_manager);
  manager=service("Niantic.Holoholo.AssetBundles","IPokemonAssetManager");
  require(manager,"Pokemon asset manager");
  asset_manager=weak(manager);request_method=nullptr;}
 if(!request_method){
  void *m=method(manager,"RequestSprite",4);
  auto param=[&](unsigned i){return typename_of(fn<const void*(*)(void*,unsigned)>(exp("method_get_param"))(m,i));};
  require(param(0)=="System.Int32"&&param(2)=="System.Boolean","RequestSprite parameters");
  request_method=m;}
 bool flag=false;void *args[]={&species,nullptr,&flag,nullptr};
 return invoke(request_method,manager,args);}
void *loaded_icon(void *request){
 void *promise=reference_field(request,"_assetPromise");require(promise,"icon promise");
 require(!field<bool>(promise,"errorCalled","System.Boolean"),"icon load failed");
 if(!field<bool>(promise,"completeCalled","System.Boolean"))return nullptr;
 return reference_field(promise,"completedValue");}

// ---- one card ---------------------------------------------------------------------------------
// The art is parented under the card's own reward image, so it inherits the card's layout and is
// destroyed with the cell. Weak handles: a recycled or destroyed card is dropped on its next pass.
struct Card {
 uintptr_t view=0;   // QuestListChallengeItemView
 uintptr_t art=0;    // the Image added as PGSPreviewReward
 uintptr_t icon=0;   // the RequestSprite promise, held while loading
 int species=0;
 bool shown=false;
};
std::deque<Card> cards;
constexpr size_t kCards=64;
Card *track_card(void *view){
 for(Card &c:cards)if(target(c.view)==view)return &c;
 if(cards.size()>=kCards){Card &old=cards.front();free_handle(old.art);free_handle(old.icon);free_handle(old.view);cards.pop_front();}
 cards.push_back(Card{});Card &c=cards.back();c.view=weak(view);
 return &c;}

// The reward cell's image is the anchor: it is where the game would draw the Pokemon and where the
// question mark is, so a correct sprite lands on the bush instead of over the task text.
void *reward_cell(void *view){
 void *items=optional_reference_field(view,"rewardItems");if(!items)return nullptr;
 int zero=0;void *args[]={&zero};
 return try_call(items,"get_Item",1,args);}
void *reward_image(void *view){
 void *cell=reward_cell(view);if(!cell)return nullptr;
 void *image=optional_reference_field(cell,"image");
 if(image)return image;
 return optional_reference_field(cell,"missingSpriteQuestionMark");}

// Hides the game's own question mark only while our sprite is drawn; restores it otherwise.
void set_question_mark(void *view,bool shown){
 void *cell=reward_cell(view);if(!cell)return;
 void *mark=optional_reference_field(cell,"missingSpriteQuestionMark");if(!mark)return;
 bool active=!shown;void *args[]={&active};
 if(void *go=try_call(mark,"get_gameObject"))try_call(go,"SetActive",1,args);}

void hide_art(Card &c){
 void *art=target(c.art);
 if(art){bool off=false;void *a[]={&off};try_call(art,"SetActive",1,a);}
 free_handle(c.icon);c.shown=false;c.species=0;}

void draw(void *view,Card &c,int species){
 if(!c.art){
  void *anchor=reward_image(view);require(anchor,"reward image");
  void *anchor_go=call(anchor,"get_gameObject");
  // A copy of the card's own reward image keeps the size and layout the game already solved for.
  void *copy=try_call(anchor_go,"Instantiate");
  require(copy,"reward image copy");
  void *copy_transform=call(copy,"get_transform");
  void *parent=call(anchor_go,"get_transform");
  bool world=false;void *parent_args[]={parent,&world};
  try_call(copy_transform,"SetParent",2,parent_args);
  void *name=managed_string("PGSPreviewReward");void *name_args[]={name};
  try_call(copy,"set_name",1,name_args);
  c.art=weak(copy);}
 void *art=target(c.art);require(art,"reward art");
 void *art_go=call(art,"get_gameObject");
 bool on=true;void *on_args[]={&on};try_call(art_go,"SetActive",1,on_args);
 if(!c.icon||c.species!=species){free_handle(c.icon);c.icon=weak(request_icon(species));c.species=species;require(c.icon,"icon request");}
 if(void *sprite=loaded_icon(target(c.icon))){
  void *image_type=class_type_object(class_of("UnityEngine.UI","Image"));void *type_args[]={image_type};
  void *image=try_call(art,"GetComponent",1,type_args);
  if(image){void *sargs[]={sprite};try_call(image,"set_sprite",1,sargs);}
 }
 c.shown=true;
 set_question_mark(view,true);}

void render(void *view,Card *c){
 if(!enabled.load(std::memory_order_acquire)){if(c)hide_art(*c);set_question_mark(view,false);return;}
 // The card's own quest id is the identity the reader keyed the reveal on.
 std::string id;
 try{
  void *data=optional_reference_field(view,"data");
  if(data)id=text_of(optional_reference_field(data,"QuestId"));
 }catch(const Failure&){id.clear();}
 if(id.empty()){if(c)hide_art(*c);set_question_mark(view,false);return;}
 const int species=revealed_species(id);
 if(species<1){if(c)hide_art(*c);set_question_mark(view,false);return;}
 if(!c)return;
 try{draw(view,*c,species);}
 catch(const Failure &f){
  hide_art(*c);set_question_mark(view,false);
  static std::string note;if(note!=f.where){note=f.where;status("warning",std::string("Reward sprite not drawn: ")+f.where);}
  throw;}
}

// ResetData is an instance method, so its receiver (the view itself) arrives in the first argument
// register. install() refuses anything else before it hooks, and hook_reset_data re-checks the identity
// on the object it was handed: a card that is not a QuestListChallengeItemView is left untouched.
// ResetData(Object): the receiver is the view, the single argument is passed through untouched.
using ResetData=void(*)(void*,void*);
std::atomic<ResetData> original{nullptr};
void hook_reset_data(void *self,void *data){
 void *view=self;
 // The receiver is the view. Reading any field of `data` here would be a layout guess: the metadata
 // survey reported it only as System.Object, so it is passed through and never inspected.
 original.load(std::memory_order_acquire)(self,data);
 if(!view||faulted.load(std::memory_order_acquire))return;
 try{Card *c=track_card(view);render(view,c);}
 catch(const Failure &f){
  ++install_failures;
  if(install_failures>=3){faulted.store(true,std::memory_order_release);status("error",std::string("Quest Preview stopped: ")+f.where);}
 }catch(...){
  ++install_failures;
  if(install_failures>=3){faulted.store(true,std::memory_order_release);status("error","Quest Preview stopped: native failure");}
 }
}

void install(){
 const auto *api=static_cast<const PGS_MetaApi*>(pgs_runtime_metadata_api(1));
 require(api&&api->resolve_class&&api->validate_method,"metadata API");
 require(boot.module_base,"il2cpp module");
 void *owner_class=view_class();
 static const uint8_t prologue[]=PGS_GAME_QUEST_CARD_CPP_RESET_DATA_FINGERPRINT;
 static_assert(sizeof(prologue)==24,"24-byte prologue");
 // `this` must reach the replacement in the receiver register: an instance method only. The static flag
 // is read from the same MethodInfo the validator checks, exactly as account_host.cpp does.
 void *info=fn<void*(*)(void*,const char*,int)>(boot.meta.class_get_method_from_name)(owner_class,"ResetData",1);
 require(info,"ResetData");
 uint32_t iflags=0;const uint32_t mflags=fn<uint32_t(*)(void*,uint32_t*)>(boot.meta.method_get_flags)(info,&iflags);
 require(!(mflags&0x10),"ResetData must be an instance method");
 PGS_MetaMethodQuery q{};q.version=1;q.size=sizeof(q);q.owner=owner_class;q.name="ResetData";
 q.return_type="System.Void";q.return_match=PGS_MD_MATCH_EXACT;q.param_count=1;
 q.is_static=0;
 q.expected_code=static_cast<const char*>(boot.module_base)+PGS_GAME_QUEST_CARD_CPP_RESET_DATA_RVA;
 q.prologue=prologue;q.prologue_len=sizeof(prologue);
 PGS_MetaMethodResult r{};const int rc=api->validate_method(&q,&r);
 static std::string why;why="ResetData signature (code "+std::to_string(rc)+")";
 require(rc==0&&r.code,why.c_str());
 const void *p0=fn<const void*(*)(const void*,unsigned)>(exp("method_get_param"))(r.method,0);
 // ResetData's only parameter was reported as System.Object by the metadata survey; accept object only.
 require(p0&&typename_of(p0)=="System.Object","ResetData parameter");
 require(boot.runtime.gchandle_new_weakref&&boot.runtime.gchandle_get_target&&boot.runtime.gchandle_free,"weak handles");
 void *orig=nullptr;const int hr=pgs_hook(const_cast<void*>(r.code),reinterpret_cast<void*>(hook_reset_data),&orig);
 if(orig)original.store(reinterpret_cast<ResetData>(orig),std::memory_order_release);
 require(hr==0&&orig,"ResetData hook");
 installed.store(true,std::memory_order_release);status("ready","Quest card preview ready");
}
}  // namespace

void pgs_quest_card_tick(uint64_t tid, const void *metadata){
 if(busy||!tid||tid!=uint64_t(gettid())||(owner&&owner!=tid))return;
 struct Guard{Guard(){busy=true;}~Guard(){busy=false;}}guard;owner=tid;md=static_cast<const PgsSharedMetadataOutput*>(metadata);
 const bool on=configured();
 enabled.store(on,std::memory_order_release);
 if(faulted.load(std::memory_order_acquire))return;
 if(!installed.load(std::memory_order_acquire)){
  try{
   if(!ready){auto api=static_cast<const PgsBootApi*>(pgs_runtime_bootstrap_api(1));boot.version=1;boot.size=sizeof(boot);require(api&&api->snapshot(&boot)==0,"Runtime unavailable");ready=true;}
   install();
  }catch(const Failure &f){faulted.store(true,std::memory_order_release);status("error",std::string("Quest card preview unavailable: ")+f.where);return;}
  catch(...){faulted.store(true,std::memory_order_release);status("error","Quest card preview unavailable: native failure");return;}
 }
 if(!installed.load(std::memory_order_acquire))return;
 // A setting change reaches cards that are still on screen, and off restores the stock card.
 for(auto it=cards.begin();it!=cards.end();){
  void *view=target(it->view);
  if(!view){free_handle(it->art);free_handle(it->icon);free_handle(it->view);it=cards.erase(it);continue;}
  try{render(view,&*it);}catch(...){}
  ++it;}
}

void pgs_quest_card_stop(uint64_t tid){
 if(owner&&owner!=tid)return;
 for(Card &c:cards){free_handle(c.art);free_handle(c.icon);free_handle(c.view);}
 cards.clear();
}
