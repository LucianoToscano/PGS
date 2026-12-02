"""Host-JVM regression for the local nickname formatter."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from test_control_java import java_tools
ROOT = Path(__file__).resolve().parents[1]

class NicknamePolicyTests(unittest.TestCase):
    def test_policy(self):
        compiler, runtime = java_tools()
        with tempfile.TemporaryDirectory(prefix="pgs-nickname-") as work:
            sources = [ROOT / "src/dev/pgs/NicknamePolicy.java", ROOT / "test/NicknamePolicyTest.java"]
            result = subprocess.run([str(compiler), "-encoding", "UTF-8", "-d", work, *map(str, sources)], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            result = subprocess.run([str(runtime), "-cp", work, "dev.pgs.NicknamePolicyTest"], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
