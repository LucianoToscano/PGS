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
// The same reveal, including what the card label needs (gender, IVs, the game's localized name) and the
// tier the storage list would colour it with. Filled only when the species was proved; the caller must
// treat 0 as "draw nothing". Never a guess: absent values stay 0 and are not printed.
struct PgsQuestCardReveal {
  int species;      // 1..kMaxSpecies, or 0 when nothing may be drawn
  int gender;       // the game's 1/2/3 mapping, 0 when absent
  int attack, defense, stamina;  // IVs, 0 when any of the three is absent
  int tier;         // 100/90/80 as used by the storage list colours, 0 when below
  char name[96];    // the game's own localized name, "" when it did not answer
};
int pgs_quest_preview_reveal(const char *quest_id, PgsQuestCardReveal *out);
// The label data for a species the card already identified from its own reward. Used only to print the
// name/gender/IVs the reader read; a miss leaves the sprite alone. Never a source of a species.
int pgs_quest_preview_reveal_by_species(int species, PgsQuestCardReveal *out);
