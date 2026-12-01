#include "quest_card_policy.h"
#include <cassert>
#include <cstdio>
int main(){
 using namespace pgs_quest_card;
 assert(may_replace(147,true,true,true));
 assert(!may_replace(0,true,true,true));
 assert(!may_replace(4097,true,true,true));
 assert(!may_replace(147,false,true,true));
 assert(!may_replace(147,true,false,true));
 assert(!may_replace(147,true,true,false));
 std::puts("quest_card: exact reward and visible stock marker gate holds");
}
