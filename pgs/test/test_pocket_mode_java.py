"""Host-JVM regression for the isolated pocket-mode policy; no Android dependencies."""
import pathlib
import shutil
import subprocess
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]

class PocketModeTest(unittest.TestCase):
    def test_policy(self):
        javac, java = shutil.which("javac"), shutil.which("java")
        if not javac or not java:
            self.skipTest("JDK unavailable")
        with tempfile.TemporaryDirectory() as output:
            result = subprocess.run([javac, "-encoding", "UTF-8", "-d", output,
                str(ROOT / "src/dev/pgs/PocketModePolicy.java"),
                str(ROOT / "test/PocketModePolicyTest.java")],
                capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            result = subprocess.run([java, "-cp", output, "dev.pgs.PocketModePolicyTest"],
                capture_output=True, text=True, timeout=15)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
