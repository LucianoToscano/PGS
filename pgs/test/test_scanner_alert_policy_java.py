"""Host-side classification and bounded notification receipt checks."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from test_control_java import java_tools
ROOT = Path(__file__).resolve().parents[1]

class ScannerAlertPolicyTests(unittest.TestCase):
    def test_alert_classification(self):
        compiler, runtime = java_tools()
        with tempfile.TemporaryDirectory(prefix="pgs-scanner-alert-") as work:
            sources = [ROOT / "src/dev/pgs/PokemonCategories.java", ROOT / "src/dev/pgs/ScannerAlertPolicy.java",
                       ROOT / "test/ScannerAlertPolicyTest.java"]
            result = subprocess.run([str(compiler), "-encoding", "UTF-8", "-d", work, *map(str, sources)], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            result = subprocess.run([str(runtime), "-cp", work, "dev.pgs.ScannerAlertPolicyTest"], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
