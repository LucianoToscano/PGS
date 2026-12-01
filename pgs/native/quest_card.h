#pragma once
#include <cstdint>
// Quest reward preview, in the game's own research card. Hooks the cell's ResetData and, when the
// setting is on, shows the reward Pokemon's sprite where the card draws its question mark. Same shape
// as Egg Preview: install once, validated signature, weak-tracked cells, off means stock art.
void pgs_quest_card_tick(uint64_t tid, const void *metadata);
void pgs_quest_card_stop(uint64_t tid);
