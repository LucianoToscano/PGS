#include "quest_card_policy.h"
#include <cassert>
#include <cstdio>
int main(){
 using namespace pgs_quest_card;
 static_assert(kSpriteScale>=1.5f&&kSpriteScale<=1.75f,"requested enlargement");
 assert(may_replace(147,true,true,true));
 assert(!may_replace(0,true,true,true));
 assert(!may_replace(4097,true,true,true));
 assert(!may_replace(147,false,true,true));
 assert(!may_replace(147,true,false,true));
 assert(!may_replace(147,true,true,false));
 assert(reference_kind(0x12,false));
 assert(reference_kind(0x15,false));
 assert(!reference_kind(0x15,true));
 assert(!reference_kind(0x11,true));
 assert(!reference_kind(0x08,false));
 assert(iv_label({}).empty());
 assert(iv_label({15,-1,15}).empty());
 assert(iv_label({16,15,15}).empty());
 assert(iv_label({12,10,12})=="\n76% 12/10/12");
 assert(iv_label({13,14,15})=="\n<color=#7d46d7>93%</color> 13/14/15");
 assert(iv_label({15,15,15})=="\n<color=#e53935>100%</color> 15/15/15");
 std::puts("quest_card: exact reward, stock marker and proven IV formatting");
}
