#include "pokemon_dump.h"
#include "runtime_bootstrap.h"
#include "runtime_transport.h"
#include "shared_metadata.h"
#include <cmath>
#include <cstring>
#include <dlfcn.h>
#include <map>
#include <optional>
#include <string>
#include <time.h>
#include <unistd.h>
#include <vector>
#include <type_traits>
#include <limits>
// One-shot export of every owned Pokemon. Java arms a token in transport string slot 29 ("D|<token>");
// the next game tick reads the live bag once and streams bounded "pokemon-dump" chunks. Read-only.
namespace {
using namespace pgs_shared_meta;

struct Failure {const char *where;};
void require(bool ok,const char *where){if(!ok)throw Failure{where};}

constexpr int kSlot=PGS_TRANSPORT_EXPORT_RESERVED_SLOT;
constexpr size_t kChunkBytes=192*1024;  // fits multiple times inside even a 512 KiB queue budget
constexpr uint64_t kChunkGapMs=150;
PgsBootBinding boot{};const PgsSharedMetadataOutput *md=nullptr;
uint64_t last_token=0;
std::vector<float> cpm;  // cpm[i] = CP multiplier at level i+1
std::map<int,std::string> cached_moves;
struct PendingStream {
 std::vector<std::string> chunks;
 size_t index=0;
 uint64_t next_send_ms=0;
 void clear(){chunks.clear();index=0;next_send_ms=0;}
} pending;

uint64_t now_ms(){timespec t{};clock_gettime(CLOCK_MONOTONIC,&t);return uint64_t(t.tv_sec)*1000+uint64_t(t.tv_nsec)/1000000;}

template<class F>F fn(void *p){require(p,"missing runtime export");return reinterpret_cast<F>(p);}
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
void *cls(const char *ns,const char *name){
 static std::map<std::string,void*> cache;std::string key=std::string(ns)+"."+name;auto it=cache.find(key);if(it!=cache.end())return it->second;
 const auto *api=static_cast<const PGS_MetaApi*>(pgs_runtime_metadata_api(1));require(api,"metadata API");
 PGS_MetaClassQuery q{};q.version=1;q.size=sizeof(q);q.name_space=ns;q.name=name;q.canonical_match=PGS_MD_MATCH_EXACT;
 PGS_MetaClassResult out{};require(api->resolve_class(&q,&out)==0,name);return cache[key]=const_cast<void*>(out.klass);
}
void *optional_field(void *k,const char *name,const char *type);
template<class T>T get(void *o,const char *name,const char *ref_type=nullptr){
 const char *type=ref_type;
 if constexpr(std::is_same_v<T,bool>)type="System.Boolean";
 else if constexpr(std::is_same_v<T,float>)type="System.Single";
 else if constexpr(std::is_same_v<T,int>){
  void *f=optional_field(klass(o),name,"System.Int32");
  if(!f)f=optional_field(klass(o),name,nullptr);
  require(f,name);T v{};fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(o,f,&v);return v;
 }
 require(type,name);void *f=optional_field(klass(o),name,type);require(f,name);
 T v{};fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(o,f,&v);return v;
}
template<class T>T at(void *o,size_t offset){T v{};std::memcpy(&v,static_cast<char*>(o)+offset,sizeof(v));return v;}
template<class T>T unbox(void *o){
 const char *name=std::is_same_v<T,bool>?"Boolean":std::is_same_v<T,float>?"Single":"Int32";
 require(o&&klass(o)==cls("System",name),"boxed value type");
 void *p=fn<void*(*)(void*)>(boot.runtime.object_unbox)(o);require(p,"boxed value");
 T v{};std::memcpy(&v,p,sizeof(v));return v;
}
void *method(void *k,const char *name,int count){void *m=fn<void*(*)(void*,const char*,int)>(boot.meta.class_get_method_from_name)(k,name,count);require(m,name);return m;}
void *invoke(void *m,void *o,void **args=nullptr){void *ex=nullptr;void *v=fn<void*(*)(void*,void*,void**,void**)>(boot.runtime.runtime_invoke)(m,o,args,&ex);require(!ex,"managed call failed");return v;}
void *call(void *o,const char *name,int n=0,void **args=nullptr){return invoke(method(klass(o),name,n),o,args);}
void append_utf8(std::string &s,uint32_t c){
 if(c<128)s+=char(c);
 else if(c<2048){s+=char(0xc0|(c>>6));s+=char(0x80|(c&63));}
 else if(c<65536){s+=char(0xe0|(c>>12));s+=char(0x80|((c>>6)&63));s+=char(0x80|(c&63));}
 else{s+=char(0xf0|(c>>18));s+=char(0x80|((c>>12)&63));s+=char(0x80|((c>>6)&63));s+=char(0x80|(c&63));}
}
std::string string(void *o){
 if(!o)return {};require(klass(o)==cls("System","String"),"string identity");
 const int n=fn<int(*)(void*)>(exp("string_length"))(o);require(n>=0&&n<=512,"string bound");
 const uint16_t *p=fn<const uint16_t*(*)(void*)>(boot.runtime.string_chars)(o);std::string s;
 for(int i=0;i<n;i++){
  uint32_t c=p[i];
  if(c>=0xd800&&c<=0xdbff){require(i+1<n&&p[i+1]>=0xdc00&&p[i+1]<=0xdfff,"invalid UTF16");c=0x10000+((c-0xd800)<<10)+(p[++i]-0xdc00);}
  else require(c<0xdc00||c>0xdfff,"invalid UTF16");
  append_utf8(s,c);
 }
 return s;
}
void *h(unsigned id){require(md&&md->opt_handles[id],"storage service metadata");return const_cast<void*>(md->opt_handles[id]);}
Root type_object(void *k){return Root(fn<void*(*)(void*)>(exp("type_get_object"))(fn<void*(*)(void*)>(boot.meta.class_get_type)(k)));}
Root resolve(void *contract){
 Root type=type_object(h(H_IL_MAP));void *args[]={type.get()};Root map(invoke(h(H_IL_FIND_M),nullptr,args));if(!map)return {};
 Root container(invoke(h(H_IL_CONTAINER_M),map.get()));if(!container)return {};
 Root target=type_object(contract);void *resolve_args[]={target.get()};return Root(invoke(h(H_IL_RESOLVE_M),container.get(),resolve_args));
}
Root resolve(const char *ns,const char *name){return resolve(cls(ns,name));}

// The owned Pokemon in the live bag. Eggs are not Pokemon yet and are left out by the caller.
Root owned(int &n){
 Root bag=resolve("Niantic.Holoholo","IPokemonBag");require(bool(bag),"Pokemon storage unavailable");
 Root all(call(bag.get(),"get_AllPokemon"));require(bool(all),"Pokemon storage list unavailable");
 n=unbox<int>(call(all.get(),"get_Count"));require(n>=0&&n<=30000,"Pokemon storage size");
 void *pokemon=cls("Holoholo.Rpc","PokemonProto");
 Root hold(fn<void*(*)(void*,uintptr_t)>(boot.runtime.array_new)(pokemon,uintptr_t(n)));require(bool(hold),"storage copy");
 int zero=0;void *args[]={hold.get(),&zero};call(all.get(),"CopyTo",2,args);
 require(fn<size_t(*)(void*)>(exp("array_length"))(hold.get())==size_t(n),"storage array size");
 return hold;
}

void load_levels(void *gm){
 if(!cpm.empty())return;
 require(unbox<bool>(call(gm,"get_IsReady")),"game master not ready");
 void *at_level=method(cls("Niantic.Holoholo","GameMasterDataExt_PlayerLevelSettings"),"CpMultiplierAtLevel",2);
 std::vector<float> table;
 for(int level=1;level<=100;level++){
  void *args[]={gm,&level};void *ex=nullptr;
  void *boxed=fn<void*(*)(void*,void*,void**,void**)>(boot.runtime.runtime_invoke)(at_level,nullptr,args,&ex);
  if(ex||!boxed)break;  // past the last level
  const float v=unbox<float>(boxed);
  if(!std::isfinite(v)||v<=0||(!table.empty()&&v<=table.back()))break;
  table.push_back(v);
 }
 require(table.size()>=40,"level table");
 cpm.swap(table);
}
// Twice the level, plus one for a half level; -1 when the multiplier matches no table entry.
int level_half(float multiplier){
 if(!std::isfinite(multiplier)||multiplier<=0)return -1;
 const double m=multiplier;
 for(size_t i=0;i<cpm.size();i++){
  if(std::fabs(cpm[i]-m)<0.00002)return int(i+1)*2;
  if(i+1<cpm.size()&&std::fabs(std::sqrt((double(cpm[i])*cpm[i]+double(cpm[i+1])*cpm[i+1])/2.0)-m)<0.00002)return int(i+1)*2+1;
 }
 return -1;
}

void *enum_class_of_field(void *owner_class,const char *field_name){
 if(!owner_class)return nullptr;
 void *f=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(owner_class,field_name);
 void *t=f?fn<void*(*)(void*)>(boot.meta.field_get_type)(f):nullptr;
 void *ek=t?fn<void*(*)(void*)>(boot.meta.class_from_type)(t):nullptr;
 return (ek&&fn<bool(*)(void*)>(boot.meta.class_is_enum)(ek))?ek:nullptr;
}

// Resolves move enum via PokemonProto.move1_ first, then Holoholo.Rpc.HoloPokemonMove / PokemonMove.
void *move_enum_class(){
 try{
  if(void *ek=enum_class_of_field(cls("Holoholo.Rpc","PokemonProto"),"move1_"))return ek;
 }catch(const Failure&){}
 const char *candidates[]={"HoloPokemonMove","PokemonMove"};
 for(const char *name:candidates){
  try{return cls("Holoholo.Rpc",name);}catch(const Failure&){}
 }
 return nullptr;
}

// Every literal of an int32 enum class, as (value, formatted name); a literal formatted to "" is kept as "".
// For aliases (two literals with one value) a non-empty name wins.
std::map<int,std::string> enum_literals(void *k,std::string(*format)(const char*)){
 std::map<int,std::string> out;
 require(k&&fn<bool(*)(void*)>(boot.meta.class_is_enum)(k),"enum class");
 void *underlying=fn<void*(*)(void*)>(boot.meta.class_enum_basetype)(k);
 require(underlying&&fn<void*(*)(void*)>(boot.meta.class_from_type)(underlying)==cls("System","Int32"),"enum size");
 auto next_field=fn<void*(*)(void*,void**)>(exp("class_get_fields"));auto name_of=fn<const char*(*)(void*)>(exp("field_get_name"));
 void *iter=nullptr;
 while(void *f=next_field(k,&iter)){
  if((fn<int(*)(void*)>(boot.meta.field_get_flags)(f)&0x8050)!=0x8050)continue;  // static literal: one enum value
  int value=0;fn<void(*)(void*,void*)>(boot.runtime.field_static_get_value)(f,&value);
  std::string name=format(name_of(f));
  auto [it,added]=out.emplace(value,name);
  if(!added&&it->second.empty())it->second=std::move(name);
 }
 return out;
}

// Move names come from the game's HoloPokemonMove enum ("V0224MovePoisonJabFast" -> "POISON_JAB_FAST").
// Cached per process; returns false when no named literals are found, so the caller writes numeric ids instead.
bool read_move_names(){
 if(!cached_moves.empty())return true;
 void *k=move_enum_class();
 if(!k)return false;
 try{for(auto &[value,name]:enum_literals(k,[](const char *raw){return pgs_format_pokemon_move_name(raw);}))
  if(!name.empty())cached_moves.emplace(value,std::move(name));}catch(const Failure&){return false;}
 return !cached_moves.empty();
}
// The value of one PokemonDisplayProto.Alignment literal; -1 when the build has no such literal.
int alignment_value(void *display_class,const char *literal){
 void *ek=optional_field(display_class,"Alignment",nullptr)?enum_class_of_field(display_class,"Alignment"):nullptr;
 void *lit=ek?fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(ek,literal):nullptr;
 if(lit&&(fn<int(*)(void*)>(boot.meta.field_get_flags)(lit)&0x8050)==0x8050){
  int v=0;fn<void(*)(void*,void*)>(boot.runtime.field_static_get_value)(lit,&v);
  if(v>0)return v;
 }
 return -1;
}
int shadow_alignment_value(void *display_class){
 static int shadow_value=-2;  // -2 unresolved, -1 unavailable
 if(shadow_value==-2)shadow_value=alignment_value(display_class,"Shadow");
 return shadow_value;
}

std::string type_name(void *type){
 char *p=fn<char*(*)(void*)>(boot.meta.type_get_name)(type);if(!p)return {};
 std::string s=p;fn<void(*)(void*)>(boot.meta.mem_free)(p);return s;
}
// An instance field another game build may lack: nullptr when the name is missing, static, or of another
// type. type==nullptr asks for an int32 enum field.
void *optional_field(void *k,const char *name,const char *type){
 void *f=fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(k,name);
 if(!f||(fn<int(*)(void*)>(boot.meta.field_get_flags)(f)&0x10))return nullptr;
 void *t=fn<void*(*)(void*)>(boot.meta.field_get_type)(f);if(!t)return nullptr;
 if(type)return type_name(t)==type?f:nullptr;
 void *ek=enum_class_of_field(k,name);
 void *underlying=ek?fn<void*(*)(void*,const char*)>(boot.meta.class_get_field_from_name)(ek,"value__"):nullptr;
 void *ut=underlying?fn<void*(*)(void*)>(boot.meta.field_get_type)(underlying):nullptr;
 return ut&&type_name(ut)=="System.Int32"?f:nullptr;
}
template<class T>T value_of(void *o,void *f){T v{};fn<void(*)(void*,void*,void*)>(boot.runtime.field_get_value)(o,f,&v);return v;}

// An optional enum field and its literal names, resolved once per process.
struct EnumField {
 void *f=nullptr;std::map<int,std::string> names;
 void resolve(void *k,const char *name,std::string(*format)(const char*)){
  f=optional_field(k,name,nullptr);
  if(f)names=enum_literals(enum_class_of_field(k,name),format);
  if(names.empty())f=nullptr;
 }
 // "" for Unset/Normal (JSON null); a value without a literal keeps its number so it stays visible.
 std::optional<std::string> read(void *o)const{
  if(!f||!o)return std::nullopt;
  const int v=value_of<int>(o,f);auto it=names.find(v);return it!=names.end()?it->second:std::to_string(v);
 }
};
// The fields behind PgsPokemonDumpDetails. Each one is optional: a build without it leaves its key out.
struct DetailFields {
 bool proto_ready=false,display_ready=false;
 void *id=nullptr,*lucky=nullptr,*caught=nullptr,*traded=nullptr,*favorite=nullptr,*fort=nullptr;
 EnumField size;
 void *shiny=nullptr;int purified=-1;
 EnumField form,costume,gender;
} details;
void resolve_proto_details(void *k){
 if(details.proto_ready)return;
 details.id=optional_field(k,"id_","System.UInt64");
 details.lucky=optional_field(k,"isLucky_","System.Boolean");
 details.caught=optional_field(k,"creationTimeMs_","System.Int64");
 details.traded=optional_field(k,"tradedTimeMs_","System.Int64");
 details.favorite=optional_field(k,"favorite_","System.Boolean");
 details.fort=optional_field(k,"deployedFortId_","System.String");
 details.size.resolve(k,"size_",pgs_format_pokemon_enum_name);
 details.proto_ready=true;
}
void resolve_display_details(void *k){
 if(details.display_ready)return;
 details.shiny=optional_field(k,"Shiny","System.Boolean");
 if(!details.shiny)details.shiny=optional_field(k,"shiny_","System.Boolean");
 details.purified=alignment_value(k,"Purified");
 details.form.resolve(k,"Form",pgs_pokemon_dump_form_name);
 details.costume.resolve(k,"Costume",pgs_format_pokemon_enum_name);
 details.gender.resolve(k,"Gender",pgs_pokemon_dump_gender_name);
 details.display_ready=true;
}
PgsPokemonDumpDetails read_details(void *p,void *display){
 PgsPokemonDumpDetails d;
 if(details.id)d.id=value_of<uint64_t>(p,details.id);
 if(details.lucky)d.lucky=value_of<uint8_t>(p,details.lucky)!=0;
 if(details.caught)d.caught_at=value_of<int64_t>(p,details.caught);
 if(details.traded)d.traded_at=value_of<int64_t>(p,details.traded);
 if(details.favorite)d.favorite=value_of<uint8_t>(p,details.favorite)!=0;
 if(details.fort){void *gym=value_of<void*>(p,details.fort);d.deployed=gym&&fn<int(*)(void*)>(exp("string_length"))(gym)>0;}
 d.size=details.size.read(p);
 if(!display)return d;  // no display object: the display fields are left out and reported as not available
 if(details.shiny)d.shiny=value_of<uint8_t>(display,details.shiny)!=0;
 if(details.purified>0)d.purified=get<int>(display,"Alignment")==details.purified;
 d.form=details.form.read(display);
 d.costume=details.costume.read(display);
 d.gender=details.gender.read(display);
 return d;
}
std::string move_name(int id,bool named){
 if(!id)return "";
 if(named){auto it=cached_moves.find(id);if(it!=cached_moves.end())return it->second;}
 return std::to_string(id);
}

std::vector<std::string> dump(uint64_t token){
 Root gm=resolve("","IGameMasterData");require(bool(gm),"game master unavailable");
 load_levels(gm.get());
 const bool named=read_move_names();
 int count=0;Root hold=owned(count);std::vector<std::string> rows;
 void *pokemon=cls("Holoholo.Rpc","PokemonProto");resolve_proto_details(pokemon);
 for(int i=0;i<count;++i){
  Root row(at<void*>(hold.get(),0x20+size_t(i)*sizeof(void*)));
  require(row&&klass(row.get())==pokemon,"storage row identity");
  void *p=row.get();if(get<bool>(p,"isEgg_"))continue;
  Root display_root(get<void*>(p,"pokemonDisplay_","Holoholo.Rpc.PokemonDisplayProto"));
  void *display=display_root.get();
  require(display&&klass(display)==cls("Holoholo.Rpc","PokemonDisplayProto"),"Pokemon display unavailable");
  resolve_display_details(klass(display));
  const int shadow_val=shadow_alignment_value(klass(display));require(shadow_val>0,"shadow alignment unavailable");
  const bool shadow=get<int>(display,"Alignment")==shadow_val;
  const float multiplier=get<float>(p,"cpMultiplier_")+get<float>(p,"additionalCpMultiplier_");
  rows.push_back("{\"dex\":"+std::to_string(get<int>(p,"pokemonId_"))
   +",\"shadow\":"+(shadow?"true":"false")
   +",\"cp\":"+std::to_string(get<int>(p,"cp_"))
   +",\"levelHalf\":"+std::to_string(level_half(multiplier))
   +",\"atk\":"+std::to_string(get<int>(p,"individualAttack_"))
   +",\"def\":"+std::to_string(get<int>(p,"individualDefense_"))
   +",\"hp\":"+std::to_string(get<int>(p,"individualStamina_"))
   +",\"fast\":"+pgs_pokemon_dump_json_string(move_name(get<int>(p,"move1_"),named))
   +",\"charged\":["+pgs_pokemon_dump_json_string(move_name(get<int>(p,"move2_"),named))+","+pgs_pokemon_dump_json_string(move_name(get<int>(p,"move3_"),named))+"]"
   +",\"nickname\":"+pgs_pokemon_dump_json_string(string(get<void*>(p,"nickname_","System.String")))
   +pgs_pokemon_dump_details_json(read_details(p,display))+"}");
 }
 auto chunks=pgs_build_pokemon_dump_chunks(token,named,rows,kChunkBytes);require(!chunks.empty(),"export exceeds chunk budget");return chunks;
}

uint64_t parse_token(const char *s,uint32_t len){
 if(len<3||len>21||s[0]!='D'||s[1]!='|')return 0;
 uint64_t v=0;
 for(uint32_t i=2;i<len;i++){if(s[i]<'0'||s[i]>'9')return 0;const uint64_t digit=uint64_t(s[i]-'0');if(v>(uint64_t(INT64_MAX)-digit)/10)return 0;v=v*10+digit;}
 return v;
}
int publish(const PgsRuntimeTransportApi *tr,const std::string &json){
 const char kind[]="pokemon-dump";
 PgsRuntimeTransportString a[]={{kind,sizeof(kind)-1},{json.c_str(),uint32_t(json.size())}};
 return tr?tr->emit(19,nullptr,0,a,2):PGS_TRANSPORT_ERR_NOT_INSTALLED;
}
} // namespace

