"""Independent type-chart regression and compiled native host fixture.

Reference: https://pokemondb.net/go/type ; rules also cross-checked against
PGBR PR #290 (3546da644418a29bd2d2031c43fe04e525ea2756).
Tests only the PGS native table; no Java PvP selector or live Android implied.
"""
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import unittest

NATIVE = Path(__file__).resolve().parents[1] / 'native'
TYPES = 'normal fighting flying poison ground rock bug ghost steel fire water grass electric psychic ice dragon dark fairy'.split()
STRONG = (
    '', 'normal rock steel ice dark', 'fighting bug grass', 'grass fairy',
    'poison rock steel fire electric', 'flying bug fire ice', 'grass psychic dark',
    'ghost psychic', 'rock ice fairy', 'bug steel grass ice', 'ground rock fire',
    'ground rock water', 'flying water', 'fighting poison', 'flying ground grass dragon',
    'dragon', 'ghost psychic', 'fighting dragon dark',
)
WEAK = (
    'rock steel', 'flying poison bug psychic fairy', 'rock steel electric',
    'poison ground rock ghost', 'bug grass', 'fighting ground steel',
    'fighting flying poison ghost steel fire fairy', 'dark', 'steel fire water electric',
    'rock fire water dragon', 'water grass dragon', 'flying poison bug steel fire grass dragon',
    'grass electric dragon', 'steel psychic', 'steel fire water ice', 'steel',
    'fighting dark fairy', 'poison steel fire',
)
IMMUNE = (
    'ghost', 'ghost', '', 'steel', 'flying', '', '', 'normal', '', '', '', '',
    'ground', 'dark', '', 'fairy', '', '',
)


class BattleCounterNativeTests(unittest.TestCase):
    def test_all_324_type_relationships(self):
        text = (NATIVE / 'battle_counter.h').read_text(encoding='utf-8')
        match = re.search(r'kChart\[kTypeCount\]\[kTypeCount\] = \{(.*?)\n\};', text, re.S)
        self.assertIsNotNone(match)
        rows = [[int(v) for v in re.findall(r'-?\d+', row)]
                for row in re.findall(r'\{([^{}]+)\}', match.group(1))]
        self.assertEqual(len(rows), 18)
        for a, attacker in enumerate(TYPES):
            self.assertEqual(len(rows[a]), 18, attacker)
            for d, defender in enumerate(TYPES):
                expected = (-2 if defender in IMMUNE[a].split() else
                            -1 if defender in WEAK[a].split() else
                            1 if defender in STRONG[a].split() else 0)
                with self.subTest(attacker=attacker, defender=defender):
                    self.assertEqual(rows[a][d], expected)

    @unittest.skipUnless(sys.platform.startswith('linux'), 'Linux host fixture required')
    def test_compiled_production_counter(self):
        compiler = shutil.which('g++') or shutil.which('clang++')
        if not compiler:
            self.skipTest('C++17 compiler required')
        with tempfile.TemporaryDirectory(prefix='pgs-battle-counter-') as folder:
            executable = Path(folder) / 'battle-counter'
            built = subprocess.run(
                [compiler, '-std=c++17', '-O2', str(NATIVE / 'battle_counter_test.cpp'),
                 '-o', str(executable)], capture_output=True, text=True, timeout=60)
            self.assertEqual(built.returncode, 0, built.stdout + built.stderr)
            result = subprocess.run([str(executable)], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn('battle_counter_test ok', result.stdout)


if __name__ == '__main__':
    unittest.main()
