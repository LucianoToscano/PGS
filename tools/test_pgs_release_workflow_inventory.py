"""Archived workflows must not run obsolete version-specific build/publish jobs."""
from pathlib import Path
import re
import unittest

WORKFLOWS = Path(__file__).resolve().parents[1] / '.github/workflows'


class ReleaseWorkflowInventoryTests(unittest.TestCase):
    def test_version_specific_recipes_are_inert(self):
        recipes = sorted(WORKFLOWS.glob('pgs-v0.0.*.yml'))
        self.assertGreaterEqual(len(recipes), 8)
        for recipe in recipes:
            with self.subTest(recipe=recipe.name):
                source = recipe.read_text(encoding='utf-8')
                self.assertTrue(source.startswith('name: ARCHIVED - '))
                trigger = source.split('\non:', 1)[1].split('\npermissions:', 1)[0]
                self.assertNotRegex(trigger, r'(?m)^\s+push:')
                self.assertNotRegex(trigger, r'(?m)^\s+pull_request:')
                jobs = source.split('\njobs:', 1)[1]
                job_count = len(re.findall(r'(?m)^  [a-zA-Z0-9_-]+:$', jobs))
                self.assertGreater(job_count, 0)
                self.assertEqual(jobs.count('    if: ${{ false }}'), job_count)

    def test_identity_workflow_never_packages_or_publishes(self):
        source = (WORKFLOWS / 'release.yml').read_text(encoding='utf-8')
        self.assertIn('contents: read', source)
        self.assertIn('pgs/VERSION', source)
        self.assertIn('pgs/PGS_LAST_VERSION_CODE', source)
        self.assertNotIn('contents: write', source)
        self.assertNotIn('PGS_KEYSTORE', source)
        self.assertNotIn('release_apk.py', source)
        self.assertNotIn('gh release', source)


if __name__ == '__main__':
    unittest.main()
