#include "quest_card_policy.h"
#include <cassert>
#include <cstdio>
int main(){
 using namespace pgs_quest_card;
 constexpr auto box=quest_icon_box();
 static_assert(contained_icon(box),"no overflow beyond original reward marker");
 static_assert(box.right-box.left>0.77f&&box.right-box.left<0.79f,"circle-size width");
 static_assert(box.top-box.bottom>0.77f&&box.top-box.bottom<0.79f,"circle-size height");
 static_assert((box.left+box.right)*0.5f>0.499f&&(box.left+box.right)*0.5f<0.501f,"center horizontally");
 static_assert((box.bottom+box.top)*0.5f>0.58f&&(box.bottom+box.top)*0.5f<0.60f,"slight upward shift");
 assert(!contained_icon({0.f,-0.01f,1.f,1.f}));
 assert(!contained_icon({0.f,0.f,1.01f,1.f}));
 assert(!contained_icon({0.7f,0.2f,0.6f,0.8f}));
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
