#include "quest_preview_policy.h"

#include <cassert>
#include <cstdio>
#include <cstring>
#include <string>

// Synthetic fixtures only: no account, quest id, species table or game dump is embedded. Every case
// pins one rule the reviewed preview must hold, including the cases the first text-only version
// (PR #125) could not distinguish.
using namespace pgs_quest_preview;

namespace {
RewardInput encounter(int species, ReadState state = READ) {
  RewardInput r;
  r.is_encounter = true;
  r.encounter = state;
  r.species = species;
  r.has_display = state == READ;
  return r;
}
RewardInput item() { RewardInput r; return r; }
QuestInput quest(const RewardInput *list, size_t count, ReadState state = READ, const char *id = "QID-1",
                 const char *task = "Catch 5 Pokemon") {
  QuestInput q;
  q.id = id;
  q.templ = "CHALLENGE_CATCH_EASY";
  q.task = task;
  q.rewards = state;
  q.list = list;
  q.count = count;
  q.progress = 5;
  q.target = 5;
  return q;
}
std::string rows(const Batch &b) { return std::string(b.out ? b.out : "", b.out ? b.len : 0); }
bool has(const std::string &h, const char *n) { return h.find(n) != std::string::npos; }
}  // namespace

int main() {
  // The concrete encounter getter wins over an enum value that cannot be named by this build.
  assert(is_encounter_reward(true, false));
  assert(is_encounter_reward(false, true));
  assert(!is_encounter_reward(false, false));

  // Two missions can carry the same species; only the actual reward object identifies the slot.
  {
    int bulbasaur_a=1,bulbasaur_b=1,herdier=507;
    pgs_quest_preview::UniqueRewardMatch match;
    match.observe(&bulbasaur_a,&bulbasaur_b);
    match.observe(&bulbasaur_a,&herdier);
    assert(!match.unique());
    match.observe(&bulbasaur_a,&bulbasaur_a);
    assert(match.unique());
    match.observe(&bulbasaur_a,&bulbasaur_a);
    assert(!match.unique());
    pgs_quest_preview::UniqueRewardMatch absent;
    absent.observe(nullptr,nullptr);assert(!absent.unique());
  }

  // ---- one instance, one reward ---------------------------------------------------------------
  {
    const RewardInput list[] = {item(), encounter(16)};
    const QuestInput q = quest(list, 2);
    const Report r = analyze(q);
    assert(r.kind == K_SPECIES && r.encounters == 1 && r.species_count == 1 && r.species[0] == 16 && !r.unknown);
    assert(analyze(QuestInput{}).kind == K_UNKNOWN_ENCOUNTER);  // UNREAD is not "no reward"
  }
  // ---- two identical tasks, different species ------------------------------------------------
  {
    const RewardInput a[] = {encounter(16)};
    const RewardInput b[] = {encounter(19)};
    const QuestInput q1 = quest(a, 1, READ, "QID-1", "Catch 5 Pokemon");
    const QuestInput q2 = quest(b, 1, READ, "QID-2", "Catch 5 Pokemon");
    assert(analyze(q1).species[0] == 16 && analyze(q2).species[0] == 19);
    assert(identity(q1, 0) == "q:QID-1" && identity(q2, 0) == "q:QID-2");  // identity is the quest id
    assert(identity(QuestInput{}, 7) == "t:#7");                          // and never just the text
  }
  // ---- several encounter rewards in one quest: one row per reward slot -----------------------
  {
    const RewardInput list[] = {encounter(16), item(), encounter(19)};
    const QuestInput q = quest(list, 3);
    const Report r = analyze(q);
    assert(r.encounters == 2 && r.species_count == 2 && r.mixed && r.kind == K_UNKNOWN_ENCOUNTER);
    char buf[1024];
    Batch b(buf, sizeof(buf), kMaxRows);
    assert(append_quest_rows(b, q, r, 0) == 2);  // neither reward is dropped
    assert(has(rows(b), "\"slot\":1") && has(rows(b), "\"slot\":3") && !has(rows(b), "\"slot\":2"));
  }
  // ---- unknown species keeps the question mark, even for a familiar template ---------------
  {
    const RewardInput list[] = {encounter(0, READ)};
    const QuestInput q = quest(list, 1);
    const Report r = analyze(q);
    assert(r.kind == K_UNKNOWN_ENCOUNTER && r.unknown && r.species_count == 0);
    char buf[1024];
    Batch b(buf, sizeof(buf), kMaxRows);
    assert(append_quest_rows(b, q, r, 0) == 1);
    assert(has(rows(b), "\"species\":0") && has(rows(b), "\"state\":2"));
  }
  // ---- missing optional metadata cannot erase a known encounter species --------------------
  {
    struct MissingMetadata {};
    RewardInput in = encounter(25);
    auto *missing = optional_value<MissingMetadata>([]() -> const char* { throw MissingMetadata{}; });
    assert(missing == nullptr);
    const std::string name = optional_value<MissingMetadata>([]() -> std::string { throw MissingMetadata{}; });
    assert(name.empty());
    assert(optional_value<MissingMetadata>([] { return 25; }) == 25);
    bool propagated = false;
    try { (void)optional_value<MissingMetadata>([]() -> int { throw 7; }); }
    catch (int value) { propagated = value == 7; }
    assert(propagated);
    in.name = missing;
    in.has_display = false;
    const Reward reward = reward_of(in, 1);
    assert(reward.kind == K_SPECIES && reward.species == 25 && reward.cp == -1);
    assert(analyze(quest(&in, 1)).kind == K_SPECIES);
  }
  // ---- an unreadable reward list is not an empty list --------------------------------------
  {
    const QuestInput q = quest(nullptr, 0, FAILED);
    const Report r = analyze(q);
    assert(r.kind == K_UNKNOWN_ENCOUNTER && r.unreadable && r.encounters == 0);
    const QuestInput overflow = quest(nullptr, kMaxRewardsPerQuest + 1, READ);
    assert(analyze(overflow).unreadable);
    char buf[512];
    Batch b(buf, sizeof(buf), kMaxRows);
    assert(append_quest_rows(b, q, r, 3) == 1 && has(rows(b), "\"id\":\"q:QID-1\""));
  }
  // ---- a quest without encounter rewards is reported as such (not as unknown) ---------------
  {
    const RewardInput list[] = {item(), item()};
    const Report r = analyze(quest(list, 2));
    assert(r.kind == K_NO_ENCOUNTER && !r.unknown && !r.unreadable && r.encounters == 0);
  }
  // ---- the extra fields are only copied when the game supplied them ------------------------
  {
    RewardInput in = encounter(25);
    in.form = 3; in.gender = 2; in.shiny = 1; in.attack = 15; in.defense = 12; in.stamina = 10; in.cp = 812;
    Reward w = reward_of(in, 1);
    assert(w.kind == K_SPECIES && w.form == 3 && w.gender == 2 && w.shiny == 1 && w.cp == 812);
    assert(w.attack == 15 && w.defense == 12 && w.stamina == 10);
    Reward none = reward_of(encounter(25), 1);
    assert(none.shiny == -1 && none.cp == -1 && none.attack == -1);  // no invented values
    assert(none.name == nullptr && w.name == nullptr);                // no name unless the game gave one
    RewardInput named = encounter(25);
    named.name = "Pikachu";
    assert(reward_of(named, 1).name != nullptr);
    char nb[512];
    Batch batch_named(nb, sizeof(nb), kMaxRows);
    const RewardInput named_list[] = {named};
    const QuestInput named_quest = quest(named_list, 1);
    assert(append_quest_rows(batch_named, named_quest, analyze(named_quest), 0) == 1);
    assert(has(rows(batch_named), "\"n\":\"Pikachu\""));
    RewardInput unnamed = encounter(25);
    char ub2[512];
    Batch batch_unnamed(ub2, sizeof(ub2), kMaxRows);
    const RewardInput unnamed_list[] = {unnamed};
    const QuestInput unnamed_quest = quest(unnamed_list, 1);
    append_quest_rows(batch_unnamed, unnamed_quest, analyze(unnamed_quest), 0);
    assert(has(rows(batch_unnamed), "\"n\":\"\""));  // empty: the reader falls back to its own dex name
    RewardInput half = encounter(25);
    half.attack = 15;  // one IV without the others is not a full triple
    char buf[512];
    Batch b(buf, sizeof(buf), kMaxRows);
    assert(append_quest_rows(b, quest(&half, 1), analyze(quest(&half, 1)), 0) == 1);
    assert(has(rows(b), "\"ivs\":null"));  // a partial triple is not shown as if it were complete
    RewardInput weird = encounter(25);
    weird.attack = 16; weird.defense=15; weird.stamina=15;  // 16 is outside valid IV range
    assert(reward_of(weird, 1).attack == -1);
    assert(reward_of(encounter(kMaxSpecies + 1), 1).kind == K_UNKNOWN_ENCOUNTER);
  }
  // ---- rows are whole: a row that does not fit truncates the batch instead of splitting ---
  {
    const RewardInput list[] = {encounter(16)};
    const QuestInput q = quest(list, 1);
    const Report r = analyze(q);
    char small[96];
    Batch b(small, sizeof(small), kMaxRows);
    assert(append_quest_rows(b, q, r, 0) == 0 && b.truncated && b.len == 0 && b.count == 0);
    char one[512];
    Batch limited(one, sizeof(one), 1);
    assert(append_quest_rows(limited, q, r, 0) == 1);
    assert(append_quest_rows(limited, q, r, 1) == 0 && limited.truncated && limited.count == 1);
  }
  // ---- text is bounded and escaped, and a cut never lands inside a UTF-8 character --------
  {
    const RewardInput list[] = {encounter(16)};
    std::string long_task(400, 'A');
    QuestInput q = quest(list, 1, READ, "QID-1", long_task.c_str());
    char buf[2048];
    Batch b(buf, sizeof(buf), kMaxRows);
    append_quest_rows(b, q, analyze(q), 0);
    const std::string text = rows(b);
    assert(text.size() < 2048 && has(text, "\"d\":\""));
    assert(text.find("\"d\":\"") != std::string::npos && text.size() > kMaxTaskText);
    QuestInput quote_quest = quest(list, 1, READ, "QID-1", "Catch \"5\" \\ Pokemon");
    char quoted[512];
    Batch qb(quoted, sizeof(quoted), kMaxRows);
    append_quest_rows(qb, quote_quest, analyze(quote_quest), 0);
    assert(has(rows(qb), "Catch \\\"5\\\" \\\\ Pokemon"));
    // A multi-byte character cut at the boundary is removed whole.
    QuestInput utf = quest(list, 1, READ, "QID-1", "\xC3\xA9\xC3\xA9");
    char ub[512];
    Batch batch(ub, sizeof(ub), 1);
    put_json(batch, utf.task, 3);  // room for one and a half two-byte characters
    assert(std::string(ub) == "\"\xC3\xA9\"");
    char exact[32]; Batch complete(exact,sizeof(exact),1);
    put_json(complete,utf.task,4);
    assert(std::string(exact)=="\"\xC3\xA9\xC3\xA9\"");
    char escaped[16]; Batch edge(escaped,sizeof(escaped),1);
    put_json(edge,"A\"",2);
    assert(std::string(escaped)=="\"A\"");
  }
  // ---- limbo entries need their own identity; position is never the key -------------------
  {
    Limbo a = limbo_of({"QID-1", "ChallengeQuest", true, 16});
    Limbo b = limbo_of({"QID-2", "ChallengeQuest", true, 16});
    Limbo none = limbo_of({"", "ChallengeQuest", true, 16});
    Limbo other = limbo_of({"QID-3", "WeeklyChallenge", true, 16});
    assert(a.listed && b.listed && a.species == 16 && b.species == 16 && a.id != b.id);
    assert(!none.listed && none.id.empty());  // counted, never offered for action
    assert(other.listed && !other.field_research);
    char buf[1024];
    Batch batch(buf, sizeof(buf), kMaxLimboRows);
    assert(append_limbo(batch, a) && append_limbo(batch, none));
    assert(has(rows(batch), "{\"k\":\"limbo\",\"id\":\"QID-1\",\"species\":16,\"n\":\"\",\"field\":true}"));
    assert(has(rows(batch), "{\"k\":\"limbo\",\"id\":\"\",\"species\":16,\"n\":\"\",\"field\":true}"));
    Limbo named = limbo_of({"QID-9", "ChallengeQuest", true, 25});
    named.name = "Pikachu";
    char nb[512];
    Batch named_batch(nb, sizeof(nb), kMaxLimboRows);
    assert(append_limbo(named_batch, named) && has(rows(named_batch), "\"n\":\"Pikachu\""));
    Limbo broken = limbo_of({"Q\nID", "ChallengeQuest", false, 0});
    assert(!broken.listed && broken.species == 0);
  }
  // ---- frame is one versioned object with both groups -------------------------------------
  {
    const std::string f = frame("{\"a\":1}", 7, "{\"b\":2}", 7, true);
    assert(f == "{\"v\":2,\"session\":\"0123456789abcdef\",\"at\":1,\"rows\":[{\"a\":1},{\"b\":2}],\"truncated\":true}");
    assert(frame("", 0, "", 0, false) == "{\"v\":2,\"session\":\"0123456789abcdef\",\"at\":1,\"rows\":[],\"truncated\":false}");
    assert(kMaxRows <= 64 && kMaxLimboRows <= 32 && kMaxFrameBytes == 16384 && kMaxLimboBytes <= 4096);
  }
  // ---- a full scan of the game's bound stays inside the frame budget ----------------------
  {
    char storage[kMaxQuestBytes + 1];
    Batch b(storage, sizeof(storage), kMaxRows);
    const RewardInput list[] = {encounter(16), encounter(19)};
    const QuestInput q = quest(list, 2, READ, "QID-1234567890", "Spin 3 PokeStops for the first time today");
    int written = 0;
    for (int i = 0; i < kMaxQuests; ++i) written += append_quest_rows(b, q, analyze(q), i);
    assert(written > 0 && b.len <= kMaxQuestBytes && b.count <= kMaxRows);
    assert(b.truncated);  // 200 quests do not fit, and the reader is told
  }
  // ---- sample frames for the cross-language wire check (pgs/test/test_quest_preview_wire.py) -----
  {
    const RewardInput list[] = {item(), encounter(25)};
    RewardInput named = list[1];
    named.name = "Pikachu";
    named.gender = 2;
    named.shiny = 1;
    named.attack = 15; named.defense = 14; named.stamina = 13; named.cp = 812;
    const RewardInput full[] = {item(), named};
    QuestInput q = quest(full, 2, READ, "QID-WIRE", "Catch 5 Pokemon");
    q.progress = 5; q.target = 5;
    char qb[kMaxQuestBytes];Batch quests(qb, sizeof(qb), kMaxRows);
    append_quest_rows(quests, q, analyze(q), 0);
    const RewardInput unknown_list[] = {encounter(0, READ)};
    QuestInput u = quest(unknown_list, 1, READ, "QID-UNKNOWN", "Win a raid");
    append_quest_rows(quests, u, analyze(u), 1);
    char lb[kMaxLimboBytes];Batch limbo_rows(lb, sizeof(lb), kMaxLimboRows);
    Limbo l = limbo_of({"QID-LIMBO", "ChallengeQuest", true, 16});
    l.name = "Pidgey";
    append_limbo(limbo_rows, l);
    Limbo anonymous = limbo_of({"", "ChallengeQuest", false, 0});
    append_limbo(limbo_rows, anonymous);
    const std::string f = frame(quests.out, quests.len, limbo_rows.out, limbo_rows.len,
      quests.truncated || limbo_rows.truncated);
    std::printf("SAMPLE %s\n", f.c_str());
  }
  std::puts("PASS quest preview policy: per-instance reward identity, ambiguous/unreadable rewards keep the "
            "question mark, one row per reward slot, no invented form/gender/IV/CP/shiny, whole bounded rows, "
            "UTF-8-safe text, stable limbo identity and a versioned frame");
  return 0;
}
