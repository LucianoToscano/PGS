"""Offline JVM fixtures for the S2 grid geometry and viewport bounds."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from test_control_java import java_tools
ROOT=Path(__file__).resolve().parents[1]

class S2GridJavaTests(unittest.TestCase):
    def test_geometry(self):
        compiler,runtime=java_tools()
        with tempfile.TemporaryDirectory(prefix="pgs-s2-grid-") as work:
            sources=[ROOT/"src/dev/pgs/MapProjection.java",ROOT/"src/dev/pgs/S2GridGeometry.java",ROOT/"test/S2GridGeometryTest.java"]
            result=subprocess.run([str(compiler),"-encoding","UTF-8","-d",work,*map(str,sources)],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            result=subprocess.run([str(runtime),"-cp",work,"dev.pgs.S2GridGeometryTest"],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
