"""Pure JVM checks for the Quest Preview model (Android SDK not needed).

The existing ``test_control_java``/``test_research_preferences_java`` suites need ``javac``. This one
needs the same compiler but no Android platform jar and no ``org.json``, because the production model
``QuestPreviewData`` deliberately imports neither: it takes already parsed values. That keeps the rule
set (per-instance reveal, unknown kept, account reset, manual Limbo identity, frame bounds) runnable on
any host with a JDK, and it is the authority for those rules. Where no JDK is installed the suite skips
with a reason instead of passing silently.
"""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]  # pgs/, same base as test_research_preferences_java
SOURCES = ("src/dev/pgs/QuestPreviewData.java", "test/QuestPreviewDataTest.java")


def java_tools():
    home = None
    for name in ("javac", "java"):
        found = shutil.which(name)
        if found is None:
            return None, None
        if name == "javac":
            home = Path(found).resolve().parents[1]
    return Path(shutil.which("javac")), Path(shutil.which("java"))


class QuestPreviewDataJavaTests(unittest.TestCase):
    def test_reveal_model(self):
        compiler, runtime = java_tools()
        if compiler is None or runtime is None:
            self.skipTest("javac/java unavailable on this host; the Android CI job runs this suite")
        # -source 8: the Android build compiles the same files with source/target 8, so a newer
        # language feature would fail there and pass here. Pin it instead of discovering it in CI.
        with tempfile.TemporaryDirectory(prefix="pgs-quest-preview-") as work:
            compiled = subprocess.run(
                [str(compiler), "-encoding", "UTF-8", "-source", "8", "-target", "8", "-d", work,
                 *[str(ROOT / name) for name in SOURCES]],
                capture_output=True, text=True, timeout=120)
            self.assertEqual(compiled.returncode, 0, compiled.stdout + compiled.stderr)
            ran = subprocess.run([str(runtime), "-cp", work, "dev.pgs.QuestPreviewDataTest"],
                                 capture_output=True, text=True, timeout=60)
            self.assertEqual(ran.returncode, 0, ran.stdout + ran.stderr)
            self.assertIn("PASS quest preview data", ran.stdout)


if __name__ == "__main__":
    unittest.main()
