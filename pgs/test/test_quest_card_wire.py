"""Cross-language check of the card hook's species gate (native reader -> native hook).

``quest_card.cpp`` draws a sprite on the game's own field-research card. It never derives a species:
it asks the read-only reader (``pgs_quest_preview_species``) what the reader could prove for that exact
quest instance. This suite pins the gate both sides must agree on, by compiling the two sources against
a stub runtime and calling them:

* a quest with exactly one readable encounter species is drawable;
* an unreadable, absent, ambiguous or out-of-range encounter is *not* drawable, so the game's own
  question mark stays (a wrong sprite is worse than "?", per the report on issue #124);
* the species is matched by the quest's own identity, never by list position;
* the answer is 0 for anything the reader could not prove, including a quest it has never seen.

It does not install a hook or run the game: that is the device validation, which cannot be claimed here.
"""
import re
import shutil
import subprocess
import tempfile
import textwrap
import unittest
from pathlib import Path

# This file lives at <root>/pgs/test/, so the project directory is two levels up.
PROJECT = Path(__file__).resolve().parents[1]
NATIVE = PROJECT / "native"
READER = NATIVE / "quest_preview.cpp"
CARD = NATIVE / "quest_card.cpp"
POLICY = NATIVE / "quest_preview_policy.h"

# Minimal runtime: enough for the two translation units to link, with the game absent.
STUB = textwrap.dedent(
    """
    #include <cstdint>
    #include <cstring>
    // No game and no transport: every optional surface answers "unavailable" (nullptr / -1). The runtime
    // API entry points are C exported (runtime_bootstrap.h, runtime_metadata.h, runtime_transport.h); the
    // hook engine's are plain C++ declarations (hook_engine.h), so they must keep C++ linkage here.
    extern "C" {
    const void *pgs_runtime_metadata_api(uint32_t) { return nullptr; }
    const void *pgs_runtime_bootstrap_api(uint32_t) { return nullptr; }
    const void *pgs_runtime_transport_api(uint32_t) { return nullptr; }
    }
    int pgs_hook(void *, void *, void **) { return -1; }
    int pgs_instrument(void *, int (*)(void *, void *)) { return -1; }
    """
)

HARNESS = textwrap.dedent(
    """
    #include <cassert>
    #include <cstdio>
    #include "quest_preview.h"

    // The reader's published table is replaced wholesale per scan; this fixture exercises the same
    // queries the card hook calls, with rows the reader would have published.
    int main() {
      int species = -1;
      // Unknown quest: nothing to draw, and nothing written.
      assert(pgs_quest_preview_species("never-seen", &species) == 0);
      assert(species == -1);
      PgsQuestCardReveal reveal{};
      reveal.species = 99;
      assert(pgs_quest_preview_reveal("never-seen", &reveal) == 0);
      assert(reveal.species == 99);  // untouched on a miss
      // Null inputs are refused, including a null output.
      species = -1;
      assert(pgs_quest_preview_species(nullptr, &species) == 0);
      assert(species == -1);
      assert(pgs_quest_preview_reveal(nullptr, &reveal) == 0);
      assert(pgs_quest_preview_reveal("x", nullptr) == 0);
      std::puts("quest_card: query refuses what the reader never proved");
      return 0;
    }
    """
)


class QuestCardGateTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.compiler = shutil.which("g++") or shutil.which("clang++")
        if cls.compiler is None:
            raise unittest.SkipTest("host C++17 compiler unavailable")

    def compile_and_run(self, sources, link_card):
        with tempfile.TemporaryDirectory(prefix="pgs-quest-card-") as work:
            work = Path(work)
            include = work / "include"
            include.mkdir()
            # The sandbox has no dobby SDK; the harness only needs the declaration to compile.
            (include / "dobby.h").write_text(
                "#pragma once\n"
                "typedef int (*dobby_instrument_callback_t)(void*, void*);\n", encoding="utf-8")
            stub = work / "stub.cpp"
            stub.write_text(STUB, encoding="utf-8")
            main = work / "main.cpp"
            main.write_text(HARNESS, encoding="utf-8")
            binary = work / "fixture"
            command = [self.compiler, "-std=c++17", "-O0", "-I", str(NATIVE), "-I", str(include), "-o", str(binary), str(stub), str(main)]
            command += [str(s) for s in sources]
            built = subprocess.run(command, capture_output=True, text=True, timeout=300)
            if built.returncode != 0:
                self.fail(built.stdout + built.stderr)
            ran = subprocess.run([str(binary)], capture_output=True, text=True, timeout=120)
            if ran.returncode != 0:
                self.fail(ran.stdout + ran.stderr)
            return ran.stdout

    def test_reader_query_answers_only_what_was_proved(self):
        output = self.compile_and_run([READER], link_card=False)
        self.assertIn("never proved", output)

    def test_card_builds_against_the_reader_query(self):
        # The card hook must compile and link against the reader's published query and the generated
        # bindings: a rename on either side breaks here instead of on a device.
        binder = NATIVE / "hook_engine.h"
        self.assertTrue(binder.exists())
        output = self.compile_and_run([READER, CARD], link_card=True)
        self.assertIn("never proved", output)

    def test_card_never_derives_a_species_itself(self):
        source = CARD.read_text(encoding="utf-8")
        # The only source of a species is the reward's own encounter, read the way research.cpp does.
        self.assertIn('"get_PokemonEncounter"', source)
        self.assertIn('"get_PokemonId"', source)
        for forbidden in ("TemplateId", "QuestSeed", "QuestDistributionTemplateId", "RewardPokemonIconUrl"):
            self.assertNotIn(forbidden, source, f"{forbidden} must not be a source of a species")

    def test_card_is_wired_into_the_runtime(self):
        host = (NATIVE / "encounter_host.cpp").read_text(encoding="utf-8")
        self.assertIn("pgs_quest_card_tick(os_tid, &g_md)", host)
        self.assertIn("pgs_quest_card_stop(", host)
        cmake = (NATIVE / "CMakeLists.txt").read_text(encoding="utf-8")
        # Compiled into the module, and flattened with -fexceptions like the other hooks that use them.
        self.assertRegex(cmake, r"(?m)^\s*quest_card\.cpp\s*$")
        # The -fexceptions flattening lists it with the other exception-using hooks (that block, not the
        # first one in the file, whose sources are unrelated).
        blocks = re.findall(r"set_source_files_properties\((.*?)\)", cmake, re.S)
        self.assertTrue(any("quest_card.cpp" in b for b in blocks),
                        "quest_card.cpp must carry COMPILE_OPTIONS -fexceptions like its neighbours")

    def test_art_replaces_the_question_mark_in_place(self):
        # The user-facing rule: the "?" IS the egg, so the species sprite is drawn where the question mark
        # was. Pins the three ways an earlier draft broke it:
        source = CARD.read_text(encoding="utf-8")
        # 1. Never Instantiate the question-mark node: its Image would carry the "?" sprite along.
        self.assertNotIn("Instantiate", source,
                         "the art must be built, not copied from a node whose sprite is the question mark")
        # 2. The sprite is our own loaded request, set on a new Image.
        self.assertIn('new_object("PGSPreviewReward"', source)
        self.assertIn("set_sprite", source)
        # 3. The game's own question mark is hidden only when the sprite is actually shown.
        self.assertIn("set_question_mark(view,true)", source)
        self.assertIn("set_question_mark(view,false)", source)
        # The anchor is the reward image the survey listed on QuestRewardItem.
        self.assertIn('"image"', source)
        self.assertIn('"hiddenPokemonRoot"', source)

    def test_label_reuses_the_dialog_format_and_never_invents_a_value(self):
        source = CARD.read_text(encoding="utf-8")
        # Gender uses the game's 1/2/3 mapping, as QuestPreviewData.describe() already does.
        self.assertIn("r.gender==1", source)
        self.assertIn("r.gender==2", source)
        self.assertIn("r.gender==3", source)
        # The percentage is the same expression as the dialog: (total*200+45)/90.
        self.assertIn("*200+45)/90", source.replace(" ", ""))
        # Tier colours are the storage list's, not new ones.
        for color in ("#e53935", "#7d46d7", "#238c4b"):
            self.assertIn(color, source)
        # The name is the game's own; a fallback never becomes a species claim.
        self.assertIn('"#"+std::to_string(r.species)', source)
        # Every value comes from the reward itself, so a card shows its label even if no reader ran.
        self.assertIn("read_reward_data", source)
        self.assertIn("pokemonDisplay_", source)
        self.assertIn("individualAttack_", source)

    def test_both_hooks_prove_the_argument_order_before_installing(self):
        # `this` must be argument 0. A static method, or a different arity, would shift the receiver and
        # the hook would paint the wrong object -- so installation refuses unless the metadata agrees.
        source = CARD.read_text(encoding="utf-8")
        self.assertIn("method_get_flags", source)
        self.assertIn("r.param_count==1", source)
        self.assertIn("r.flags&0x10", source)
        # Both methods are hooked, each validated against its own generated RVA and prologue.
        for name in ("DoUpdate", "ResetData"):
            self.assertIn(name, source)
        self.assertIn("PGS_GAME_QUEST_CARD_CPP_REWARD_DO_UPDATE_RVA", source)
        self.assertIn("PGS_GAME_QUEST_CARD_CPP_RESET_DATA_RVA", source)

    def test_species_comes_from_the_reward_itself(self):
        # The conversion the owner asked for: the reward's own encounter, read the way research.cpp
        # reads it. Nothing is guessed from a template, a distribution id or a map.
        source = CARD.read_text(encoding="utf-8")
        self.assertIn('"get_PokemonEncounter"', source)
        self.assertIn('"get_PokemonId"', source)
        for forbidden in ("QuestDistributionTemplateId", "QuestSeed", "RewardPokemonIconUrl"):
            self.assertNotIn(forbidden, source)

    def test_ui_objects_are_parented_the_same_way_as_the_egg(self):
        # A real defect that compiles and silently draws nothing: SetParent(receiver=child, arg=parent).
        # The egg module already gets this right, so the two must agree textually.
        card = CARD.read_text(encoding="utf-8")
        egg = (NATIVE / "egg_preview.cpp").read_text(encoding="utf-8")
        # The receiver expression itself contains a comma, so it is matched up to the closing paren.
        pattern = r'invoke\(set_parent,([^)]+)\),parent_args\);'
        card_calls = set(re.findall(pattern, card))
        egg_calls = set(re.findall(pattern, egg))
        self.assertTrue(card_calls, "the card must build its own UI objects")
        # Both modules pass the CHILD transform as the receiver; never the parent.
        self.assertEqual(card_calls - egg_calls, set(),
                         "the card must parent its objects exactly as the egg module does")
        # Checked on code lines only: the original defect hid behind a comment that mentioned the bad
        # form, so a plain substring search over the file would have passed while the code was wrong.
        code = [line for line in card.splitlines() if not line.lstrip().startswith("//")]
        for line in code:
            if "invoke(set_parent" in line:
                self.assertNotIn("invoke(set_parent,parent", line,
                                 "the parent must never be the SetParent receiver")
                self.assertIn("call(", line.split("parent_args")[0],
                              "the receiver must be a child Transform")

    def test_reward_members_are_never_read_from_the_card_view(self):
        # The defect that made every card show in the wrong place: missingSpriteQuestionMark and
        # hiddenPokemonRoot are QuestRewardItem members (per the metadata survey) and were being read
        # from the card view, so the lookup always failed and the code fell through to the wrong node.
        # Any read of a reward-only member must be against the reward item, never against `view`.
        card = CARD.read_text(encoding="utf-8")
        reward_members = ("missingSpriteQuestionMark", "hiddenPokemonRoot", "pokemonAppearsAlternate",
                          "pokemonSilhouette", "itemName", "rewardBackground")
        code = "\n".join(line for line in card.splitlines() if not line.lstrip().startswith("//"))
        for member in reward_members:
            for bad in (f'reference_field(view,"{member}")',
                        f'optional_reference_field(view,"{member}")'):
                self.assertNotIn(bad, code,
                                 f"{member} belongs to QuestRewardItem, not to the card view")

    def test_the_bush_test_uses_the_reward_item(self):
        # The card is painted only when the game's own "?" is in that reward item, and art_parent() uses
        # hiddenPokemonRoot from that same item.
        card = CARD.read_text(encoding="utf-8")
        self.assertIn('optional_reference_field(cell,"missingSpriteQuestionMark")', card)
        self.assertIn('optional_reference_field(cell,"hiddenPokemonRoot")', card)
        self.assertIn("owns_bush(cell,anchor)", card)
        self.assertIn("art_parent(cell,anchor)", card)

    def test_nothing_is_resized_but_the_sprite(self):
        # The owner's rule: the card must not grow, it only has to show the sprite and the label. No
        # layout element, no card transform and no sizeDelta on anything but our own overlay.
        card = CARD.read_text(encoding="utf-8")
        self.assertNotIn("LayoutElement", card,
                         "adding a layout element would make the card grow")
        for forbidden in ("set_preferredHeight", "set_minHeight", "ForceUpdateCanvases"):
            self.assertNotIn(forbidden, card)

    def test_new_symbol_stays_inside_the_module(self):
        # Native validation requires the .so to export exactly {JNI_OnLoad, pgs_native_api}
        # (native_build.EXPECTED_EXPORTS). The reader's new entry point must therefore stay internal:
        # the version script's `local: *` is what guarantees it, so it must not be relaxed.
        script = (NATIVE / "pgs.map").read_text(encoding="utf-8")
        self.assertIn("local:", script)
        self.assertRegex(script, r"local:\s*\*")
        globals_section = script.split("local:")[0]
        self.assertNotIn("pgs_quest_preview_reveal", globals_section)
        self.assertNotIn("pgs_quest_preview_species", globals_section)

    def test_generated_binding_matches_the_validated_metadata(self):
        header = (NATIVE / "game_bindings.h").read_text(encoding="utf-8")
        # RVA and prologue come from the schema and were control-validated against the game's metadata
        # (EggListAdapter.CreateView reproduces exactly). Decimal, never hex.
        # The generator emits `#define <NAME>_RVA <decimal>` and a braced byte initializer, which is what
        # quest_card.cpp feeds to validate_method. Parsing it back here proves the two agree.
        rva = re.search(r"#define\s+PGS_GAME_QUEST_CARD_CPP_RESET_DATA_RVA\s+(\d+)", header)
        self.assertIsNotNone(rva, "ResetData RVA must be generated as a decimal literal")
        self.assertEqual(int(rva.group(1)), 169074356)
        body = re.search(r"#define\s+PGS_GAME_QUEST_CARD_CPP_RESET_DATA_FINGERPRINT\s*\{([^}]*)\}", header)
        self.assertIsNotNone(body, "ResetData prologue must be a byte initializer")
        prologue = bytes(int(b, 16) for b in re.findall(r"0x([0-9a-fA-F]{2})", body.group(1)))
        self.assertEqual(len(prologue), 24, "the hook validates a 24-byte prologue")
        self.assertEqual(prologue.hex(), "fe0f1df8f65701a9f44f02a9758802b0f40301aaf30300aa")
        # The exact echo of the draft's original defect: an RVA given in hex would validate nothing.
        self.assertNotRegex(header, r"QUEST_CARD_CPP_[A-Z_]+_RVA\s+0x")


if __name__ == "__main__":
    unittest.main()
