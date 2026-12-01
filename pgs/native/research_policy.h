#pragma once
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <set>
#include <string>
// Pure field research policy: the Java wire config and the per-quest decision. No game calls.
namespace pgs_research {
constexpr size_t kMaxTemplates=300,kMaxTemplateBytes=96;
struct Config {bool valid=false,remove=false,claim=false,catch_encounters=false,preview=false;std::set<std::string> templates;std::string preview_session;};
// Template ids are the game's quest template keys, e.g. CHALLENGE_CATCH_EASY_POKEMON.
inline bool template_char(char c){return (c>='A'&&c<='Z')||(c>='0'&&c<='9')||c=='_';}
// "R2|remove|claim|catch|T1,T2,..." with 0/1 flags and an optional, duplicate-free template list.
// R3 keeps that body and prepends its own read-only flag: "R3|preview|remove|claim|catch|T1,...".
// The preview flag never enables an action: decide() ignores it, so a preview-only config cannot claim,
// remove or catch anything. R2 is still produced by a build whose preview is off, so an older native
// side keeps working unchanged.
inline bool flag(char c){return c=='0'||c=='1';}
namespace detail {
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
 if(!s||n<9||n>kMaxTemplates*(kMaxTemplateBytes+1)+28)return false;
 if(!std::memcmp(s,"R2|",3))return detail::parse_body(s,n,3,out);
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
