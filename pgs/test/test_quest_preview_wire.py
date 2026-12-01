"""Cross-language check of the Quest Preview frame (native writer -> Java reader).

The native fixture ``quest_preview_policy_test.cpp`` prints the exact bytes its writer produces. The
Java reader (``QuestPreviewData.row``) consumes an already parsed object and reads a fixed set of member
names. This suite parses that same output with Python and asserts the contract both sides must agree on:

* the frame header the Java collector requires (``v`` == 2, ``rows`` array, ``truncated`` boolean);
* every member name the Java reader asks for exists in the native row, with the type it expects;
* the bounds are identical on both sides, so neither can accept what the other refuses;
* a revealed row carries the values, an unknown row keeps ``species 0``/``state 2`` and no name;
* the Limbo entries carry their own id and are never keyed by position.

It does not run the Java code (that is ``test_quest_preview_java.py``); it pins the wire both sides
compile against, which a change to only one side would otherwise break silently.
"""
import json
import re
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

# This file lives at <root>/pgs/test/, so the project directory is two levels up.
PROJECT = Path(__file__).resolve().parents[1]
ROOT = PROJECT.parent
NATIVE = PROJECT / "native"
JAVA_MODEL = PROJECT / "src/dev/pgs/QuestPreviewData.java"
JAVA_COLLECTOR = PROJECT / "src/dev/pgs/QuestPreviewCollector.java"
POLICY = NATIVE / "quest_preview_policy.h"


def java_members(source, pattern):
    """Member names read through ``values.get("x")`` or ``opt("x")`` in a Java file."""
    return set(re.findall(pattern, source))


class QuestPreviewWireTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        compiler = shutil.which("g++") or shutil.which("clang++")
        if compiler is None:
            raise unittest.SkipTest("host C++17 compiler unavailable")
        with tempfile.TemporaryDirectory(prefix="pgs-quest-wire-") as work:
            binary = Path(work) / "fixture"
            built = subprocess.run(
                [compiler, "-std=c++17", "-O0", "-o", str(binary), str(NATIVE / "quest_preview_policy_test.cpp")],
                capture_output=True, text=True, timeout=180)
            if built.returncode != 0:
                raise AssertionError(built.stdout + built.stderr)
            ran = subprocess.run([str(binary)], capture_output=True, text=True, timeout=120)
            if ran.returncode != 0:
                raise AssertionError(ran.stdout + ran.stderr)
        lines = [line for line in ran.stdout.splitlines() if line.startswith("SAMPLE ")]
        if len(lines) != 1:
            raise AssertionError("the fixture must print exactly one SAMPLE frame")
        cls.frame = json.loads(lines[0][len("SAMPLE "):])
        cls.raw = lines[0][len("SAMPLE "):]
        cls.model = JAVA_MODEL.read_text(encoding="utf-8")
        cls.collector = JAVA_COLLECTOR.read_text(encoding="utf-8")
        cls.policy = POLICY.read_text(encoding="utf-8")

    def test_frame_header_matches_the_java_reader(self):
        self.assertEqual(self.frame.get("v"), 2, "the collector refuses any other version")
        self.assertRegex(self.frame["session"],r"^[0-9a-f]{16}$")
        self.assertGreater(self.frame["at"],0)
        self.assertIsInstance(self.frame.get("rows"), list)
        self.assertIsInstance(self.frame.get("truncated"), bool)
        self.assertLessEqual(len(self.raw.encode("utf-8")), 16384, "the frame must fit the Java bound")

    def test_every_member_the_java_reader_asks_for_exists(self):
        asks = java_members(self.model, r'values\.get\("([a-z]+)"\)')
        self.assertTrue(asks, "the model must read named members")
        # The model reads the frame kind first and then only that kind's members, so each row must carry
        # every name the reader may ask for once it has seen its own kind.
        shared = {"k"}
        quest = shared | {"id", "slot", "species", "form", "gender", "shiny", "ivs", "cp", "ready", "state", "n", "d"}
        limbo = shared | {"id", "species", "n", "field"}
        for row in self.frame["rows"]:
            expected = limbo if row["k"] == "limbo" else quest
            missing = (asks & expected) - set(row)
            self.assertFalse(missing, f"{row['k']} row is missing {sorted(missing)}")
        self.assertEqual(asks, quest | limbo, "the reader asks for exactly the members the writer emits")
        # The collector itself reads the frame header and the truncation flag.
        self.assertIn('optJSONArray("rows")', self.collector)
        self.assertIn('optInt("v", 0)', self.collector)
        self.assertIn('optBoolean("truncated"', self.collector)

    def test_bounds_are_the_same_on_both_sides(self):
        java = {name: int(value) for name, value in re.findall(r'MAX_([A-Z_]+) = (\d+)', self.model)}
        cpp = {name: int(value) for name, value in re.findall(r'kMax([A-Za-z]+) = (\d+)', self.policy)}
        self.assertEqual(java["SPECIES"], cpp["Species"], "sprite range")
        self.assertEqual(java["FRAME"], cpp["FrameBytes"], "frame byte budget")
        self.assertEqual(java["QUEST_ROWS"], cpp["Rows"], "quest rows per frame")
        self.assertEqual(java["LIMBO_ROWS"], cpp["LimboRows"], "limbo rows per frame")
        self.assertEqual(java["ROWS"], cpp["Rows"] + cpp["LimboRows"],
                         "the Java total is the native sum, so neither side accepts more than the other")

    def test_revealed_and_unknown_rows(self):
        quests = [row for row in self.frame["rows"] if row["k"] == "quest"]
        self.assertEqual(len(quests), 2)
        revealed, unknown = quests
        self.assertEqual(revealed["id"], "q:QID-WIRE", "identity is the quest id")
        self.assertEqual(revealed["state"], 1)
        self.assertEqual(revealed["species"], 25)
        self.assertEqual(revealed["n"], "Pikachu")
        self.assertEqual(revealed["ivs"], [15, 14, 13])
        self.assertEqual(revealed["cp"], 812)
        self.assertIn(revealed["shiny"], (0, 1))
        self.assertTrue(revealed["ready"])
        # An unknown reward keeps the question mark: no species, no name, no invented extras.
        self.assertEqual(unknown["state"], 2)
        self.assertEqual(unknown["species"], 0)
        self.assertEqual(unknown["n"], "")
        self.assertIsNone(unknown["ivs"])
        self.assertEqual(unknown["cp"], -1)
        self.assertEqual(unknown["shiny"], -1)

    def test_limbo_entries_are_keyed_by_their_own_id(self):
        limbo = [row for row in self.frame["rows"] if row["k"] == "limbo"]
        self.assertEqual(len(limbo), 2)
        self.assertEqual(limbo[0]["id"], "QID-LIMBO")
        self.assertEqual(limbo[0]["n"], "Pidgey")
        self.assertTrue(limbo[0]["field"])
        self.assertEqual(limbo[1]["id"], "", "an entry without an id is counted, never selectable")
        self.assertNotIn("slot", limbo[0], "a Limbo row is never addressed by position")

    def test_limbo_r5_wire_contract(self):
        research_policy = (NATIVE / "research_policy.h").read_text(encoding="utf-8")
        self.assertIn('"R5|"', self.model)
        self.assertIn('"R5|"', research_policy)
        cpp_id_bytes = int(re.search(r"kMaxLimboIdBytes\s*=\s*(\d+)", research_policy).group(1))
        cpp_window_ms = int(re.search(r"kLimboRequestWindowMs\s*=\s*(\d+)", research_policy).group(1))
        java_id_bytes = int(re.search(r"MAX_LIMBO_ID_BYTES\s*=\s*(\d+)", self.model).group(1))
        java_window_ms = int(
            re.search(r"LIMBO_REQUEST_WINDOW_MS\s*=\s*([\d_]+)L", self.model).group(1).replace("_", "")
        )
        self.assertEqual(cpp_id_bytes, java_id_bytes)
        self.assertEqual(cpp_window_ms, java_window_ms)
        self.assertEqual(cpp_window_ms, 10000)


if __name__ == "__main__":
    unittest.main()
