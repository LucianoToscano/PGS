"""Keep the site's published release link and bilingual notes aligned."""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]


class WebsiteReleaseTests(unittest.TestCase):
    def test_current_notes_link_matches_published_ledger(self):
        tag = 'v' + (ROOT / 'pgs/VERSION').read_text(encoding='utf-8').strip().removeprefix('v')
        self.assertRegex(tag, r'^v\d+\.\d+\.\d+$')
        en = (ROOT / 'website/src/content.en.js').read_text(encoding='utf-8')
        pt = (ROOT / 'website/src/content.pt-BR.js').read_text(encoding='utf-8')
        match = re.search(r"releasesCurrent:\s*'https://github\.com/LucianoToscano/PGS/releases/tag/(v\d+\.\d+\.\d+)'", en)
        self.assertIsNotNone(match)
        self.assertEqual(match.group(1), tag)
        self.assertIn('export const links = en.links;', pt)
        for path in ('docs/releases', 'docs/pt-BR/releases'):
            self.assertTrue((ROOT / path / (tag + '.md')).is_file(), path)
        readme = (ROOT / 'website/README.md').read_text(encoding='utf-8')
        self.assertNotRegex(readme, r'release notes link is pinned to v\d+\.\d+\.\d+')


if __name__ == '__main__':
    unittest.main()
