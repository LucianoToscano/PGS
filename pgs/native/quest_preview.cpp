#include "quest_preview.h"
#include "game_bindings.h"
#include "quest_preview_policy.h"
#include "research_policy.h"
#include "runtime_bootstrap.h"
#include "runtime_metadata.h"
#include "runtime_transport.h"
#include "shared_metadata.h"
#include <cstring>
#include <mutex>
#include <dlfcn.h>
#include <map>
#include <string>
#include <time.h>
#include <unistd.h>
#include <vector>
// Quest Preview (PGS #525 / issue #124): what the current field-research cards hand out, read from the
// quest instances the game is already holding, and the accumulated encounters the game is already
// listing.
//
// READ-ONLY BY CONSTRUCTION. This file issues no request of any kind: no claim, no removal, no
// encounter, no catch, no teleport and no network call. It walks the quest list the research
// coordinator already reads, copies the values into bounded rows (quest_preview_policy.h) and publishes
// one frame through the existing event transport as "quest-preview". Control keeps that event out of
// the log and out of LiveShare; ResearchSettings drops it when the feature is off, when the overlays
// are hidden, or when the host is not allowed.
//
// WHAT IS NOT CLAIMED, because it was not verified on an authorized device:
//   * no hook on the game's own research card is installed. The sprite and name are shown on the PGS
//     side from this frame (QuestPreviewData + the Research dialog). The game's card, its orange button
//     and the claim flow are untouched.
//   * form, gender, shiny, IVs and CP are copied only when the encounter object carries them, with the
//     field's exact managed type checked first. A quest reward usually carries the species (and its
//     display) only, so those stay absent rather than being filled in from the task template.
//   * the accumulated ("limbo") selection is a manual tick keyed on the quest id; nothing here starts,
//     claims or discards an encounter.
// ---- what the card hook may draw ---------------------------------------------------------------
// One row per quest instance whose encounter reward is exactly one readable species: the only case the
// reader can prove. A quest with an unknown, absent or ambiguous encounter is absent here, so the card
// hook has nothing to draw and the game's own question mark stays. Replaced wholesale on each scan: a
// scan that is disabled or fails publishes nothing, so a stale species never outlives the setting.
namespace published {
struct Row { std::string id; PgsQuestCardReveal reveal; };
struct Table {
  std::mutex lock;
  std::vector<Row> rows;
};
Table &table() { static Table t; return t; }
}  // namespace published

static const PgsQuestCardReveal *find_reveal(const char *quest_id) {
  if (!quest_id) return nullptr;
  const std::string id = std::string("q:") + quest_id;
  for (const auto &r : published::table().rows)
    if (r.id == id && r.reveal.species > 0) return &r.reveal;
  return nullptr;
}

int pgs_quest_preview_species(const char *quest_id, int *species) {
  if (!species) return 0;
  std::lock_guard<std::mutex> guard(published::table().lock);
  const PgsQuestCardReveal *r = find_reveal(quest_id);
  if (!r) return 0;
  *species = r->species;
  return 1;
}

int pgs_quest_preview_reveal_by_species(int species, PgsQuestCardReveal *out) {
  if (!out || species < 1) return 0;
  std::lock_guard<std::mutex> guard(published::table().lock);
  for (const auto &r : published::table().rows)
    if (r.reveal.species == species) { *out = r.reveal; return 1; }
  return 0;
}

int pgs_quest_preview_reveal(const char *quest_id, PgsQuestCardReveal *out) {
  if (!out) return 0;
  std::lock_guard<std::mutex> guard(published::table().lock);
  const PgsQuestCardReveal *r = find_reveal(quest_id);
  if (!r) return 0;
  *out = *r;
  return 1;
}

