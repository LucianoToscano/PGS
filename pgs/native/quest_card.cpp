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
// Every reward item the game is currently filling, keyed by its own Data object. The card's render()
// walks its own reward list and asks this table, so nothing is matched by quest identity.
struct Species {uintptr_t data=0;int species=0;};
std::deque<Species> species_by_data;
constexpr size_t kSpecies=128;
int species_of_data(void *data);

// Reads the species out of the reward's own Data, the same recipe research.cpp uses:
// Data -> get_PokemonEncounter -> get_PokemonId. 0 when the game did not give one (distribution rewards).
int species_of_reward_data(void *data){
 if(!data)return 0;
 void *encounter=try_call(data,"get_PokemonEncounter");
 if(!encounter)return 0;
 void *id=try_call(encounter,"get_PokemonId");
 if(!id)return 0;
 try{const int s=unbox<int>(id);return s>=1&&s<=1025?s:0;}catch(const Failure&){return 0;}}

// DoUpdate(Data) and ResetData(Object) both take the receiver in register 0 and one by-value argument.
using ResetData=void(*)(void*,void*);
using DoUpdate=void(*)(void*,void*);
std::atomic<ResetData> original{nullptr};
std::atomic<DoUpdate> original_update{nullptr};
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

// QuestRewardItem lives in the same assembly as the card view; the same hint-and-verify approach is used
// so a wrong hint fails to find the type instead of selecting another one.
void *reward_class(){
 const auto *api=static_cast<const PGS_MetaApi*>(pgs_runtime_metadata_api(1));require(api,"metadata API");
 static const char *const hints[]={"Niantic.Holoholo.Quests","Niantic.Holoholo","Niantic",""};
 for(const char *hint:hints){
  PGS_MetaClassQuery q{};q.version=1;q.size=sizeof(q);q.name_space=hint;q.name="QuestRewardItem";
  q.canonical=".QuestRewardItem";q.canonical_match=PGS_MD_MATCH_SUFFIX;
  PGS_MetaClassResult out{};
  if(api->resolve_class(&q,&out)==0&&out.klass)return const_cast<void*>(out.klass);
 }
 require(false,"QuestRewardItem");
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
 uintptr_t label=0;  // the Text under the sprite (name, gender, IVs)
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

// Unity lookups, resolved once with their exact parameter types (as egg_preview.cpp does).
void *new_game_object=nullptr,*set_parent=nullptr,*get_component=nullptr,*find_child=nullptr;
void *overload_n(const char *ns,const char *owner,const char *name,std::initializer_list<const char*> params){
 void *k=class_of(ns,owner);void *iter=nullptr;
 while(void *m=fn<void*(*)(const void*,void**)>(exp("class_get_methods"))(k,&iter)){
  if(std::strcmp(fn<const char*(*)(void*)>(exp("method_get_name"))(m),name)!=0)continue;
  if(fn<bool(*)(void*)>(boot.meta.method_is_generic)(m)||fn<unsigned(*)(void*)>(boot.meta.method_get_param_count)(m)!=params.size())continue;
  unsigned i=0;bool same=true;
  for(const char *want:params){if(typename_of(fn<const void*(*)(void*,unsigned)>(exp("method_get_param"))(m,i++))!=want){same=false;break;}}
  if(same)return m;
 }
 require(false,name);return nullptr;}
// A new UI object under `parent`, with `name` and the given components (RectTransform first).
void *new_object(const char *name,void *parent,std::initializer_list<const char*> components){
 void *types=fn<void*(*)(void*,uintptr_t)>(boot.runtime.array_new)(class_of("System","Type"),components.size());require(types,"art types");
 int i=0;
 for(const char *c:components){
  const char *dot=std::strrchr(c,'.');std::string ns(c,size_t(dot-c));
  void **slot=reinterpret_cast<void**>(static_cast<char*>(types)+32+i++*8);
  fn<void(*)(void*,void**,void*)>(exp("gc_wbarrier_set_field"))(types,slot,class_type_object(class_of(ns.c_str(),dot+1)));
 }
 void *go=fn<void*(*)(void*)>(boot.runtime.object_new)(class_of("UnityEngine","GameObject"));require(go,"art object");
 void *ctor_args[]={managed_string(name),types};invoke(new_game_object,go,ctor_args);
 // SetParent(childTransform, parent) -- the receiver is the child, exactly as egg_preview.cpp does.
 bool keep_world=false;void *parent_args[]={parent,&keep_world};
 invoke(set_parent,call(go,"get_transform"),parent_args);
 return go;}
void *component(void *go,const char *ns,const char *name){
 void *args[]={class_type_object(class_of(ns,name))};
 void *c=invoke(get_component,call(go,"get_transform"),args);require(c,name);return c;}
void set_vector(void *t,const char *setter,float x,float y){float v[2]={x,y};void *a[]={v};call(t,setter,1,a);}
// The panel stretches over the reward image so its layout is the card's own.
void stretch(void *t){
 set_vector(t,"set_anchorMin",0,0);set_vector(t,"set_anchorMax",1,1);set_vector(t,"set_pivot",0.5f,0.5f);
 set_vector(t,"set_sizeDelta",0,0);set_vector(t,"set_anchoredPosition",0,0);}
struct Rect2{float x,y,w,h;};

// Where the game hides the Pokemon on a field-research card: hiddenPokemonRoot. The survey listed that
// member without a type, so it is accepted only when it really is a Transform; otherwise the art is
// parented to the reward image, which is always a Graphic on the card.
void *art_parent(void *view,void *anchor){
 void *root=optional_reference_field(view,"hiddenPokemonRoot");
 if(root&&class_name(root)=="Transform"){
  // Everything the game may have placed inside the root is hidden, so only our art is visible.
  try{
   int n=unbox<int>(call(root,"get_childCount"));
   if(n>0&&n<=16){bool off=false;void *args[]={&off};
    for(int i=0;i<n;i++){int index=i;void *iargs[]={&index};
     if(void *child=try_call(root,"GetChild",1,iargs))try_call(call(child,"get_gameObject"),"SetActive",1,args);}}
  }catch(const Failure&){}
  return root;}
 return call(anchor,"get_transform");}

// ---- the card label: name, gender, IVs, as the egg rows and the research dialog already print them ---
// Built the way Egg Preview builds its label (a stretched panel with a copied Text under the cell), but
// the text comes from the reader's reveal, so nothing here invents a value.
void *find_in(void *transform,const char *name){
 void *args[]={managed_string(name)};return invoke(find_child,transform,args);}
void use_label_style(void *text){
 if(void *m=optional_method(text,"set_supportRichText",1)){bool rich=true;void *a[]={&rich};invoke(m,text,a);}
 if(void *m=optional_method(text,"set_horizontalOverflow",1)){int overflow=1;void *a[]={&overflow};invoke(m,text,a);}
 if(void *m=optional_method(text,"set_verticalOverflow",1)){int overflow=1;void *a[]={&overflow};invoke(m,text,a);if(class_name(text)=="Text"){int middle=4;void *b[]={&middle};call(text,"set_alignment",1,b);}}
 float dark[4]={0.20f,0.24f,0.26f,1};void *c[]={dark};try_call(text,"set_color",1,c);}
// "<name> <gender>" on the first line, the same tier colour the storage list uses on the second.
std::string card_text(const PgsQuestCardReveal &r){
 std::string s=r.name[0]?std::string(r.name):("#"+std::to_string(r.species));
 if(r.gender==1)s+=" \u2642";else if(r.gender==2)s+=" \u2640";else if(r.gender==3)s+=" \u26b2";
 if(r.attack>0&&r.defense>0&&r.stamina>0){
  const std::string pct=std::to_string(((r.attack+r.defense+r.stamina)*200+45)/90)+"%";
  const char *color=r.tier>=100?"#e53935":r.tier>=90?"#7d46d7":r.tier>=80?"#238c4b":"";
  s+="\n"+(color[0]?std::string("<color=")+color+">"+pct+"</color>":pct);
  s+=" "+std::to_string(r.attack)+"/"+std::to_string(r.defense)+"/"+std::to_string(r.stamina);}
 return s;}

void draw(void *view,Card &c,int species,const PgsQuestCardReveal &reveal){
 void *anchor=reward_image(view);require(anchor,"reward image");
 if(!c.art){
  void *parent=art_parent(view,anchor);
  // A stretched container plus one Image: the panel is exactly the bush's area, and the sprite is
  // placed inside it by size ratios, never by copying a node whose own sprite is the question mark.
  void *go=new_object("PGSPreviewReward",parent,{"UnityEngine.RectTransform","UnityEngine.UI.Image"});
  void *image=component(go,"UnityEngine.UI","Image");
  void *t=call(go,"get_transform");stretch(t);
  bool preserve=true,no_taps=false;void *a[]={&preserve};call(image,"set_preserveAspect",1,a);
  void *b[]={&no_taps};call(image,"set_raycastTarget",1,b);
  c.art=weak(go);
  // The label sits under the sprite, on the card itself, exactly where the reference card puts it.
  void *label=new_object("PGSPreviewRewardLabel",parent,{"UnityEngine.RectTransform","UnityEngine.UI.Text"});
  void *text=component(label,"UnityEngine.UI","Text");
  use_label_style(text);
  c.label=weak(label);}
 void *art=target(c.art);require(art,"reward art");
 bool on=true;void *on_args[]={&on};try_call(art,"SetActive",1,on_args);
 if(!c.icon||c.species!=species){free_handle(c.icon);c.icon=weak(request_icon(species));c.species=species;require(c.icon,"icon request");}
 void *sprite=loaded_icon(target(c.icon));
 if(!sprite)return;   // still loading: the game's own card stays exactly as it was
 void *image=component(art,"UnityEngine.UI","Image");
 void *args[]={sprite};call(image,"set_sprite",1,args);
 const Rect2 card_rect=unbox<Rect2>(call(call(anchor,"get_transform"),"get_rect"));
 const float side=card_rect.w>1?card_rect.w:100.f;
 if(void *label=target(c.label)){
  void *targs[]={managed_string(card_text(reveal))};
  try_call(component(label,"UnityEngine.UI","Text"),"set_text",1,targs);
  // Same placement rule as the egg label: sized to the text, shrunk to the card's width, under the art.
  void *lt=call(label,"get_transform");
  set_vector(lt,"set_anchorMin",0.5f,0);set_vector(lt,"set_anchorMax",0.5f,0);set_vector(lt,"set_pivot",0.5f,0);
  set_vector(lt,"set_sizeDelta",side,side*0.34f);
  set_vector(lt,"set_anchoredPosition",0,-side*0.62f);
  bool on_label=true;void *la[]={&on_label};try_call(label,"SetActive",1,la);}
 // Overlay only: the sprite takes the bush's own square and sits where the "?" was. No card, cell or
 // layout element is resized -- the card must not grow, only show.
 void *t=call(art,"get_transform");
 set_vector(t,"set_sizeDelta",side,side);
 set_vector(t,"set_anchoredPosition",0,0);
 c.shown=true;
 set_question_mark(view,true);}

// The card asks its own reward list which species DoUpdate recorded for that item. Nothing is matched
// by quest identity: the reward the game itself filled carries the species.
void render(void *view,Card *c){
 if(!enabled.load(std::memory_order_acquire)){if(c)hide_art(*c);set_question_mark(view,false);return;}
 int species=0;
 try{
  void *items=optional_reference_field(view,"rewardItems");
  if(items){
   const int n=unbox<int>(call(items,"get_Count"));
   for(int i=0;i<n&&i<4;i++){int index=i;void *args[]={&index};
    void *item=try_call(items,"get_Item",1,args);
    const int s=species_of_data(optional_reference_field(item,"data"));
    if(s>0){species=s;break;}}
  }
 }catch(const Failure&){species=0;}
 if(species<1){if(c)hide_art(*c);set_question_mark(view,false);return;}
 if(!c)return;
 PgsQuestCardReveal reveal{};
 if(!pgs_quest_preview_reveal_by_species(species,&reveal)){
  // The reader did not publish a name/IV for this species: print the sprite alone rather than a guess.
  reveal.species=species;
 }
 try{draw(view,*c,species,reveal);}
 catch(const Failure &f){
  hide_art(*c);set_question_mark(view,false);
  static std::string note;if(note!=f.where){note=f.where;status("warning",std::string("Reward sprite not drawn: ")+f.where);}
  throw;}}

void note_species(void *data,int species){
 if(!data)return;
 for(Species &s:species_by_data)if(target(s.data)==data){s.species=species;return;}
 if(species_by_data.size()>=kSpecies){free_handle(species_by_data.front().data);species_by_data.pop_front();}
 Species s{};s.data=weak(data);s.species=species;species_by_data.push_back(s);}
int species_of_data(void *data){
 if(!data)return 0;
 for(const Species &s:species_by_data)if(target(s.data)==data)return s.species;
 return 0;}

void hook_reset_data(void *self,void *data){
 original.load(std::memory_order_acquire)(self,data);
 if(!self||faulted.load(std::memory_order_acquire))return;
 try{render(self,track_card(self));}
 catch(const Failure &f){
  ++install_failures;
  if(install_failures>=3){faulted.store(true,std::memory_order_release);status("error",std::string("Quest Preview stopped: ")+f.where);}
 }catch(...){++install_failures;}
}

void hook_do_update(void *self,void *data){
 // ABI: `this` in register 0, the declared by-value Data at +8. Both pass through untouched.
 original_update.load(std::memory_order_acquire)(self,data);
 if(faulted.load(std::memory_order_acquire))return;
 try{note_species(data,species_of_reward_data(data));}
 catch(const Failure &f){
  ++install_failures;
  if(install_failures>=3){faulted.store(true,std::memory_order_release);status("error",std::string("Quest Preview stopped: ")+f.where);}
 }catch(...){++install_failures;}
}

// One instance method, validated against the generated RVA and its 24-byte prologue, and refused unless
// the metadata says the receiver really is register 0.
void *hook_instance(void *owner,const char *name,const uint8_t *prologue,size_t prologue_len,
                    uint64_t rva,void *replacement,void **original){
 const auto *api=static_cast<const PGS_MetaApi*>(pgs_runtime_metadata_api(1));
 require(api&&api->validate_method,"metadata API");
 void *info=fn<void*(*)(void*,const char*,int)>(boot.meta.class_get_method_from_name)(owner,name,1);
 require(info,name);
 uint32_t iflags=0;const uint32_t mflags=fn<uint32_t(*)(void*,uint32_t*)>(boot.meta.method_get_flags)(info,&iflags);
 require(!(mflags&0x10),name);
 PGS_MetaMethodQuery q{};q.version=1;q.size=sizeof(q);q.owner=owner;q.name=name;
 q.return_type="System.Void";q.return_match=PGS_MD_MATCH_EXACT;q.param_count=1;q.is_static=0;
 q.expected_code=static_cast<const char*>(boot.module_base)+rva;
 q.prologue=prologue;q.prologue_len=prologue_len;
 PGS_MetaMethodResult r{};const int rc=api->validate_method(&q,&r);
 static std::string why;why=std::string(name)+" signature (code "+std::to_string(rc)+")";
 require(rc==0&&r.code,why.c_str());
 require(r.param_count==1,name);
 require(!(r.flags&0x10),name);
 const int hr=pgs_hook(const_cast<void*>(r.code),replacement,original);
 static std::string hook_why;hook_why=std::string(name)+" hook";
 require(hr==0&&*original,hook_why.c_str());
 return const_cast<void*>(r.code);}

void install(){
 const auto *api=static_cast<const PGS_MetaApi*>(pgs_runtime_metadata_api(1));
 require(api&&api->validate_method,"metadata API");
 require(boot.module_base,"il2cpp module");
 require(boot.runtime.gchandle_new_weakref&&boot.runtime.gchandle_get_target&&boot.runtime.gchandle_free,"weak handles");
 // The same Unity entry points Egg Preview resolves, by exact parameter types.
 new_game_object=overload_n("UnityEngine","GameObject",".ctor",{"System.String","System.Type[]"});
 set_parent=overload_n("UnityEngine","Transform","SetParent",{"UnityEngine.Transform","System.Boolean"});
 get_component=overload_n("UnityEngine","Component","GetComponent",{"System.Type"});
 find_child=overload_n("UnityEngine","Transform","Find",{"System.String"});
 static const uint8_t update[]=PGS_GAME_QUEST_CARD_CPP_REWARD_DO_UPDATE_FINGERPRINT;
 static const uint8_t reset[]=PGS_GAME_QUEST_CARD_CPP_RESET_DATA_FINGERPRINT;
 static_assert(sizeof(update)==24,"24-byte prologue");
 static_assert(sizeof(reset)==24,"24-byte prologue");
 void *update_orig=nullptr,*reset_orig=nullptr;
 hook_instance(reward_class(),"DoUpdate",update,sizeof(update),PGS_GAME_QUEST_CARD_CPP_REWARD_DO_UPDATE_RVA,
               reinterpret_cast<void*>(hook_do_update),&update_orig);
 hook_instance(view_class(),"ResetData",reset,sizeof(reset),PGS_GAME_QUEST_CARD_CPP_RESET_DATA_RVA,
               reinterpret_cast<void*>(hook_reset_data),&reset_orig);
 original_update.store(reinterpret_cast<DoUpdate>(update_orig),std::memory_order_release);
 original.store(reinterpret_cast<ResetData>(reset_orig),std::memory_order_release);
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
