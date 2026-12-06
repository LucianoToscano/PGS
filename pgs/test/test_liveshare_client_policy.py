"""Offline source contracts for the unified live map and privacy migration."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src/dev/pgs"

class LiveShareClientPolicy(unittest.TestCase):
    def setUp(self):
        self.old = (SRC / "LiveShare.java").read_text(encoding="utf-8")
        self.new = (SRC / "LiveShareDialog.java").read_text(encoding="utf-8")
        self.panel = (SRC / "SettingsPanel.java").read_text(encoding="utf-8")

    def test_one_menu_and_original_controls(self):
        self.assertEqual(self.panel.count('launch(live, "Live map sharing"'), 1)
        self.assertNotIn('launch(data, "LiveShare PGS"', self.panel)
        self.assertNotIn("Temporary external live map", self.panel)
        self.assertIn('LiveShareDialog.show(activity)', self.old)
        for key in ['"Share on the live map"', '"Nickname (optional)"', '"Save nickname"', '"Delete my data"']:
            self.assertIn(key, self.new)
        self.assertNotIn("X-PGS-Invite", self.new)
        self.assertNotIn("Individual invitation", self.new)

    def test_default_notice_and_saved_opt_out(self):
        self.assertIn('getBoolean("enabled", true)', self.old)
        self.assertIn('p==null?LiveShare.previousEnabled():priorAuto,false', self.new)
        self.assertIn('s.enabled&&!s.noticed&&ready()', self.new)
        self.assertIn('s.enabled&&s.noticed&&(s.position||s.catches)', self.new)
        self.assertIn('if(!authorized()||!ready()||s==null)return null;', self.new)
        self.assertIn('new JSONObject().put("version",2).put("position",s.position).put("catches",s.catches).put("encounters",s.encounters)', self.new)
        self.assertIn('request("POST","/v1/register",null,body,201)', self.new)
        self.assertIn('new Choice(on,accept||s.noticed,s.position,s.catches,s.encounters,s.name)', self.new)

    def test_encounters_explicit_opt_in_off_by_default(self):
        self.assertIn('o.optBoolean("encounters",false)', self.new)
        self.assertIn('Share wild encounters on the live map (off by default)', self.new)
        self.assertIn('p==null||p.deleting||!p.encounters', self.new)
        self.assertIn('PgsLiveShareCapture.buildEncounter(true,s.position&&p.position,true', self.new)
        self.assertIn('static void recordEncounterJson(String json) { LiveShareDialog.recordEncounterJson(json); }', self.old)
        self.assertIn('changeEncounters(a,encounters.isChecked())', self.new)
        self.assertIn('p.consentVersion<2||!p.encounters', self.new)
        self.assertIn('request("DELETE","/v1/me/encounters",p.secret,null,200)', self.new)
        self.assertIn('revoke(a,c,p,"encounters")', self.new)
        self.assertIn('PgsLiveShareCapture.formatEncounterLine(', self.new)
        control = (SRC / "Control.java").read_text(encoding="utf-8")
        self.assertIn('if("encounter-record".equals(kind)){LiveShare.recordEncounterJson(detail);return;}', control)

    def test_legacy_transport_only_explicit_delete(self):
        self.assertEqual(self.old.count("live.faustusfoundry.com"), 1)
        self.assertEqual(self.old.count("openConnection()"), 1)
        self.assertIn('setRequestMethod("DELETE")', self.old)
        self.assertNotIn('setRequestMethod("POST")', self.old)
        self.assertNotIn('faustusfoundry.com', self.new)
        self.assertIn('LiveShare.deleteLegacyData()', self.new)
        self.assertIn('setInstanceFollowRedirects(false)', self.old)
        self.assertIn('setInstanceFollowRedirects(false)', self.new)

    def test_game_only_fields_and_private_state(self):
        self.assertIn('getNoBackupFilesDir()', self.new)
        self.assertIn('Control.liveShareReady()&&Control.engine.enabled', self.new)
        self.assertIn('LiveShare.validCoordinates(lat,lon)', self.new)
        self.assertIn('PgsLiveShareCapture.build(true,s.position&&p.position,true', self.new)
        self.assertIn('PgsLiveShareCapture.verifiedEncounterCoordinates(', self.new)
        self.assertIn('PgsLiveShareCapture.activityOf(', self.new)
        self.assertIn('PgsLiveShareCapture.validAlias(value)', self.new)
        self.assertIn('PokemonSpeciesDialog.readNames(a)', self.new)
        self.assertIn('PgsLiveShareCapture.formatCatchLine(', self.new)
        self.assertIn('if((capture||encounter)&&(!s.position||!current.position)){e.remove("lat");e.remove("lon");}', self.new)
        self.assertIn('change(a,false,false)', self.new)
        self.assertIn('encounterClass,encLat,encLon', self.new)
        self.assertIn('discardQueued()', self.new)
        self.assertIn('autoPending.set(false)', self.new)
        self.assertIn('new Choice(false,false,true,true,false,s.name)', self.new)
        self.assertIn('"/v1/me/"+scope', self.new)
        self.assertIn('revoke(a,c,p,"position")', self.new)
        self.assertIn('request("DELETE","/v1/me",p.secret,null,200)', self.new)
        self.assertIn('p==null||p.deleting||!p.catches', self.new)
        for forbidden in ['getLastKnownLocation(', 'LocationManager', 'getDeviceId(', 'ANDROID_ID', 'getTrainerName(', 'getAccountName(']:
            self.assertNotIn(forbidden,self.old+self.new)
        control=(SRC / "Control.java").read_text(encoding="utf-8")
        self.assertIn('return !preview && hostLive() && active();',control)
        self.assertIn('if("catch-record".equals(kind)){LiveShare.recordCatchJson(detail);return;}',control)

if __name__ == "__main__":
    unittest.main()
