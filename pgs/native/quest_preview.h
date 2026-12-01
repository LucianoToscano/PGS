#pragma once
#include <stdint.h>
struct PgsSharedMetadataOutput;
// Quest Preview: read-only observation of the current field research rewards and accumulated
// encounters. Called from the same Unity-thread pass as the research coordinator; publishes one
// bounded frame per scan and performs no game request.
void pgs_quest_preview_tick(uint64_t tid,const PgsSharedMetadataOutput *metadata);
void pgs_quest_preview_stop(uint64_t tid);
void pgs_quest_preview_nudge();
