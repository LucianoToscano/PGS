"""Guard the compact update panel's visibility contract; Android rendering still needs a device test."""
from pathlib import Path
import unittest

SRC = Path(__file__).resolve().parents[1] / "src/dev/pgs"


class CompactUpdateCenterTests(unittest.TestCase):
    def test_preferences_collapsed_but_release_action_not_hidden(self):
        source = (SRC / "SettingsPanel.java").read_text(encoding="utf-8")
        body = source.split("private void buildUpdateRow(){", 1)[1].split("private void refreshUpdate(){", 1)[0]
        self.assertIn('section(home,"Update center",false)', body)
        self.assertIn('switchRow(center,"Check for updates on startup")', body)
        self.assertIn('switchRow(center,"Automatic update checks")', body)
        self.assertIn("home.addView(updateRow,params)", body)
        self.assertIn("center.addView(updateCheckRow,checkParams)", body)
        self.assertIn("Updater.checkNow(activity)", body)
        self.assertIn("Updater.tap(activity)", body)
        self.assertIn("Updater.checkSummary(activity)", source)

    def test_diagnostics_preserve_last_check_and_distinct_result(self):
        source = (SRC / "Updater.java").read_text(encoding="utf-8")
        self.assertIn("static String checkSummary(Context context)", source)
        detail = source.split("static String checkDetail(Context context)", 1)[1].split("static void check(Context context)", 1)[0]
        self.assertIn('Last check: %1$s', detail)
        self.assertIn("checkResult != lastCheckResult", detail)
        self.assertIn('Last result: %1$s', detail)
        self.assertIn('Next check (estimated): %1$s', detail)
        self.assertIn("checks.manualWait(now)", detail)


if __name__ == "__main__":
    unittest.main()
