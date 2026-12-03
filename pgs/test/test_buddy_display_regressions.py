"""Source wiring checks; actual HUD gestures and account switching still need Android acceptance."""
from pathlib import Path
import unittest

SRC = Path(__file__).resolve().parents[1] / "src/dev/pgs"


class BuddyDisplayRegressionTests(unittest.TestCase):
    def test_disabled_engine_never_displays_old_metrics(self):
        source = (SRC / "BuddyEmotionSettings.java").read_text(encoding="utf-8")
        self.assertIn("if(account.isEmpty()||!AccountProfiles.matchesAutomationIdentity(account))return", source)
        self.assertIn("return preferences.enabled()?snapshot.text", source)
        self.assertIn("if(preferences.enabled())snapshot=new", source)
        self.assertIn('if("Enabled".equals(key))snapshot=new', source)
        self.assertIn("return preferences.enabled()&&preferences.overlay()", source)

    def test_overlay_preference_and_viewport(self):
        source = (SRC / "BuddyEmotionSettings.java").read_text(encoding="utf-8")
        self.assertNotIn("priority,reserve,gifts,overlay,explanation", source)
        pad = (SRC / "Pad.java").read_text(encoding="utf-8")
        self.assertIn("if(buddyEmotionDrag!=null)buddyEmotionDrag.refreshBounds()", pad)
        self.assertIn("buddyEmotionStatus.setContentDescription(label)", pad)
