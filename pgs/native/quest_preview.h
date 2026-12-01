#pragma once
#include <stdint.h>
struct PgsSharedMetadataOutput;
// Quest Preview: read-only observation of the current field research rewards and accumulated
// encounters. Called from the same Unity-thread pass as the research coordinator; publishes one
// bounded frame per scan and performs no game request.
void pgs_quest_preview_tick(uint64_t tid,const PgsSharedMetadataOutput *metadata);
void pgs_quest_preview_stop(uint64_t tid);
// The species this reader could prove for one quest instance (QuestId, no "q:" prefix): 1 and *species
// set when exactly one encounter reward carried one readable species, 0 otherwise. Never a guess: an
// ambiguous, absent or unreadable encounter is reported as 0 so the caller keeps the game's "?".
int pgs_quest_preview_species(const char *quest_id,int *species);
