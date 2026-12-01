"""Offline map zoom limits and view wiring."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from test_control_java import java_tools

ROOT=Path(__file__).resolve().parents[1]

class MapOpticsTests(unittest.TestCase):
    def test_map_optics_java(self):
        compiler,runtime=java_tools()
        with tempfile.TemporaryDirectory(prefix="pgs-map-optics-") as work:
            files=[ROOT/"src/dev/pgs/MapProjection.java",ROOT/"src/dev/pgs/MapOptics.java",ROOT/"test/MapOpticsTest.java"]
            result=subprocess.run([str(compiler),"-encoding","UTF-8","-d",work,*map(str,files)],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            result=subprocess.run([str(runtime),"-cp",work,"MapOpticsTest"],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
    def test_world_map_uses_policy(self):
        source=(ROOT/"src/dev/pgs/WorldMapDialog.java").read_text(encoding="utf-8")
        for method in ("clampWorld","levelFor","scaleFor","step"):
            self.assertIn("MapOptics."+method+"(",source)
        self.assertNotIn("Math.min(19, zoom + amount)",source)
