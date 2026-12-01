#pragma once
#include <stdint.h>
#include <string>
struct PgsSharedMetadataOutput;
// Quest Preview: read-only observation of the current field research rewards and accumulated
// encounters. Called from the same Unity-thread pass as the research coordinator; publishes one
// bounded frame per scan and performs no game request.
void pgs_quest_preview_tick(uint64_t tid,const PgsSharedMetadataOutput *metadata);
void pgs_quest_preview_stop(uint64_t tid);

// The native card consumes the same individual reward reader as the PGS dialog. The caller
// roots Data and immediately roots display; no object pointer crosses the Java/event boundary.
struct PgsQuestCardRead {
 int species=0,gender=0,attack=-1,defense=-1,stamina=-1,cp=-1;
 std::string name;
 void *display=nullptr;
};
bool pgs_quest_preview_read_card(uint64_t tid,const PgsSharedMetadataOutput *metadata,
 const std::string &session,void *quest,void *reward,PgsQuestCardRead &out);
