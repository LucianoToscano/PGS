#pragma once
#include <stdint.h>
struct PgsSharedMetadataOutput;
// Stamp Rally: stamps one Poké Lid / stamp-collection PokéStop at a time. Java owns the rally (the GPX
// points, their progress and the travel) and sends each point once the player is there (transport
// string slot 12, "S1|..."); this controller opens the PokéStop nearest the point, presses the game's
// stamp screen (a long press), closes it and the PokéStop screen without spinning, and reports
// stamped / already / none / failed. Unity owner thread only.
// Returns true while a point is being stamped, so other map automation waits.
bool pgs_stamp_rally_tick(uint64_t tid, const PgsSharedMetadataOutput* metadata);
void pgs_stamp_rally_stop(uint64_t tid);
