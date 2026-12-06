#include "pokemon_dump.h"
#include <cassert>
#include <cstdio>
#include <string>
#include <vector>

namespace {

// Formats game enum literals the way the export writes them.
void enum_names() {
  assert(pgs_format_pokemon_enum_name(nullptr).empty());
  assert(pgs_format_pokemon_enum_name("").empty());
  assert(pgs_format_pokemon_enum_name("Unset").empty());
  assert(pgs_format_pokemon_enum_name("PokemonSizeUnset").empty());
  assert(pgs_format_pokemon_enum_name("Bad-Name").empty());
  assert(pgs_format_pokemon_enum_name("RaichuAlola") == "RAICHU_ALOLA");
  assert(pgs_format_pokemon_enum_name("UnownA") == "UNOWN_A");
  assert(pgs_format_pokemon_enum_name("Fall2018") == "FALL_2018");
  assert(pgs_format_pokemon_enum_name("May2019Noevolve") == "MAY_2019_NOEVOLVE");
  assert(pgs_format_pokemon_enum_name("PikachuSummer2023A") == "PIKACHU_SUMMER_2023_A");
  assert(pgs_format_pokemon_enum_name("_1Noevolve") == "1_NOEVOLVE");
  assert(pgs_format_pokemon_enum_name("Xxs") == "XXS");
  assert(pgs_format_pokemon_enum_name("Xs") == "XS");
  assert(pgs_format_pokemon_enum_name("M") == "M");
  assert(pgs_format_pokemon_enum_name("Xl") == "XL");
  assert(pgs_format_pokemon_enum_name("Xxl") == "XXL");

  assert(pgs_pokemon_dump_form_name("Unset").empty());
  assert(pgs_pokemon_dump_form_name("RaichuNormal").empty());
  assert(pgs_pokemon_dump_form_name("Porygon2Normal").empty());
  assert(pgs_pokemon_dump_form_name("RaichuAlola") == "RAICHU_ALOLA");

  assert(pgs_pokemon_dump_gender_name("Unset").empty());
  assert(pgs_pokemon_dump_gender_name("Male") == "MALE");
  assert(pgs_pokemon_dump_gender_name("Female") == "FEMALE");
  assert(pgs_pokemon_dump_gender_name("Less") == "GENDERLESS");
}

// The detail keys, their order, null values, escaping and left-out (unavailable) fields.
void details() {
  PgsPokemonDumpDetails full;
  full.id = 4939236159174654793ULL;
  full.shiny = true; full.lucky = false; full.purified = false;
  full.form = "RAICHU_ALOLA"; full.costume = ""; full.gender = "FEMALE"; full.size = "XXL";
  full.caught_at = 1794051371366LL; full.traded_at = 0;
  full.favorite = true; full.deployed = false;
  assert(pgs_pokemon_dump_details_json(full)
         == ",\"id\":\"4939236159174654793\",\"shiny\":true,\"lucky\":false,\"purified\":false,"
            "\"form\":\"RAICHU_ALOLA\",\"costume\":null,\"gender\":\"FEMALE\",\"size\":\"XXL\","
            "\"caughtAt\":1794051371366,\"tradedAt\":null,\"favorite\":true,\"deployed\":false");

  PgsPokemonDumpDetails max_id;
  max_id.id = 18446744073709551615ULL;
  max_id.traded_at = 1700000000000LL;
  assert(pgs_pokemon_dump_details_json(max_id) == ",\"id\":\"18446744073709551615\",\"tradedAt\":1700000000000");

  PgsPokemonDumpDetails escaped;
  escaped.form = "A\"B\\C\n";
  assert(pgs_pokemon_dump_details_json(escaped) == ",\"form\":\"A\\\"B\\\\C\\u000a\"");

  assert(pgs_pokemon_dump_details_json(PgsPokemonDumpDetails{}).empty());
}

// A realistic worst-case row: every field set, a long form and a 512-character nickname of 3-byte UTF-8.
std::string long_row(int i) {
  std::string nickname;
  for (int k = 0; k < 512; ++k) nickname += "\xe3\x81\x82";
  PgsPokemonDumpDetails d;
  d.id = 18446744073709551615ULL - uint64_t(i);
  d.shiny = true; d.lucky = true; d.purified = true;
  d.form = "PIKACHU_ANNIVERSARY_2026_SINGAPORE_01"; d.costume = "GOTOUR_2023_BANDANA_NOEVOLVE";
  d.gender = "GENDERLESS"; d.size = "XXL";
  d.caught_at = 1794051371366LL; d.traded_at = 1794051371366LL;
  d.favorite = true; d.deployed = true;
  return "{\"dex\":1025,\"shadow\":false,\"cp\":10000,\"levelHalf\":101,\"atk\":15,\"def\":15,\"hp\":15,"
         "\"fast\":\"DRAGON_BREATH_FAST\",\"charged\":[\"BREAKING_SWIPE\",\"DRACO_METEOR\"],\"nickname\":"
         + pgs_pokemon_dump_json_string(nickname) + pgs_pokemon_dump_details_json(d) + "}";
}

void chunks() {
  assert(pgs_build_pokemon_dump_chunks(0,true,{},512).empty());
  assert(pgs_build_pokemon_dump_chunks(7,true,{},127).empty());
  assert(pgs_build_pokemon_dump_chunks(7,true,{std::string(513,'x')},512).empty());
  auto empty = pgs_build_pokemon_dump_chunks(7, true, {}, 512);
  assert(empty.size() == 1);
  assert(empty[0] == "{\"token\":7,\"phase\":\"done\",\"index\":0,\"count\":1,\"named\":true,\"pokemon\":[]}");

  std::vector<std::string> rows(5, "{\"dex\":1}");
  auto multi = pgs_build_pokemon_dump_chunks(9, false, rows, 160);
  assert(multi.size() == 2);
  assert(multi[0].find("\"phase\":\"part\",\"index\":0,\"count\":2,\"named\":false") != std::string::npos);
  assert(multi[1].find("\"phase\":\"done\",\"index\":1,\"count\":2,\"named\":false") != std::string::npos);

  // 3500 worst-case rows at the production chunk size: every chunk stays under the limit, no row is lost.
  constexpr size_t kChunkBytes = 192 * 1024;  // pokemon_dump.cpp kChunkBytes
  std::vector<std::string> big;
  for (int i = 0; i < 3500; ++i) big.push_back(long_row(i));
  assert(big[0].size() > 1900 && big[0].size() < 2100);
  auto parts = pgs_build_pokemon_dump_chunks(11, true, big, kChunkBytes);
  assert(parts.size() > 30);
  size_t found = 0;
  for (size_t i = 0; i < parts.size(); ++i) {
    assert(parts[i].size() <= kChunkBytes);
    const std::string head = "\"index\":" + std::to_string(i) + ",\"count\":" + std::to_string(parts.size());
    assert(parts[i].find(head) != std::string::npos);
    for (size_t at = parts[i].find("{\"dex\":"); at != std::string::npos; at = parts[i].find("{\"dex\":", at + 1)) ++found;
  }
  assert(found == big.size());
  assert(parts.back().find("\"phase\":\"done\"") != std::string::npos);
}

}  // namespace