void pgs_pokemon_dump_tick(uint64_t tid,const PgsSharedMetadataOutput *metadata){
 if(!tid||tid!=uint64_t(gettid()))return;
 const auto tr=static_cast<const PgsRuntimeTransportApi*>(pgs_runtime_transport_api(1));
 if(!tr){pending.clear();return;}
 PGSRuntimeTransportSample state{};
 char text[32]{};uint32_t len=0;
 if(tr->sample(&state)!=PGS_TRANSPORT_OK||!state.snapshot_fresh||state.fault||
    tr->get_string(kSlot,text,sizeof(text),&len)!=PGS_TRANSPORT_OK){pending.clear();return;}
 const uint64_t token=parse_token(text,len);
 if(!token){pending.clear();return;}
 {
  if(token!=last_token){
   last_token=token;
   pending.clear();
   try{
    auto api=static_cast<const PgsBootApi*>(pgs_runtime_bootstrap_api(1));
    require(api&&api->snapshot(&boot)==0,"runtime bootstrap");md=metadata;require(md&&md->optional[OPT_ITEMS_LOOKUP]==PGS_SHARED_OPT_AVAILABLE,"storage service unavailable");
    pending.chunks=dump(token);
   }catch(const Failure &e){
    pending.chunks.push_back("{\"token\":"+std::to_string(token)+",\"phase\":\"error\",\"message\":"+pgs_pokemon_dump_json_string(e.where)+"}");
   }catch(...){
    pending.chunks.push_back("{\"token\":"+std::to_string(token)+",\"phase\":\"error\",\"message\":\"Pokemon export stopped after an unexpected error\"}");
   }
  }
 }
 if(pending.index>=pending.chunks.size())return;
 // Recheck the live authorization before any data leaves this owner tick.
 uint32_t current_len=0;char current[32]{};
 if(tr->get_string(kSlot,current,sizeof(current),&current_len)!=PGS_TRANSPORT_OK||parse_token(current,current_len)!=token){pending.clear();return;}
 const uint64_t now=now_ms();
 if(now<pending.next_send_ms)return;
 const int rc=publish(tr,pending.chunks[pending.index]);
 if(rc==PGS_TRANSPORT_OK){
  if(++pending.index>=pending.chunks.size())pending.clear();
  else pending.next_send_ms=now+kChunkGapMs;
 }else if(rc==PGS_TRANSPORT_STOPPED||rc==PGS_TRANSPORT_ERR_TOO_LARGE){
  pending.clear();
 }else{
  pending.next_send_ms=now+kChunkGapMs;
 }
}

void pgs_pokemon_dump_stop(){pending.clear();}
