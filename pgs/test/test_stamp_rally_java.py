"""Pure Java Stamp Rally model checks."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from test_control_java import java_tools
ROOT = Path(__file__).resolve().parents[1]
class StampRallyDataJavaTests(unittest.TestCase):
    def test_rally_model(self):
        compiler, runtime = java_tools()
        with tempfile.TemporaryDirectory(prefix="pgs-stamp-rally-") as work:
            sources = [ROOT / "src/dev/pgs/StampRallyData.java", ROOT / "src/dev/pgs/GpxCodec.java", ROOT / "src/dev/pgs/GpxRoute.java", ROOT / "test/StampRallyDataTest.java"]
            result = subprocess.run([str(compiler), "-encoding", "UTF-8", "-d", work, *map(str, sources)], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            result = subprocess.run([str(runtime), "-cp", work, "dev.pgs.StampRallyDataTest"], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