int main() {
  assert(pgs_format_pokemon_move_name(nullptr).empty());
  assert(pgs_format_pokemon_move_name("").empty());
  assert(pgs_format_pokemon_move_name("MoveUnset").empty());
  assert(pgs_format_pokemon_move_name("VnBm001").empty());
  assert(pgs_format_pokemon_move_name("123").empty());
  assert(pgs_format_pokemon_move_name("V0224MovePoisonJabFast") == "POISON_JAB_FAST");
  assert(pgs_format_pokemon_move_name("V0031MoveEarthquake") == "EARTHQUAKE");
  assert(pgs_format_pokemon_move_name("V0100MoveXScissor") == "X_SCISSOR");
  assert(pgs_format_pokemon_move_name("V0342MoveVCreate") == "V_CREATE");
  assert(pgs_format_pokemon_move_name("V0235MoveConfusionFast") == "CONFUSION_FAST");
  assert(pgs_format_pokemon_move_name("PSYSTRIKE") == "PSYSTRIKE");
  assert(pgs_format_pokemon_move_name("CONFUSION_FAST") == "CONFUSION_FAST");

  enum_names();
  details();
  chunks();

  assert(pgs_pokemon_dump_json_string("a\"b\\c\x01\t\n") == "\"a\\\"b\\\\c\\u0001\\u0009\\u000a\"");
  assert(pgs_pokemon_dump_json_string("Flab\xc3\xa9") == "\"Flab\xc3\xa9\"");

  std::puts("pokemon_dump_test: PASS");
  return 0;
}
