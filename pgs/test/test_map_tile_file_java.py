"""Exercise atomic tile cache writes without Android or network."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from test_control_java import java_tools

ROOT=Path(__file__).resolve().parents[1]

class MapTileFileTests(unittest.TestCase):
    def test_atomic_cache_java(self):
        compiler,runtime=java_tools()
        with tempfile.TemporaryDirectory(prefix="pgs-map-cache-") as work:
            files=[ROOT/"src/dev/pgs/MapTileFile.java", ROOT/"test/MapTileFileTest.java"]
            result=subprocess.run([str(compiler),"-encoding","UTF-8","-d",work,*map(str,files)],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            result=subprocess.run([str(runtime),"-cp",work,"dev.pgs.MapTileFileTest"],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
    def test_cache_wiring(self):
        source=(ROOT/"src/dev/pgs/MapTileCache.java").read_text(encoding="utf-8")
        self.assertIn("MapTileFile.replace(",source)
        self.assertNotIn("if (file.exists()) file.delete()",source)
        self.assertIn("synchronized (DISK_LOCK)",source)
