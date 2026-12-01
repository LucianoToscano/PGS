#pragma once
#include <cstdint>
// Research preview directly on QuestRewardItem, scoped to current reward and session.
void pgs_quest_card_tick(uint64_t tid,const void *metadata);
void pgs_quest_card_stop(uint64_t tid);
