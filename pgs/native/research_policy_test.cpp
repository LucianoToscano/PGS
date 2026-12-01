#include "research_policy.h"

#include <cassert>
#include <cstdio>
#include <string>

using namespace pgs_research;
namespace {
bool parses(const std::string &s,Config &c){return parse(s.data(),s.size(),c);}
Quest quest(int progress,int target,const char *templ="CHALLENGE_CATCH_EASY",bool bonus=false){
 Quest q;q.context=2;q.status=1;q.progress=progress;q.target=target;q.bonus=bonus;q.id=std::string(templ)+":1";q.templ=templ;return q;
}
}
int main(){
 Config c;
 assert(parses("R2|0|0|0|",c)&&c.valid&&!c.remove&&!c.claim&&c.templates.empty());
 assert(parses("R2|1|1|1|B_TWO,A_ONE",c)&&c.remove&&c.claim&&c.catch_encounters&&c.templates.size()==2&&c.templates.count("A_ONE"));
 assert(parses("R2|0|0|1|",c)&&c.catch_encounters&&!c.claim);
 for(const char *bad:{"","R2|","R1|1|1|","R2|2|0|0|","R2|1|1|1|A,","R2|1|1|1|,A","R2|1|1|1|A,,B","R2|1|1|1|A,A","R2|1|1|1|lower","R2|1|1|1|A B","R2|1|1|1","R2|1|1|2|"})
  assert(!parses(bad,c)&&!c.valid);
 assert(!parses("R2|1|1|0|"+std::string(kMaxTemplateBytes+1,'A'),c));
 // R3 (the preview build's header) keeps the R2 body and adds a read-only flag in front of it.
 assert(parses("R3|1|1|1|1|B_TWO,A_ONE",c)&&c.valid&&c.preview&&c.remove&&c.claim&&c.catch_encounters&&c.templates.size()==2);
 assert(parses("R3|0|0|0|0|",c)&&c.valid&&!c.preview&&!c.claim&&!c.remove);
 assert(parses("R3|1|0|0|0|",c)&&c.preview&&!c.claim&&!c.remove&&!c.catch_encounters);
 // A preview-only config can never act, whatever the task list says (the same challenge/active
 // literals the rest of this fixture uses).
 assert(decide(quest(5,5),c,2,1)==NONE&&decide(quest(2,5),c,2,1)==NONE);
 assert(parses("R3|1|1|0|0|CHALLENGE_CATCH_EASY",c)&&c.preview);  // and it does not borrow removal
 assert(decide(quest(2,5),c,2,1)==REMOVE);                        // removal is still decided by its own flag
 assert(parses("R3|1|0|0|0|CHALLENGE_CATCH_EASY",c)&&c.preview);
 assert(decide(quest(2,5),c,2,1)==NONE);                          // and never by the preview flag
 for(const char *bad:{"R3|","R3|1","R3|2|1|1|1|","R3|1|1|1|1","R3|1|1|1|1|A,","R3|1|1|1|1|,A","R3|1x1|1|1|"})
  assert(!parses(bad,c)&&!c.valid);
 assert(parses("R4|0123456789abcdef|0|0|0|",c)&&c.preview&&c.preview_session=="0123456789abcdef");
 assert(decide(quest(5,5),c,2,1)==NONE&&decide(quest(2,5),c,2,1)==NONE);
 assert(parses("R4|fedcba9876543210|1|1|1|A",c)&&c.remove&&c.claim&&c.catch_encounters&&c.templates.count("A"));
 assert(!parses("R4|0123456789abcdeg|0|0|0|",c)&&!c.valid);
 assert(!parses("R4|0123|0|0|0|",c)&&!c.valid);
 // R5: manual Limbo open request isolated from auto-catch, single exact id, 10 s origin window, one-shot nonce.
 assert(parses("R5|0123456789abcdef|50000|1|QID-EXACT-1|0|0|1|",c)&&c.valid&&c.preview&&
  c.preview_session=="0123456789abcdef"&&c.limbo_origin_ms==50000&&c.limbo_nonce==1&&c.limbo_id=="QID-EXACT-1"&&c.catch_encounters);
 // R5 never enables claim or remove on its own, even when catch_encounters=1.
 assert(decide(quest(5,5),c,2,1)==NONE&&decide(quest(2,5),c,2,1)==NONE);
 {
  std::string sess;uint64_t last_nonce=0;
  assert(evaluate_limbo_request(c,55000,sess,last_nonce)==LIMBO_EXECUTE&&sess=="0123456789abcdef"&&last_nonce==1);
  // Same nonce redelivered on next snapshot: strictly one-shot, never executed again.
  assert(evaluate_limbo_request(c,56000,sess,last_nonce)==LIMBO_NONE);
  // Arbitration blocks auto-catch on the exact manual target during the 10 s window, never on other ids.
  assert(auto_catch_blocked_by_limbo(c,59999,"QID-EXACT-1"));
  assert(!auto_catch_blocked_by_limbo(c,59999,"QID-OTHER"));
  assert(!auto_catch_blocked_by_limbo(c,60001,"QID-EXACT-1"));
  // Stale (>10 s from origin) request is rejected and consumes its nonce so it never fires late.
  Config stale;assert(parses("R5|0123456789abcdef|50000|2|QID-EXACT-1|0|0|1|",stale));
  assert(evaluate_limbo_request(stale,60001,sess,last_nonce)==LIMBO_STALE&&last_nonce==2);
  assert(evaluate_limbo_request(stale,55000,sess,last_nonce)==LIMBO_NONE);
  // Excessive future origin skew is rejected.
  Config skew;assert(parses("R5|0123456789abcdef|70000|3|QID-EXACT-1|0|0|0|",skew));
  assert(evaluate_limbo_request(skew,60000,sess,last_nonce)==LIMBO_STALE&&last_nonce==3);
  // Preview turned off / logout clears session state and resets nonce tracking.
  Config off;assert(parses("R2|0|0|1|",off));
  assert(evaluate_limbo_request(off,71000,sess,last_nonce)==LIMBO_NONE&&sess.empty()&&last_nonce==0);
  // New session starts cleanly at nonce 1.
  Config next_sess;assert(parses("R5|fedcba9876543210|72000|1|QID-EXACT-2|0|0|0|",next_sess));
  assert(evaluate_limbo_request(next_sess,72500,sess,last_nonce)==LIMBO_EXECUTE&&sess=="fedcba9876543210"&&last_nonce==1);
 }
 for(const char *bad:{
  "R5|0123456789abcdef|0|1|QID|0|0|0|",
  "R5|0123456789abcdef|50000|0|QID|0|0|0|",
  "R5|0123456789abcdef|50000|1||0|0|0|",
  "R5|0123456789abcdef|50000|1|A,B|0|0|0|",
  "R5|0123456789abcdef|50000|1|A B|0|0|0|",
  "R5|0123456789abcdeg|50000|1|QID|0|0|0|"
 })assert(!parses(bad,c)&&!c.valid);
 assert(!parses("R5|0123456789abcdef|50000|1|"+std::string(kMaxLimboIdBytes+1,'Q')+"|0|0|0|",c));
 // R2 output from an older/off build still parses byte for byte.
 assert(parses("R2|1|0|0|A",c)&&!c.preview);
 std::string many="R2|1|1|0|";for(size_t i=0;i<=kMaxTemplates;++i)many+=(i?",T":"T")+std::to_string(i);
 assert(!parses(many,c));

 const int challenge=2,active=1;
 assert(parses("R2|1|1|0|CHALLENGE_CATCH_EASY",c));
 assert(decide(quest(5,5),c,challenge,active)==CLAIM);                 // met goal claims, never removes
 assert(decide(quest(2,5),c,challenge,active)==REMOVE);                // selected unfinished task
 assert(decide(quest(2,5,"OTHER_TASK"),c,challenge,active)==NONE);     // unselected task kept
 assert(decide(quest(2,5,"CHALLENGE_CATCH_EASY",true),c,challenge,active)==NONE);  // gym bonus kept
 Quest special=quest(2,5);special.context=1;assert(decide(special,c,challenge,active)==NONE);
 Quest done=quest(5,5);done.status=2;assert(decide(done,c,challenge,active)==NONE);  // already claimed
 Quest no_goal=quest(0,0,"OTHER_TASK");assert(decide(no_goal,c,challenge,active)==NONE);
 assert(parses("R2|0|1|0|",c));
 assert(decide(quest(5,5),c,challenge,active)==CLAIM&&decide(quest(2,5),c,challenge,active)==NONE);
 assert(parses("R2|1|0|0|CHALLENGE_CATCH_EASY",c));
 assert(decide(quest(5,5),c,challenge,active)==NONE&&decide(quest(2,5),c,challenge,active)==REMOVE);
 assert(decide(quest(5,5,"CHALLENGE_CATCH_EASY",true),Config{},challenge,active)==NONE);  // invalid config
 assert(remove_retry_ms(1)==30000&&remove_retry_ms(2)==120000&&remove_retry_ms(3)==0&&remove_retry_ms(0)==0);
 std::puts("PASS research policy: wire config bounds, claim-before-remove, selected templates only, bonus/special/claimed tasks protected, bounded removal retries");
 return 0;
}
