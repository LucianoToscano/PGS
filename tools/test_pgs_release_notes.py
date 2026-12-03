from pathlib import Path
import tempfile
import unittest
from pgs_release_notes import render

class ReleaseNotesTests(unittest.TestCase):
    def test_current_notes(self):
        notes = render("v0.0.5")
        self.assertIn("Português (Brasil)", notes)
        self.assertIn("2026111608", notes)
        self.assertEqual(notes.count("# PGS v0.0.5"), 2)

    def test_v006_public_updater_validation_notes(self):
        notes = render("v0.0.6")
        self.assertEqual(notes.count("# PGS v0.0.6"), 2)
        self.assertIn("2026111609", notes)
        self.assertIn("Screenshots supplied by the owner demonstrate", notes)
        self.assertIn("aceite do responsável", notes)
        self.assertIn("No independent verification", notes)
        self.assertIn("Não se afirma verificação independente", notes)
        self.assertEqual(notes.count("- [x]"), 18)

    def test_v007_public_notes_preserve_history_and_updater_acceptance(self):
        notes = render("v0.0.7")
        self.assertEqual(notes.count("# PGS v0.0.7"), 2)
        self.assertEqual(notes.count("bc31205f45c98261bed514030332d1b2e7584b31e050515138437e0634a71b33"), 2)
        self.assertEqual(notes.count("81729bbcf976ec61800ad7d7d8f2801a4c63c346"), 2)
        self.assertIn("Updater acceptance is complete", notes)
        self.assertIn("2026111611", notes)
        self.assertEqual(notes.count("551b02f334cd000c5afddce3802f0104c90628e44d95f8bf31ae09fe3785f115"), 2)
        self.assertIn("Homologação da atualização interna concluída", notes)
        self.assertIn("Root device tests are not independently verified", notes)
        self.assertIn("PR #97", notes)

    def test_invalid_version_and_missing_translation(self):
        with self.assertRaises(ValueError):
            render("../bad")
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "docs/releases").mkdir(parents=True)
            (root / "docs/releases/v1.2.3.md").write_text("# PGS v1.2.3\n", encoding="utf-8")
            with self.assertRaises(FileNotFoundError):
                render("v1.2.3", root)

if __name__ == "__main__":
    unittest.main()
