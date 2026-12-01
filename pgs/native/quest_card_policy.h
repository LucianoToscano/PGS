#pragma once
#include <string>
namespace pgs_quest_card {
// Only the exact reward's known species and its active original encounter reward area qualify.
constexpr float kSpriteScale=1.6f; // 60% larger in front of grass; label and grass keep their original scale.
struct IvTriplet {int attack=-1,defense=-1,stamina=-1;};
inline bool valid_ivs(const IvTriplet &i){return i.attack>=0&&i.attack<=15&&i.defense>=0&&i.defense<=15&&i.stamina>=0&&i.stamina<=15;}
inline std::string iv_label(const IvTriplet &i){
 if(!valid_ivs(i))return {};
 const int pct=((i.attack+i.defense+i.stamina)*200+45)/90;
 const char *color=pct>=100?"#e53935":pct>=90?"#7d46d7":pct>=80?"#238c4b":nullptr;
 std::string percent=std::to_string(pct)+"%";
 if(color)percent=std::string("<color=")+color+">"+percent+"</color>";
 return "\n"+percent+" "+std::to_string(i.attack)+"/"+std::to_string(i.defense)+"/"+std::to_string(i.stamina);
}
inline bool reference_kind(int kind,bool value_type){return !value_type&&(kind==0x12||kind==0x15);}
inline bool valid_species(int species){return species>=1&&species<=4096;}
inline bool may_replace(int species,bool original_mark,bool grass_visible,bool image_enabled){
 return valid_species(species)&&original_mark&&grass_visible&&image_enabled;
}
}