namespace {
using namespace pgs_shared_meta;
using namespace pgs_quest_preview;
struct Failure {const char *where;};
void require(bool ok,const char *where){if(!ok)throw Failure{where};}
template<class F>F fn(void *p){require(p,"missing runtime export");return reinterpret_cast<F>(p);}
PgsBootBinding boot{};const PgsSharedMetadataOutput *md=nullptr;
bool ready=false,busy=false;uint64_t owner=0,next_scan=0;
constexpr uint64_t kScanMs=3000;  // display only, and a little slower than the research scan
constexpr uint64_t kRetryMs=15000;
uint64_t clock_ms(){timespec t{};clock_gettime(CLOCK_BOOTTIME,&t);return uint64_t(t.tv_sec)*1000+t.tv_nsec/1000000;}
void *exp(const char *name){std::string n="il2cpp_";n+=name;void *p=dlsym(boot.handle,n.c_str());require(p,name);return p;}
struct Root {
 uintptr_t h=0;
 Root()=default;explicit Root(void *v){if(v){h=fn<uintptr_t(*)(void*,int)>(boot.runtime.gchandle_new)(v,0);require(h,"GC root");}}
 Root(const Root&)=delete;Root& operator=(const Root&)=delete;
 Root(Root &&r) noexcept:h(r.h){r.h=0;}
 Root& operator=(Root &&r) noexcept {if(this!=&r){reset();h=r.h;r.h=0;}return *this;}
 ~Root(){reset();}void reset(){if(h){fn<void(*)(uintptr_t)>(boot.runtime.gchandle_free)(h);h=0;}}
 void *get()const{return h?fn<void*(*)(uintptr_t)>(boot.runtime.gchandle_get_target)(h):nullptr;}
 explicit operator bool()const{return get()!=nullptr;}
};
void *klass(void *o){require(o,"null object");return fn<void*(*)(void*)>(boot.runtime.object_get_class)(o);}
std::string class_name(void *o){return fn<const char*(*)(void*)>(exp("class_get_name"))(klass(o));}
void *cls(const char *ns,const char *name){
 static std::vector<std::pair<std::string,void*>> cache;
 const std::string key=std::string(ns)+"."+name;
 for(const auto &e:cache)if(e.first==key)return e.second;
 const auto *api=static_cast<const PGS_MetaApi*>(pgs_runtime_metadata_api(1));require(api,"metadata API");
 PGS_MetaClassQuery q{};q.version=1;q.size=sizeof(q);q.name_space=ns;q.name=name;q.canonical_match=PGS_MD_MATCH_EXACT;
 PGS_MetaClassResult out{};require(api->resolve_class(&q,&out)==0,name);
 cache.push_back({key,const_cast<void*>(out.klass)});return cache.back().second;
}
std::string typename_of(void *type){char *p=fn<char*(*)(void*)>(boot.meta.type_get_name)(type);require(p,"type name");std::string s=p;fn<void(*)(void*)>(boot.meta.mem_free)(p);return s;}
void *field_info(void *o,const char *name){void *f=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(klass(o),name);require(f,name);require(!(fn<int(*)(void*)>(boot.meta.field_get_flags)(f)&0x10),name);return f;}
std::string field_type(void *o,const char *name){return typename_of(fn<void*(*)(void*)>(boot.meta.field_get_type)(field_info(o,name)));}
template<class T>T field(void *o,const char *name,const char *type){require(field_type(o,name)==type,name);T v{};fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(o,field_info(o,name),&v);return v;}
void *object_field(void *o,const char *name,const char *type){return field<void*>(o,name,type);}
int enum_field(void *o,const char *name,const char *type,void **enum_class){
 void *f=field_info(o,name);void *t=fn<void*(*)(void*)>(boot.meta.field_get_type)(f);require(typename_of(t)==type,name);
 void *k=fn<void*(*)(void*)>(boot.meta.class_from_type)(t);require(k&&fn<bool(*)(void*)>(exp("class_is_enum"))(k),name);
 if(enum_class){*enum_class=k;}
 int v=0;fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(o,f,&v);return v;
}
int literal(void *k,const char *name){void *f=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(k,name);require(f,name);require((fn<int(*)(void*)>(boot.meta.field_get_flags)(f)&0x8050)==0x8050,name);int n=0;fn<void(*)(void*,void*)>(boot.runtime.field_static_get_value)(f,&n);return n;}
// The enum constant's own name; empty when the value matches no constant (never a guess).
std::string literal_name(void *k,int value){
 void *iter=nullptr;
 while(void *f=fn<void*(*)(void*,void**)>(exp("class_get_fields"))(k,&iter)){
  if((fn<int(*)(void*)>(boot.meta.field_get_flags)(f)&0x8050)!=0x8050)continue;
  int n=0;fn<void(*)(void*,void*)>(boot.runtime.field_static_get_value)(f,&n);
  if(n==value)return fn<const char*(*)(void*)>(exp("field_get_name"))(f);}
 return {};}
void *method(void *o,const char *name,int count){void *m=fn<void*(*)(void*,const char*,int)>(boot.meta.class_get_method_from_name)(klass(o),name,count);require(m,name);require(fn<unsigned(*)(void*)>(boot.meta.method_get_param_count)(m)==unsigned(count),name);return m;}
void *invoke(void *m,void *o,void **args=nullptr){void *ex=nullptr;void *v=fn<void*(*)(void*,void*,void**,void**)>(boot.runtime.runtime_invoke)(m,o,args,&ex);require(!ex,"managed call failed");return v;}
void *call(void *o,const char *name,int n=0,void **args=nullptr){return invoke(method(o,name,n),o,args);}
// A call that may legitimately be absent: null instead of an exception. Only for optional extras
// (the localized name and the display), never for the species identity itself.
void *try_call(void *o,const char *name,int n=0,void **args=nullptr){
 if(!o)return nullptr;
 void *m=fn<void*(*)(void*,const char*,int)>(boot.meta.class_get_method_from_name)(klass(o),name,n);if(!m)return nullptr;
 if(fn<unsigned(*)(void*)>(boot.meta.method_get_param_count)(m)!=unsigned(n))return nullptr;
 void *ex=nullptr;void *v=fn<void*(*)(void*,void*,void**,void**)>(boot.runtime.runtime_invoke)(m,o,args,&ex);return ex?nullptr:v;
}
// A field whose presence and exact managed type are checked first, so a build that renamed it yields
// "unknown" instead of a wrong number.
bool field_int(void *o,const char *name,int &out){
 if(!o)return false;
 void *f=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(klass(o),name);if(!f)return false;
 if(fn<int(*)(void*)>(boot.meta.field_get_flags)(f)&0x10)return false;
 if(typename_of(fn<void*(*)(void*)>(boot.meta.field_get_type)(f))!="System.Int32")return false;
 int v=0;fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(o,f,&v);out=v;return true;}
bool field_bool(void *o,const char *name,bool &out){
 if(!o)return false;
 void *f=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(klass(o),name);if(!f)return false;
 if(fn<int(*)(void*)>(boot.meta.field_get_flags)(f)&0x10)return false;
 if(typename_of(fn<void*(*)(void*)>(boot.meta.field_get_type)(f))!="System.Boolean")return false;
 uint8_t v=0;fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(o,f,&v);out=v!=0;return true;}
template<class T>T unbox(void *o){require(o,"boxed value");T v{};auto p=fn<void*(*)(void*)>(boot.runtime.object_unbox)(o);require(p,"boxed value");std::memcpy(&v,p,sizeof(v));return v;}
std::string text(void *o){
 if(!o)return {};
 require(klass(o)==cls("System","String"),"string identity");
 int n=fn<int(*)(void*)>(exp("string_length"))(o);require(n>=0&&n<=512,"string bound");auto *p=fn<const uint16_t*(*)(void*)>(boot.runtime.string_chars)(o);
 std::string s;for(int i=0;i<n;i++){uint32_t c=p[i];
  if(c>=0xd800&&c<0xdc00&&i+1<n&&p[i+1]>=0xdc00&&p[i+1]<0xe000){c=0x10000+((c-0xd800)<<10)+(p[i+1]-0xdc00);++i;}
  else if(c>=0xd800&&c<0xe000)c=0xfffd;
  if(c<0x80)s+=char(c);else if(c<0x800){s+=char(0xc0|c>>6);s+=char(0x80|(c&63));}
  else if(c<0x10000){s+=char(0xe0|c>>12);s+=char(0x80|(c>>6&63));s+=char(0x80|(c&63));}
  else{s+=char(0xf0|c>>18);s+=char(0x80|(c>>12&63));s+=char(0x80|(c>>6&63));s+=char(0x80|(c&63));}}
 return s;}
int count(void *list,unsigned cap){const int n=unbox<int>(call(list,"get_Count"));require(n>=0&&unsigned(n)<=cap,"collection bound");return n;}
Root item(void *list,int index){void *args[]={&index};return Root(call(list,"get_Item",1,args));}
const PgsRuntimeTransportApi *transport(){return static_cast<const PgsRuntimeTransportApi*>(pgs_runtime_transport_api(1));}
void event(const std::string &json){auto tr=transport();if(!tr)return;PgsRuntimeTransportString strings[]={{"quest-preview",13},{json.c_str(),uint32_t(json.size())}};tr->emit(19,nullptr,0,strings,2);}

// The same read-only gate the research coordinator uses: a fresh, unfaulted snapshot whose config
// carries the preview flag. A stale snapshot is "do not publish", never "publish nothing".
std::string enabled(){
 auto tr=transport();if(!tr)return {};
 PGSRuntimeTransportSample a{},z{};
 if(tr->sample(&a)||!a.snapshot_fresh||a.fault)return {};
 char s[pgs_research::kMaxTemplates*(pgs_research::kMaxTemplateBytes+1)+32];uint32_t n=0;
 if(tr->get_string(13,s,sizeof(s),&n)||n>=sizeof(s))return {};
 if(tr->sample(&z)||!z.snapshot_fresh||z.fault||a.snapshot_seq!=z.snapshot_seq)return {};
 pgs_research::Config c;return n!=0&&pgs_research::parse(s,n,c)&&c.valid&&c.preview?c.preview_session:std::string();
}

// ---- the game's services ---------------------------------------------------------------------
// Resolved from the game's own service container, as the research coordinator does, so a service the
// game rebuilt mid-session is looked up again instead of a stale instance being held.
void *service(const char *ns,const char *name){
 if(!md)return nullptr;
 Root type(fn<void*(*)(void*)>(exp("type_get_object"))(fn<void*(*)(void*)>(boot.meta.class_get_type)(cls("Niantic.Holoholo","MapSceneContext"))));
 void *args[]={type.get()};Root map(invoke(const_cast<void*>(md->opt_handles[H_IL_FIND_M]),nullptr,args));if(!map)return nullptr;
 Root container(invoke(const_cast<void*>(md->opt_handles[H_IL_CONTAINER_M]),map.get()));if(!container)return nullptr;
 Root target(fn<void*(*)(void*)>(exp("type_get_object"))(fn<void*(*)(void*)>(boot.meta.class_get_type)(cls(ns,name))));
 void *resolve_args[]={target.get()};return invoke(const_cast<void*>(md->opt_handles[H_IL_RESOLVE_M]),container.get(),resolve_args);
}
// The game's own display name for a species, cached per process. Empty when the game did not answer:
// the Java side then shows its bundled dex number and no name is invented here.
std::map<int,std::string> names;
std::string name_session;
std::string species_name(void *i18n,int species){
 if(!i18n||species<=0)return {};
 const auto it=names.find(species);if(it!=names.end())return it->second;
 void *args[]={&species};const std::string name=text(try_call(i18n,"PokemonName",1,args));
 if(names.size()>=size_t(kMaxSpecies))names.clear();
 names[species]=name;
 return name;}

// ---- reading the quest list ------------------------------------------------------------------
struct Scratch {
 std::vector<RewardInput> rewards;
 std::string task,id,templ;
 std::vector<std::string> reward_names;
} scratch;

// Reads one reward slot. The species decides whether a card can be revealed; everything else is
// optional and is copied only after its exact managed type was checked.
void read_reward(void *reward,RewardInput &out,void *i18n){
 void *type_class=nullptr;
 const int type=enum_field(reward,"Type","Holoholo.Rpc.QuestRewardProto.Types.Type",&type_class);
 if(literal_name(type_class,type)!="PokemonEncounter")return;
 out.is_encounter=true;
 Root encounter(try_call(reward,"get_PokemonEncounter"));
 int species=0,cp=-1,attack=-1,defense=-1,stamina=-1;
 bool full_pokemon=false;
 if(encounter){
  if(void *id=try_call(encounter.get(),"get_PokemonId")){try{species=unbox<int>(id);}catch(const Failure&){species=0;}}
  // Some rewards carry a whole PokemonProto (weekly/step rewards); read it only if it is one.
  if(void *pokemon=optional_value<Failure>([&]{return object_field(encounter.get(),"Pokemon","Holoholo.Rpc.PokemonProto");})){
   if(klass(pokemon)==cls("Holoholo.Rpc","PokemonProto")){
    full_pokemon=true;
    int value=0;
    if(species<=0&&field_int(pokemon,"pokemonId_",value))species=value;
    if(field_int(pokemon,"cp_",value)&&value>0&&value<=kMaxCp)cp=value;
    int a=0,d=0,s=0;
    if(field_int(pokemon,"individualAttack_",a)&&field_int(pokemon,"individualDefense_",d)&&field_int(pokemon,"individualStamina_",s)&&
       a>=kMinIvs&&a<=kMaxIvs&&d>=kMinIvs&&d<=kMaxIvs&&s>=kMinIvs&&s<=kMaxIvs){attack=a;defense=d;stamina=s;}
    if(void *display=optional_value<Failure>([&]{return object_field(pokemon,"pokemonDisplay_","Holoholo.Rpc.PokemonDisplayProto");})){
     int form=0,gender=0;bool shiny=false;
     if(field_int(display,"Form",form))out.form=form;
     if(field_int(display,"Gender",gender))out.gender=gender;
     if(field_bool(display,"Shiny",shiny))out.shiny=shiny?1:0;
     out.has_display=true;
    }}}
  if(!full_pokemon){
   if(void *display=optional_value<Failure>([&]{return try_call(encounter.get(),"get_PokemonDisplay");})){
    if(class_name(display)=="PokemonDisplayProto"){
     int form=0,gender=0;bool shiny=false;
     if(field_int(display,"Form",form))out.form=form;
     if(field_int(display,"Gender",gender))out.gender=gender;
     if(field_bool(display,"Shiny",shiny))out.shiny=shiny?1:0;
     out.has_display=true;
    }}}
  out.encounter=READ;
  if(species<1||species>kMaxSpecies){out.species=0;return;}   // unknown stays unknown
  out.species=species;
  scratch.reward_names.push_back(optional_value<Failure>([&]{return species_name(i18n,species);}));
  const std::string &name=scratch.reward_names.back();
  out.name=name.empty()?nullptr:name.c_str();
  out.cp=cp;out.attack=attack;out.defense=defense;out.stamina=stamina;
  return;
 }
 // The encounter sub-message itself could not be read: unknown, not "no reward".
 out.encounter=encounter?READ:FAILED;
}


// ---- what the card hook may draw ---------------------------------------------------------------
// One row per quest instance whose encounter reward is exactly one readable species: the only case the
// reader can prove. A quest with an unknown, absent or ambiguous encounter is absent here, so the card
// hook has nothing to draw and the game's own question mark stays. Replaced wholesale on each scan; a
// scan that fails or is disabled clears it, so a stale species can never outlive the setting.
void scan(uint64_t tid) {
 (void)tid;
 if(!ready){auto api=static_cast<const PgsBootApi*>(pgs_runtime_bootstrap_api(1));boot.version=1;boot.size=sizeof(boot);
  require(md&&api&&api->snapshot(&boot)==0,"Runtime unavailable");ready=true;}
 const uint64_t now=clock_ms();if(now<next_scan)return;next_scan=now+kScanMs;
 const std::string session=enabled();if(session!=name_session){names.clear();name_session=session;}
 // A failed scan publishes nothing below; the card hook keeps the previous rows in that case.
 std::vector<published::Row> scanned;
 if(session.empty()){std::lock_guard<std::mutex> guard(published::table().lock);published::table().rows.clear();return;}
 Root quests(service("Niantic.Holoholo.Quests","IQuestService"));require(bool(quests),"Quest service unavailable");
 require(class_name(quests.get())=="QuestService","Quest service identity");
 Root i18n(service("Niantic.Holoholo.Internationalization","II18n"));
 Root qp(call(quests.get(),"get_QuestsProto"));require(bool(qp)&&class_name(qp.get())=="QuestsProto","Quest list identity");
 Root list(object_field(qp.get(),"Quest","Niantic.Protobuf.Collections.RepeatedField<Holoholo.Rpc.QuestProto>"));
 require(bool(list),"Quest list");
 void *context_class=nullptr;
 const int n=count(list.get(),kMaxQuests);
 char quest_bytes[kMaxQuestBytes];Batch quest_rows(quest_bytes,sizeof(quest_bytes),kMaxRows);
 scratch.rewards.reserve(kMaxRewardsPerQuest);
 scratch.reward_names.reserve(kMaxRewardsPerQuest);
 for(int i=0;i<n;i++){
  Root q=item(list.get(),i);require(q&&class_name(q.get())=="QuestProto","Quest identity");
  const int context=enum_field(q.get(),"QuestContext","Holoholo.Rpc.QuestProto.Types.Context",&context_class);
  if(literal_name(context_class,context)!="ChallengeQuest")continue;   // field research only
  pgs_quest_preview::QuestInput in;
  scratch.id=text(object_field(q.get(),"QuestId","System.String"));
  scratch.templ=text(object_field(q.get(),"TemplateId","System.String"));
  in.bonus=field<uint8_t>(q.get(),"IsBonusChallenge","System.Boolean")!=0;
  // Include the bonus quest only as a read-only row from its own reward list.
  in.progress=field<int>(q.get(),"Progress","System.Int32");
  if(void *goal=object_field(q.get(),"Goal","Holoholo.Rpc.QuestGoalProto")){Root g(goal);in.target=field<int>(g.get(),"Target","System.Int32");}
  in.id=scratch.id.c_str();in.templ=scratch.templ.c_str();
  // The card's own task text, localized by the game, with {0} replaced by the goal's target.
  scratch.task.clear();
  if(!scratch.id.empty()){
   try{
    Root qid(fn<void*(*)(const char*)>(boot.runtime.string_new)(scratch.id.c_str()));
    void *args[]={qid.get()};
    Root display(try_call(quests.get(),"GetQuestDisplayProto",1,args));
    if(display){
     const std::string key=text(object_field(display.get(),"Description","System.String"));
     if(!key.empty()){Root boxed(fn<void*(*)(const char*)>(boot.runtime.string_new)(key.c_str()));
      void *targs[]={boxed.get()};scratch.task=text(try_call(i18n.get(),"Text",1,targs));}
     const auto at=scratch.task.find("{0}");
     if(at!=std::string::npos)scratch.task.replace(at,3,std::to_string(in.target));
    }
   }catch(const Failure&){}
  }
  in.task=scratch.task.c_str();
  scratch.rewards.clear();scratch.reward_names.clear();
  Root rewards(object_field(q.get(),"QuestRewards","Niantic.Protobuf.Collections.RepeatedField<Holoholo.Rpc.QuestRewardProto>"));
  if(!rewards){in.rewards=UNREAD;in.list=nullptr;in.count=0;}
  else{
   try{
    const int rn=count(rewards.get(),kMaxRewardsPerQuest);
    in.rewards=READ;in.count=size_t(rn);
    for(int r=0;r<rn;r++){
     Root reward=item(rewards.get(),r);
     if(!reward||class_name(reward.get())!="QuestRewardProto"){in.rewards=FAILED;break;}
     scratch.rewards.push_back(RewardInput{});
     try{read_reward(reward.get(),scratch.rewards.back(),i18n.get());}
     catch(const Failure&){scratch.rewards.back().is_encounter=true;scratch.rewards.back().encounter=FAILED;}
    }
    in.list=scratch.rewards.empty()?nullptr:scratch.rewards.data();
   }catch(const Failure&){in.rewards=FAILED;in.list=nullptr;in.count=0;}
  }
  const pgs_quest_preview::Report report=pgs_quest_preview::analyze(in);
  // Only an unambiguous, actually-read species is remembered for the card hook, together with what the
  // card label may print: the values the reader already read, and nothing else.
  if(report.kind==pgs_quest_preview::K_SPECIES&&report.species_count==1&&report.species[0]>=1){
   published::Row row{};
   row.id=std::string("q:")+scratch.id;row.reveal.species=report.species[0];
   for(size_t k=0;k<in.count;k++){
    const auto &rw=in.list[k];
    if(!rw.is_encounter||rw.encounter!=pgs_quest_preview::ReadState::READ||rw.species!=row.reveal.species)continue;
    row.reveal.gender=rw.gender;
    // IVs are printed only as a complete triple, exactly as the dialog already does.
    if(rw.attack>=pgs_quest_preview::kMinIvs&&rw.attack<=pgs_quest_preview::kMaxIvs&&
       rw.defense>=pgs_quest_preview::kMinIvs&&rw.defense<=pgs_quest_preview::kMaxIvs&&
       rw.stamina>=pgs_quest_preview::kMinIvs&&rw.stamina<=pgs_quest_preview::kMaxIvs){
     row.reveal.attack=rw.attack;row.reveal.defense=rw.defense;row.reveal.stamina=rw.stamina;
     const int total=rw.attack+rw.defense+rw.stamina;const int percent=(total*200+45)/90;
     row.reveal.tier=percent>=100?100:percent>=90?90:percent>=80?80:0;
    }
    if(rw.name){std::snprintf(row.reveal.name,sizeof(row.reveal.name),"%s",rw.name);}
    break;
   }
   scanned.push_back(row);
  }
  append_quest_rows(quest_rows,in,report,i);
 }
 // The waiting quest encounters the game already lists for the research screen.
 char limbo_bytes[kMaxLimboBytes];Batch limbo_rows(limbo_bytes,sizeof(limbo_bytes),kMaxLimboRows);
 Root waiting(object_field(qp.get(),"QuestPokemonEncounter","Niantic.Protobuf.Collections.RepeatedField<Holoholo.Rpc.QuestPokemonEncounterProto>"));
 if(waiting){
  try{
   const int wn=count(waiting.get(),kMaxQuests);
   for(int i=0;i<wn;i++){
    Root entry=item(waiting.get(),i);
    if(!entry||class_name(entry.get())!="QuestPokemonEncounterProto")continue;
    void *type_class=nullptr;
    const int type=enum_field(entry.get(),"EncounterType","Holoholo.Rpc.EncounterType",&type_class);
    const std::string type_name=literal_name(type_class,type);
    const std::string id=text(object_field(entry.get(),"QuestId","System.String"));
    int species=0;bool has_pokemon=false;std::string name;
    if(void *pokemon=object_field(entry.get(),"Pokemon","Holoholo.Rpc.PokemonProto")){
     if(klass(pokemon)==cls("Holoholo.Rpc","PokemonProto")){has_pokemon=true;field_int(pokemon,"pokemonId_",species);}}
    pgs_quest_preview::Limbo l=pgs_quest_preview::limbo_of({id.c_str(),type_name.c_str(),has_pokemon,species});
    if(l.species>0)name=optional_value<Failure>([&]{return species_name(i18n.get(),l.species);});
    l.name=name;
    append_limbo(limbo_rows,l);
   }
  }catch(const Failure&){limbo_rows.truncated=true;}
 }
 const std::string frame=pgs_quest_preview::frame(quest_rows.out,quest_rows.len,limbo_rows.out,limbo_rows.len,
   quest_rows.truncated||limbo_rows.truncated,session,now);
 // A scan crossing a session change must not publish into the new session.
 if(frame.size()>kMaxFrameBytes||enabled()!=session)return;
 {std::lock_guard<std::mutex> guard(published::table().lock);published::table().rows.swap(scanned);}
 event(frame);
}
}  // namespace

void pgs_quest_preview_tick(uint64_t tid,const PgsSharedMetadataOutput *metadata){
 if(busy||!tid||tid!=uint64_t(gettid())||(owner&&owner!=tid))return;
 struct Guard{Guard(){busy=true;}~Guard(){busy=false;}}guard;
 owner=tid;md=metadata;
 try{scan(tid);}
 catch(...){
  // A failed scan publishes nothing: the Java side keeps the last frame until it goes stale, and a
  // broken read never becomes a "no rewards" card.
  next_scan=clock_ms()+kRetryMs;
 }
}
void pgs_quest_preview_stop(uint64_t tid){
 if(owner&&owner!=tid)return;
 names.clear();name_session.clear();
 next_scan=0;
}
