"""Offline source-contract checks for the temporary external client; no real HTTP."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src/dev/pgs"

class LiveShareClientPolicy(unittest.TestCase):
    def test_default_and_notice(self):
        s = (SRC / "LiveShare.java").read_text(encoding="utf-8")
        self.assertIn('getBoolean("enabled", true)', s)
        self.assertIn('noticed = p.getBoolean("noticed", false);', s)
        self.assertIn('if (!enabled || !noticed || stoppedByServer || !spoofing()) return false;', s)
        self.assertIn('if (!"bye".equals(e.optString("type")) && (!enabled || !noticed || stoppedByServer || !spoofing())) return;', s)
        self.assertIn('Control.liveShareReady()', s)
        self.assertIn('setInstanceFollowRedirects(false)', s)
    def test_game_only_fields_and_private_preferences(self):
        s = (SRC / "LiveShare.java").read_text(encoding="utf-8")
        self.assertIn('getSharedPreferences(PREFS, Context.MODE_PRIVATE)', s)
        self.assertIn('validCoordinates(playerLat, playerLon)', s)
        self.assertIn('if ("research".equals(kind) || "gbl".equals(kind))', s)
        for disallowed in ['getLastKnownLocation(', 'LocationManager', 'getDeviceId(', 'ANDROID_ID', 'getTrainerName(', 'getAccountName(']:
            self.assertNotIn(disallowed, s)
        self.assertIn('queue.clear()', s)
        self.assertIn('request("DELETE", "/v1/me", auth[1], null)', s)
        c = (SRC / "Control.java").read_text(encoding="utf-8")
        self.assertIn('return !preview && hostLive() && active();', c)
        self.assertIn('if("catch-record".equals(kind)){LiveShare.recordCatchJson(detail);return;}', c)
if __name__ == "__main__":
    unittest.main()
