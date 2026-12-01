#include "quest_preview_policy.h"

#include <cassert>
#include <cstdio>

// Pins the rule the card hook depends on: a card may only be labelled when the reader could prove one
// species for that exact quest instance. Uses the reader's own analysis, with synthetic inputs.
using namespace pgs_quest_preview;

namespace {
RewardInput encounter(int species, ReadState state = READ) {
  RewardInput r;
  r.is_encounter = true;
  r.encounter = state;
  r.species = species;
  return r;
}
QuestInput quest(std::initializer_list<RewardInput> rewards) {
  static RewardInput storage[8];
  QuestInput q;
  size_t i = 0;
  for (const RewardInput &r : rewards) storage[i++] = r;
  q.rewards = ReadState::READ;
  q.list = storage;
  q.count = i;
  q.target = 1;
  q.progress = 0;
  q.id = "q:test";
  q.templ = "t";
  q.task = "d";
  return q;
}
// The card hook draws only when this holds: exactly one species, read, in range.
bool drawable(const Report &r) {
  return r.kind == K_SPECIES && r.species_count == 1 && r.species[0] >= 1 && r.species[0] <= kMaxSpecies;
}
}  // namespace

int main() {
  // One readable encounter: the card shows that species.
  assert(drawable(analyze(quest({encounter(147)}))));

  // An unreadable encounter keeps the game's "?" — the reader never falls back to a template.
  assert(!drawable(analyze(quest({encounter(0, ReadState::FAILED)}))));

  // A reward that is not an encounter at all withdraws any previous species.
  {
    RewardInput other;
    other.is_encounter = false;
    assert(!drawable(analyze(quest({other}))));
  }

  // Two different species are ambiguous: nothing is drawn rather than one being picked.
  assert(!drawable(analyze(quest({encounter(147), encounter(148)}))));

  // The same species twice is not ambiguous.
  assert(drawable(analyze(quest({encounter(147), encounter(147)}))));

  // A species outside the bundled sprite range is not drawable.
  assert(!drawable(analyze(quest({encounter(kMaxSpecies + 1)}))));

  // An unreadable reward list proves nothing, so the card is left alone.
  {
    QuestInput q = quest({encounter(147)});
    q.rewards = ReadState::FAILED;
    q.list = nullptr;
    q.count = 0;
    assert(!drawable(analyze(q)));
  }

  std::puts("quest_card: species gate holds");
  return 0;
}
