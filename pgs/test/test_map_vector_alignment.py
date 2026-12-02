"""Offline projection and packaging boundaries for the opt-in vector controls preview."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from test_control_java import java_tools

ROOT=Path(__file__).resolve().parents[1]
class VectorAlignmentTests(unittest.TestCase):
    def test_projection_contract(self):
        compiler,runtime=java_tools()
        with tempfile.TemporaryDirectory(prefix="map-alignment-") as work:
            fixture=Path(work)/"AlignmentTest.java"
            fixture.write_text("""package dev.pgs;
public final class AlignmentTest{
    static void check(boolean v){if(!v)throw new AssertionError("alignment contract");}
    public static void main(String[]args){
        for(double ratio:new double[]{1,1.5,2,3,4}){
            double world=256*ratio*Math.scalb(1.0,14);
            check(Math.abs(MapViewportAlignment.vectorZoom(world,ratio)-13)<1e-9);
            double[][] s=MapViewportAlignment.samples(MapProjection.x(179.9999),MapProjection.y(-23.5),world,1080,1920);
            check(s.length==3&&Math.abs(s[0][2]-540)<1e-6&&Math.abs(s[0][3]-960)<1e-6);
            check(Math.abs(s[1][2]-604)<1e-6&&Math.abs(s[2][3]-1024)<1e-6);
        }
        check(!MapViewportAlignment.supported(Double.NaN,100,100));
        check(!MapViewportAlignment.supported(-1,100,100));
        check(!MapViewportAlignment.supported(4,0,100));
        check(MapViewportAlignment.close(50,50,51,51));
        check(!MapViewportAlignment.close(50,50,54,50));
        check(!MapViewportAlignment.close(50,50,Double.NaN,50));
    }
}
""",encoding="utf-8")
            result=subprocess.run([str(compiler),"-encoding","UTF-8","-d",work,str(ROOT/"src/dev/pgs/MapProjection.java"),str(ROOT/"src/dev/pgs/MapViewportAlignment.java"),str(fixture)],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            result=subprocess.run([str(runtime),"-cp",work,"dev.pgs.AlignmentTest"],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
    def test_preview_isolation_and_raster_fallback(self):
        source=(ROOT/"src/dev/pgs/WorldMapDialog.java").read_text(encoding="utf-8")
        seam=(ROOT/"src/dev/pgs/MapBackdrop.java").read_text(encoding="utf-8")
        self.assertIn('"dev.pgs.vector.preview".equals(context.getPackageName())',seam)
        self.assertIn("if(!previewAllowed(owner))return null;",seam)
        self.assertIn("if(!MapBackdrop.previewAllowed(activity)||demo==null||!demo.demo())",source)
        self.assertIn("root.addView(backdrop.view(),0,",source)
        self.assertIn("if(!vectorActive){",source)
        self.assertIn("grid.draw(canvas);",source)
        self.assertIn("poiLayer.draw(canvas);",source)
        self.assertIn("closeBackdrop();",source)
        self.assertNotIn("import org.maplibre",source)
