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
    def test_own_server_exclusive_and_consent(self):
        old = (SRC / "LiveShare.java").read_text(encoding="utf-8")
        new = (SRC / "LiveShareDialog.java").read_text(encoding="utf-8")
        self.assertIn('putBoolean("ownServerSelected", true)', old)
        self.assertIn('putBoolean("enabled", false).putBoolean("noticed", true).commit()', old)
        self.assertIn('on = on && !ownSelected()', old)
        self.assertIn('if (ownSelected() && !("DELETE".equals(method) && "/v1/me".equals(path)))', old)
        self.assertIn('if (ownSelected()) { LiveShareDialog.tick(); return; }', old)
        self.assertIn('if (ownSelected()) { LiveShareDialog.recordCatchJson(json, catchClass()); return; }', old)
        self.assertIn('if(pair(activity)!=null||!LiveShare.selectOwnServer())', new)
        self.assertIn('getNoBackupFilesDir()', new)
        self.assertIn('Control.liveShareReady() && Control.engine.enabled', new)
        self.assertIn('PgsLiveShareCapture.verifiedEncounterCoordinates(', new)
        self.assertIn('PgsLiveShareCapture.build(true,p.position,true', new)
        self.assertIn('encounterClass,encLat,encLon', new)
        self.assertIn('new Pair(result.getString("secret"),ps,cs,false,false,result.optString("display_name",""))', new)
        self.assertIn('request("PATCH","/v1/me",p.secret,null,payload,200)', new)
        self.assertIn('PgsLiveShareCapture.activityOf(', new)
        self.assertIn('if(p==null||p.deleting||!p.position||!p.automatic)return;', new)
        self.assertIn('cached=stopped; loaded=true;', new)
        self.assertIn('sends.getQueue().clear()', new)
        self.assertIn('position?"/v1/me/position":"/v1/me/catches"', new)
        self.assertIn('position?"position":"catches"', new)
        self.assertIn('setInstanceFollowRedirects(false)', new)
        self.assertNotIn('faustusfoundry.com', new)
        for forbidden in ['getLastKnownLocation(', 'LocationManager', 'getDeviceId(', 'ANDROID_ID', 'getTrainerName(', 'getAccountName(']:
            self.assertNotIn(forbidden, new)

if __name__ == "__main__":
    unittest.main()
