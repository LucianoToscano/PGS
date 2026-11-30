"""Host JVM checks for local backup input and read-only inventory review."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from test_control_java import java_tools

ROOT=Path(__file__).resolve().parents[1]

class BackupInventorySafetyTests(unittest.TestCase):
    def test_pure_java(self):
        compiler,runtime=java_tools()
        with tempfile.TemporaryDirectory(prefix="pgs-backup-inventory-") as work:
            paths=[ROOT/"src/dev/pgs/BackupInput.java",ROOT/"src/dev/pgs/ItemRulePreview.java",ROOT/"test/BackupInventorySafetyTest.java"]
            result=subprocess.run([str(compiler),"-encoding","UTF-8","-d",work,*map(str,paths)],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            result=subprocess.run([str(runtime),"-cp",work,"dev.pgs.BackupInventorySafetyTest"],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
    def test_wiring(self):
        backup=(ROOT/"src/dev/pgs/SettingsBackup.java").read_text(encoding="utf-8")
        panel=(ROOT/"src/dev/pgs/SettingsPanel.java").read_text(encoding="utf-8")
        self.assertIn("BackupInput.readJson(in,LIMIT)",backup)
        self.assertNotIn("e.getMessage()",backup)
        self.assertIn("new java.util.TreeMap<>(limits)",panel)
        self.assertIn("new java.util.HashSet<>(selected)",panel)
        self.assertIn("!originalProfile.equals(AccountProfiles.currentId())",panel)
        self.assertIn("!originalRules.equals(Control.itemRules())",panel)
        self.assertIn("if(!active){apply.run();return;}",panel)
        self.assertIn('setPositiveButton(I18n.t("Save & apply"),(review,which)->apply.run())',panel)
