#pragma once
namespace pgs_quest_card {
// Only the exact reward's known species and the original visible question-mark sprite qualify.
inline bool valid_species(int species){return species>=1&&species<=4096;}
inline bool may_replace(int species,bool original_mark,bool grass_visible,bool image_enabled){
 return valid_species(species)&&original_mark&&grass_visible&&image_enabled;
}
}
