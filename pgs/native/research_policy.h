#pragma once
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <set>
#include <string>
// Pure field research policy: the Java wire config and the per-quest decision. No game calls.
namespace pgs_research {
constexpr size_t kMaxTemplates=300,kMaxTemplateBytes=96;
constexpr size_t kMaxLimboIdBytes=96;
constexpr uint64_t kLimboRequestWindowMs=10000,kLimboMaxFutureSkewMs=2000;
constexpr size_t kMaxWireBytes=kMaxTemplates*(kMaxTemplateBytes+1)+kMaxLimboIdBytes+96;
struct Config {
 bool valid=false,remove=false,claim=false,catch_encounters=false,preview=false;
 std::set<std::string> templates;
 std::string preview_session;
 uint64_t limbo_origin_ms=0,limbo_nonce=0;
 std::string limbo_id;
};
// Template ids are the game's quest template keys, e.g. CHALLENGE_CATCH_EASY_POKEMON.
inline bool template_char(char c){return (c>='A'&&c<='Z')||(c>='0'&&c<='9')||c=='_';}
// Printable ASCII without wire delimiters, matching QuestPreviewData.validLimboId().
inline bool limbo_id_char(char c){const auto u=static_cast<unsigned char>(c);return u>=0x21&&u<=0x7e&&c!='|'&&c!=',';}
inline bool valid_limbo_id(const char *s,size_t n){
 if(!s||n==0||n>kMaxLimboIdBytes)return false;
 for(size_t i=0;i<n;++i)if(!limbo_id_char(s[i]))return false;
 return true;
}
// "R2|remove|claim|catch|T1,T2,..." with 0/1 flags and an optional, duplicate-free template list.
// R3 keeps that body and prepends its own read-only flag: "R3|preview|remove|claim|catch|T1,...".
// R4 binds preview to a 16-hex session token: "R4|<session>|remove|claim|catch|T1,...".
// R5 adds a single, exact-id manual Limbo open request isolated from auto-catch:
// "R5|<session>|<origin_ms>|<nonce>|<exact_id>|remove|claim|catch|T1,...".
// The preview flag and R5 fields never enable auto-claim, auto-remove or auto-catch: decide() ignores them.
inline bool flag(char c){return c=='0'||c=='1';}
namespace detail {
inline bool parse_u64_pos(const char *s,size_t n,size_t &at,uint64_t &out){
 if(at>=n||s[at]<'1'||s[at]>'9')return false;
 uint64_t v=0;size_t start=at;
 while(at<n&&s[at]!='|'){
  if(s[at]<'0'||s[at]>'9'||at-start>=19)return false;
  const uint64_t d=uint64_t(s[at]-'0');
  if(v>(UINT64_MAX-d)/10)return false;
  v=v*10+d;++at;
 }
 if(at>=n||s[at]!='|'||v==0)return false;
 ++at;out=v;return true;
}
inline bool parse_body(const char *s,size_t n,size_t at,Config &out){
 Config c;
 if(at>=n)return false;
 if(!flag(s[at])||at+1>=n||s[at+1]!='|'||at+2>=n||!flag(s[at+2])||at+3>=n||s[at+3]!='|'||at+4>=n||!flag(s[at+4])||at+5>=n||s[at+5]!='|')return false;
 c.remove=s[at]=='1';c.claim=s[at+2]=='1';c.catch_encounters=s[at+4]=='1';
 at+=6;
 while(at<n){
  size_t end=at;while(end<n&&s[end]!=',')++end;
  if(end==at||end-at>kMaxTemplateBytes)return false;
  for(size_t i=at;i<end;++i)if(!template_char(s[i]))return false;
  if(!c.templates.insert(std::string(s+at,end-at)).second||c.templates.size()>kMaxTemplates)return false;
  if(end==n)break;
  at=end+1;if(at==n)return false;  // trailing comma
 }
 c.valid=true;out=c;return true;
}
}  // namespace detail
inline bool parse(const char *s,size_t n,Config &out){
 out=Config{};
 if(!s||n<9||n>kMaxWireBytes)return false;
 if(!std::memcmp(s,"R2|",3))return detail::parse_body(s,n,3,out);
 if(!std::memcmp(s,"R5|",3)){
  if(n<32||s[19]!='|')return false;
  for(size_t i=3;i<19;++i)if(!((s[i]>='0'&&s[i]<='9')||(s[i]>='a'&&s[i]<='f')))return false;
  size_t at=20;uint64_t origin_ms=0,nonce=0;
  if(!detail::parse_u64_pos(s,n,at,origin_ms)||!detail::parse_u64_pos(s,n,at,nonce))return false;
  size_t id_end=at;while(id_end<n&&s[id_end]!='|')++id_end;
  if(id_end>=n||!valid_limbo_id(s+at,id_end-at))return false;
  Config c;if(!detail::parse_body(s,n,id_end+1,c))return false;
  c.preview=true;c.preview_session.assign(s+3,16);
  c.limbo_origin_ms=origin_ms;c.limbo_nonce=nonce;c.limbo_id.assign(s+at,id_end-at);
  out=c;return true;
 }
 // A tagged preview session is ephemeral and independent of the action flags.
 if(!std::memcmp(s,"R4|",3)){
  if(n<26||s[19]!='|')return false;
  for(size_t i=3;i<19;++i)if(!((s[i]>='0'&&s[i]<='9')||(s[i]>='a'&&s[i]<='f')))return false;
  Config c;if(!detail::parse_body(s,n,20,c))return false;
  c.preview=true;c.preview_session.assign(s+3,16);out=c;return true;
 }
 if(!std::memcmp(s,"R3|",3)){
  Config c;
  if(n<11||!flag(s[3])||s[4]!='|')return false;
  if(!detail::parse_body(s,n,5,c))return false;
  c.preview=s[3]=='1';
  out=c;return true;
 }
 return false;
}
enum LimboDecision {LIMBO_NONE=0,LIMBO_EXECUTE=1,LIMBO_STALE=2};
// One-shot evaluation of a manual R5 Limbo open request. Rotating or clearing preview_session
// cancels prior state; a stale request consumes its nonce so snapshot redeliveries stay silent.
inline LimboDecision evaluate_limbo_request(const Config &c,uint64_t now_ms,std::string &session_state,uint64_t &last_nonce){
 if(!c.valid||!c.preview||c.preview_session.empty()){session_state.clear();last_nonce=0;return LIMBO_NONE;}
 if(session_state!=c.preview_session){session_state=c.preview_session;last_nonce=0;}
 if(c.limbo_nonce==0||c.limbo_origin_ms==0||c.limbo_id.empty())return LIMBO_NONE;
 if(c.limbo_nonce<=last_nonce)return LIMBO_NONE;
 last_nonce=c.limbo_nonce;
 if(c.limbo_origin_ms>now_ms+kLimboMaxFutureSkewMs)return LIMBO_STALE;
 if(now_ms>c.limbo_origin_ms&&now_ms-c.limbo_origin_ms>kLimboRequestWindowMs)return LIMBO_STALE;
 return LIMBO_EXECUTE;
}
// Arbitration: while a fresh manual R5 request targets quest_id, auto-catch must never race it.
inline bool auto_catch_blocked_by_limbo(const Config &c,uint64_t now_ms,const std::string &quest_id){
 if(!c.valid||!c.preview||c.limbo_nonce==0||c.limbo_origin_ms==0||c.limbo_id.empty()||quest_id.empty())return false;
 if(c.limbo_id!=quest_id)return false;
 if(c.limbo_origin_ms>now_ms+kLimboMaxFutureSkewMs)return false;
 return !(now_ms>c.limbo_origin_ms&&now_ms-c.limbo_origin_ms>kLimboRequestWindowMs);
}
struct Quest {int context=0,status=0,progress=0,target=0;bool bonus=false;std::string id,templ;};
enum Action {NONE,CLAIM,REMOVE};
// Only active field research (context == challenge) is ever touched. A met goal is claimed when
// claiming is on and is never removed; an unmet goal is removed only when its exact template is
// selected. Gym bonus tasks are never removed. The preview flag is deliberately absent here.
inline Action decide(const Quest &q,const Config &c,int challenge,int active){
 if(!c.valid||q.context!=challenge||q.status!=active||q.id.empty()||q.templ.empty())return NONE;
 if(q.target>0&&q.progress>=q.target)return c.claim?CLAIM:NONE;
 if(c.remove&&!q.bonus&&c.templates.count(q.templ))return REMOVE;
 return NONE;
}
// A failed removal (refused, no answer, or interrupted) is retried while the task is still listed,
// later each time: 30 s after the first failure, 2 min after the second, then never. Repeating a
// removal is harmless; claims are never repeated.
inline uint64_t remove_retry_ms(int failed_attempts){return failed_attempts==1?30000:failed_attempts==2?120000:0;}
}  // namespace pgs_research
