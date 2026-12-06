#pragma once
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <string>
// Quest Preview policy: what may be shown on a research card, and the bounded row format that carries
// it to the Java side. Pure: copied values in, a result out. No game, Android or managed-object access.
//
// Rules that the audit of the first text-only preview (PR #125) found broken, and that this header now
// makes executable:
//   * a reward belongs to one quest instance, never to a task template: two identical tasks can hand
//     out different Pokemon, and one quest can carry several encounter rewards. Every row therefore
//     carries the quest's own id (the account-stable identity) plus the reward's 1-based index;
//   * a card is only revealed when the species was actually read for that instance (ReadState::READ and
//     a species inside 1..kMaxSpecies). A familiar template is NOT evidence: the species stays hidden and
//     the game's question mark is left untouched (Report::unknown);
//   * IVs, CP, gender, form and shiny are separate flags. The game does not hand them out with a field
//     research reward, so they are normally absent and must not be invented from the template;
//   * the Java side never has to guess what an empty field means: each row states its own flags.
namespace pgs_quest_preview {
constexpr int kMaxSpecies = 1025;          // the bundled base-species sprite range (feed-icons/pokemon)
constexpr int kMaxRewardsPerQuest = 16;    // the game caps a quest's reward list well below this
constexpr int kMaxQuests = 200;            // the same scan bound research.cpp uses
constexpr size_t kMaxQuestId = 160;        // QuestProto.QuestId is far shorter than this
constexpr size_t kMaxTemplate = 96;        // research_policy.h kMaxTemplateBytes
constexpr size_t kMaxTaskText = 200;
constexpr size_t kMaxName = 96;            // matches the Java row name bound
constexpr size_t kMaxRowBytes = 512;
constexpr int kMaxRows = 64;               // quest rows carried by one preview frame
constexpr size_t kMaxQuestBytes = 8192;    // the quest group's byte budget
constexpr int kMaxLimboRows = 32;          // accumulated ("limbo") encounters in the same frame
constexpr size_t kMaxLimboBytes = 4096;
// The whole frame, including its header. Must equal QuestPreviewData.MAX_FRAME on the Java side; the
// cross-language test (pgs/test/test_quest_preview_wire.py) fails when the two ever drift apart.
constexpr size_t kMaxFrameBytes = 16384;
static_assert(kMaxQuestBytes + kMaxLimboBytes + 128 <= kMaxFrameBytes, "the two groups must fit one frame");
// One row must always fit the row buffer: header + identity + name + task text + fixed numbers.
static_assert(kMaxQuestId + 32 + kMaxName + kMaxTaskText + 160 <= kMaxRowBytes * 2, "a row must fit the row scratch buffer");
constexpr int kMaxIvs = 15, kMinIvs = 0, kMaxCp = 20000;

// A fallback for UI Data without AssociatedQuest: exact object identity only, and unique.
struct UniqueRewardMatch {
 unsigned count=0;
 void observe(const void *requested,const void *candidate){
  if(requested&&requested==candidate&&count<2)++count;
 }
 bool unique()const{return count==1;}
};

// A field read succeeded, failed, or was never attempted. FAILED is not "absent": a quest whose
// encounter object could not be read must not be reported as "no encounter reward".
enum ReadState { UNREAD = 0, READ = 1, FAILED = 2 };
enum Kind { K_NO_ENCOUNTER = 0, K_SPECIES = 1, K_UNKNOWN_ENCOUNTER = 2 };

inline bool is_encounter_reward(bool has_pokemon_encounter, bool type_is_pokemon_encounter) {
  return has_pokemon_encounter || type_is_pokemon_encounter;
}

// Optional metadata must not invalidate an independently read species. Catch only the
// caller's checked metadata failure; unexpected exceptions still fail the entire scan.
template<class MetadataFailure, class Read>
inline auto optional_value(Read read) -> decltype(read()) {
  try { return read(); } catch (const MetadataFailure&) { return {}; }
}

// What the caller read from the game for one reward slot. Nothing here is inferred.
struct RewardInput {
  int type = 0;                     // QuestRewardProto.Type literal, only to find the encounter slots
  bool is_encounter = false;
  ReadState encounter = UNREAD;     // the encounter sub-message (get_PokemonEncounter)
  int species = 0;                  // 0 when unknown; never a template default
  bool has_display = false;
  const char *name = nullptr;       // localized PokemonName from the game's own i18n, when it answered
  int form = 0, gender = 0;
  int shiny = -1;                   // -1 unknown, 0 confirmed not shiny, 1 confirmed shiny
  int attack = -1, defense = -1, stamina = -1;  // -1 unknown
  int cp = -1;
};

struct Reward {
  const char *name = nullptr;       // never invented: only what the game's i18n returned for this species
  int slot = 0;                     // 1-based position in QuestRewardProto
  Kind kind = K_NO_ENCOUNTER;
  int species = 0, form = 0, gender = 0, shiny = -1, attack = -1, defense = -1, stamina = -1, cp = -1;
};

struct QuestInput {
  const char *id = nullptr;         // QuestProto.QuestId; the identity a manual action is keyed on
  const char *templ = nullptr;      // TemplateId, only for the settings catalog
  const char *task = nullptr;       // localized task text, optional
  bool bonus = false;               // IsBonusChallenge (gym stamp), never the same reward list
  int progress = 0, target = 0;
  ReadState rewards = UNREAD;       // the QuestRewards field itself
  const RewardInput *list = nullptr;
  size_t count = 0;
};

struct Report {
  Kind kind = K_NO_ENCOUNTER;
  int encounters = 0;               // encounter rewards seen
  int species[4] = {0, 0, 0, 0};
  int species_count = 0;
  bool mixed = false;               // several encounter rewards with different species
  bool complete = false;            // goal met (progress >= target > 0)
  bool unknown = false;             // an encounter reward whose species could not be read
  bool unreadable = false;          // the reward list could not be read at all
};

inline bool printable(char c) { return static_cast<unsigned char>(c) >= 0x20 && static_cast<unsigned char>(c) <= 0x7e && c != '\\' && c != '"'; }

// A reward list that could not be read is not an empty list.
inline Report analyze(const QuestInput &q) {
  Report r;
  // Only a completed read of a non-null list can prove "there is no encounter reward". Anything else
  // keeps the game's question mark (unknown), which is also what an unreadable list produces.
  if (q.rewards != ReadState::READ || q.list == nullptr || q.count > static_cast<size_t>(kMaxRewardsPerQuest)) {
    r.unreadable = true;
    r.kind = K_UNKNOWN_ENCOUNTER;
    r.unknown = true;
    return r;
  }
  r.complete = q.target > 0 && q.progress >= q.target;
  for (size_t i = 0; i < q.count; ++i) {
    const RewardInput &in = q.list[i];
    if (!in.is_encounter) continue;
    ++r.encounters;
    const bool known = in.encounter == ReadState::READ && in.species >= 1 && in.species <= kMaxSpecies;
    if (!known) {
      r.unknown = true;
      continue;
    }
    bool seen = false;
    for (int k = 0; k < r.species_count; ++k) if (r.species[k] == in.species) seen = true;
    if (seen) continue;
    if (r.species_count < 4) {
      r.species[r.species_count++] = in.species;
    } else {
      r.mixed = true;
    }
  }
  if (r.encounters == 0) r.kind = K_NO_ENCOUNTER;
  else if (r.species_count == 0) r.kind = K_UNKNOWN_ENCOUNTER;          // all unreadable: keep the "?"
  else if (r.species_count > 1 || r.mixed) r.kind = K_UNKNOWN_ENCOUNTER; // ambiguous: keep the "?"
  else r.kind = K_SPECIES;
  r.mixed = r.mixed || r.species_count > 1;
  return r;
}

// One encounter reward copied for display; fields the game did not give stay -1 and are not printed.
inline Reward reward_of(const RewardInput &in, int slot) {
  Reward w;
  w.slot = slot;
  if (!in.is_encounter) {
    w.kind = K_NO_ENCOUNTER;
    return w;
  }
  const bool known = in.encounter == ReadState::READ && in.species >= 1 && in.species <= kMaxSpecies;
  if (!known) {
    w.kind = K_UNKNOWN_ENCOUNTER;
    return w;
  }
  w.kind = K_SPECIES;
  w.species = in.species;
  w.name = in.name;
  if (in.has_display) {
    w.form = in.form;
    w.gender = in.gender;
    if (in.gender < 0 || in.gender > 3) w.gender = 0;
    w.shiny = in.shiny == 0 || in.shiny == 1 ? in.shiny : -1;
  }
  if (in.attack >= kMinIvs && in.attack <= kMaxIvs && in.defense >= kMinIvs && in.defense <= kMaxIvs &&
      in.stamina >= kMinIvs && in.stamina <= kMaxIvs)
    w.attack = in.attack, w.defense = in.defense, w.stamina = in.stamina;
  if (in.cp >= 0 && in.cp <= kMaxCp) w.cp = in.cp > 0 ? in.cp : -1;
  return w;
}

// A row's identity: the quest's own id when the game gave one, else its template plus its position in
// the scan. Never the display text: two "Win a raid" tasks can share text AND reward.
inline std::string identity(const QuestInput &q, int index) {
  if (q.id && *q.id) {
    std::string id(q.id);
    bool ok = id.size() <= kMaxQuestId;
    for (char c : id) if (!printable(c)) ok = false;
    if (ok) return "q:" + id;
  }
  std::string key = "t:";
  key += q.templ ? q.templ : "";
  if (key.size() > 3 + kMaxTemplate) key.resize(3 + kMaxTemplate);
  for (char &c : key) if (!printable(c)) c = '_';
  return key + "#" + std::to_string(index);
}

// ---- bounded row buffer -------------------------------------------------------------------------
// Rows are appended as JSON objects. A row that does not fit is not written and marks the batch
// truncated; nothing is ever cut in half, so the Java parser only sees whole rows.
struct Batch {
  char *out = nullptr;
  size_t cap = 0, len = 0;
  int count = 0, limit = 0;
  bool truncated = false;
  Batch(char *buffer, size_t capacity, int max_rows) : out(buffer), cap(capacity), limit(max_rows) {
    if (out && cap) out[0] = 0;
  }
  bool full() const { return count >= limit; }
  void mark() { truncated = true; }
};

inline void put(Batch &b, const char *s, size_t n) {
  if (!b.out || b.len + n + 1 > b.cap) { b.truncated = true; return; }
  std::memcpy(b.out + b.len, s, n);
  b.len += n;
  b.out[b.len] = 0;
}
inline void put_lit(Batch &b, const char *s) { put(b, s, std::strlen(s)); }
inline void put_int(Batch &b, int v) { put_lit(b, std::to_string(v).c_str()); }
// UTF-8 in, JSON string out; control bytes become spaces, quotes and backslashes are escaped, and the
// value is cut on a UTF-8 boundary so the Java side never receives half a character.
inline void put_json(Batch &b, const char *s, size_t max) {
  if (!b.out) { b.truncated = true; return; }
  std::string v;
  const size_t n = s ? std::strlen(s) : 0;
  for (size_t i = 0; i < n && v.size() < max;) {
    const unsigned char c = static_cast<unsigned char>(s[i]);
    if (c < 0x80) {
      const bool escape = c == '"' || c == '\\';
      if (max - v.size() < (escape ? 2u : 1u)) break;
      if (escape) v += '\\';
      v += c < 0x20 ? ' ' : static_cast<char>(c);
      ++i; continue;
    }
    size_t width = c >= 0xc2 && c <= 0xdf ? 2 : c >= 0xe0 && c <= 0xef ? 3 : c >= 0xf0 && c <= 0xf4 ? 4 : 0;
    bool valid = width && width <= n-i;
    if (valid) {
      for (size_t j=1;j<width;++j) if ((static_cast<unsigned char>(s[i+j]) & 0xc0) != 0x80) valid=false;
      const unsigned char second=static_cast<unsigned char>(s[i+1]);
      if ((c==0xe0&&second<0xa0)||(c==0xed&&second>=0xa0)||(c==0xf0&&second<0x90)||(c==0xf4&&second>=0x90)) valid=false;
    }
    if (!valid) { v += ' '; ++i; continue; }
    if (width > max-v.size()) break;
    v.append(s+i,width); i+=width;
  }
  put_lit(b, "\"");
  put(b, v.data(), v.size());
  put_lit(b, "\"");
}

// Encodes one quest row. Returns false (and marks the batch truncated) when the row does not fit.
// {"k":"quest","id":"...","slot":n,"species":n,"form":n,"gender":n,"shiny":-1|0|1,"ivs":[a,d,s]|null,
//  "cp":n|-1,"ready":bool,"state":n,"d":"task text"}
inline bool append_quest(Batch &b, const QuestInput &q, const Reward &w, const Report &r, int index) {
  if (!b.out || b.full()) { b.truncated = true; return false; }
  char scratch[kMaxRowBytes * 2];
  Batch t(scratch, sizeof(scratch), 1);
  put_lit(t, "{\"k\":\"quest\",\"id\":");
  const std::string key = identity(q, index);
  put_json(t, key.c_str(), kMaxQuestId + 32);
  // The scratch buffer holds the escaped row; oversized rows are refused whole below.
  put_lit(t, ",\"slot\":");
  put_int(t, w.slot);
  put_lit(t, ",\"species\":");
  put_int(t, w.kind == K_SPECIES ? w.species : 0);
  put_lit(t, ",\"form\":");
  put_int(t, w.kind == K_SPECIES ? w.form : 0);
  put_lit(t, ",\"gender\":");
  put_int(t, w.kind == K_SPECIES ? w.gender : 0);
  put_lit(t, ",\"shiny\":");
  put_int(t, w.kind == K_SPECIES ? w.shiny : -1);
  put_lit(t, ",\"ivs\":");
  if (w.kind == K_SPECIES && w.attack >= 0 && w.defense >= 0 && w.stamina >= 0) {
    put_lit(t, "[");
    put_int(t, w.attack);
    put_lit(t, ",");
    put_int(t, w.defense);
    put_lit(t, ",");
    put_int(t, w.stamina);
    put_lit(t, "]");
  } else {
    put_lit(t, "null");
  }
  put_lit(t, ",\"cp\":");
  put_int(t, w.kind == K_SPECIES ? w.cp : -1);
  put_lit(t, ",\"ready\":");
  put_lit(t, r.complete ? "true" : "false");
  put_lit(t, ",\"state\":");
  put_int(t, static_cast<int>(w.kind));
  put_lit(t, ",\"n\":");
  put_json(t, w.kind == K_SPECIES && w.name ? w.name : "", kMaxName);
  put_lit(t, ",\"d\":");
  put_json(t, q.task ? q.task : "", kMaxTaskText);
  put_lit(t, "}");
  if (t.truncated || t.len >= kMaxRowBytes) { b.truncated = true; return false; }
  if (b.len + t.len + 2 > b.cap) { b.truncated = true; return false; }
  if (b.count) put_lit(b, ",");
  put(b, t.out, t.len);
  ++b.count;
  return true;
}

// A quest with several encounter rewards takes one row per reward, so each keeps its own slot.
inline int append_quest_rows(Batch &b, const QuestInput &q, const Report &r, int index) {
  int written = 0;
  if (q.rewards == ReadState::READ && q.list) {
    for (size_t i = 0; i < q.count && i < static_cast<size_t>(kMaxRewardsPerQuest); ++i) {
      if (!q.list[i].is_encounter) continue;
      const Reward w = reward_of(q.list[i], static_cast<int>(i) + 1);
      if (!append_quest(b, q, w, r, index)) return written;
      ++written;
    }
  }
  if (written == 0) {
    // No readable encounter reward: one row stating "no encounter reward", or "unreadable".
    Reward w;
    w.kind = r.unreadable ? K_UNKNOWN_ENCOUNTER : K_NO_ENCOUNTER;
    w.slot = 0;
    if (append_quest(b, q, w, r, index)) ++written;
  }
  return written;
}

// ---- accumulated (limbo) encounters ------------------------------------------------------------
// A waiting quest encounter is shown only with its own quest id and, when the game listed one, its
// species. Selection in the dialog is by that id, never by list position.
struct LimboInput {
  const char *quest_id = nullptr;
  const char *encounter_type = nullptr;  // EncounterType literal name, to tell ChallengeQuest apart
  bool has_pokemon = false;
  int species = 0;
};

struct Limbo {
  std::string id;  // empty when the game gave no usable id: such an entry is not offered for action
  std::string name;  // the game's own localized name, empty when it did not answer
  int species = 0;
  bool field_research = false;
  bool listed = true;
};

inline Limbo limbo_of(const LimboInput &in) {
  Limbo l;
  if (in.quest_id && *in.quest_id) {
    std::string id(in.quest_id);
    bool ok = !id.empty() && id.size() <= kMaxQuestId;
    for (char c : id) if (!printable(c)) ok = false;
    if (ok) l.id = id;
  }
  l.field_research = in.encounter_type && std::strcmp(in.encounter_type, "ChallengeQuest") == 0;
  if (in.has_pokemon && in.species >= 1 && in.species <= kMaxSpecies) l.species = in.species;
  if (l.id.empty()) l.listed = false;  // no stable identity: shown as count only, never selectable
  return l;
}

inline bool append_limbo(Batch &b, const Limbo &l) {
  if (!b.out || b.full()) { b.truncated = true; return false; }
  char scratch[kMaxRowBytes];
  Batch t(scratch, sizeof(scratch), 1);
  put_lit(t, "{\"k\":\"limbo\",\"id\":");
  put_json(t, l.id.c_str(), kMaxQuestId);
  put_lit(t, ",\"species\":");
  put_int(t, l.species);
  put_lit(t, ",\"n\":");
  put_json(t, l.name.c_str(), kMaxName);     // a limbo row carries a name, not a task text
  put_lit(t, ",\"field\":");
  put_lit(t, l.field_research ? "true" : "false");
  put_lit(t, "}");
  if (t.truncated || b.len + t.len + 2 > b.cap) { b.truncated = true; return false; }
  if (b.count) put_lit(b, ",");
  put(b, t.out, t.len);
  ++b.count;
  return true;
}

// ---- frame --------------------------------------------------------------------------------------
// {"v":2,"session":string,"at":number,"rows":[...],"truncated":bool}. The caller provides both batches.
// they already own; this only wraps them so the Java reader has one versioned object.
inline std::string frame(const char *quest_rows, size_t quest_bytes, const char *limbo_rows, size_t limbo_bytes,
                         bool truncated, const std::string &session="0123456789abcdef", uint64_t at=1) {
  std::string out = "{\"v\":2,\"session\":\""+session+"\",\"at\":"+std::to_string(at)+",\"rows\":[";
  if (quest_rows && quest_bytes) out.append(quest_rows, quest_bytes);
  if (quest_rows && quest_bytes && limbo_rows && limbo_bytes) out += ',';
  if (limbo_rows && limbo_bytes) out.append(limbo_rows, limbo_bytes);
  out += "],\"truncated\":";
  out += truncated ? "true" : "false";
  out += "}";
  return out;
}
}  // namespace pgs_quest_preview
