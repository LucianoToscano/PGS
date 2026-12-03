"""Exercise the real GPX codec and store on a JVM, offline and without Android or a device.

The codec (GpxRoute/GpxCodec) is plain Java and runs on the standard SAX parser bundled with the
JDK, so it needs no stubs. The store (GpxStore) touches only android.content.Context, so it compiles
against a minimal shell that just supplies getApplicationContext()/getFilesDir(); no Android
behaviour is simulated. No captured account data, credentials, or network requests are used.
"""
from pathlib import Path
import csv
import json
import subprocess
import tempfile
import unittest

from test_control_java import java_tools

ROOT = Path(__file__).resolve().parents[1]
SAMPLE = ROOT.parent / '14-barcelona-spain.gpx'

CONTEXT_STUB = '''package android.content;
public class Context {
 private final java.io.File files;
 public Context(java.io.File files){this.files=files;}
 public Context getApplicationContext(){return this;}
 public java.io.File getFilesDir(){return files;}
}'''


class GpxJavaTests(unittest.TestCase):
    def test_export_preflight_before_provider_write(self):
        dialog = (ROOT / 'src/dev/pgs/GpxRouteDialog.java').read_text(encoding='utf-8')
        export = dialog.split("private static void writeExport(", 1)[1].split("// ---- saved routes", 1)[0]
        self.assertLess(export.index("RouteExport.encode(route,format)"), export.index("LogExport.writeVerifiedDocument"))
        self.assertIn("out -> out.write(encoded)", export)


    def test_export_formats(self):
        compiler, runtime = java_tools()
        with tempfile.TemporaryDirectory(prefix="route-export-") as directory:
            work=Path(directory)
            fixture=work/"ExportFixture.java"
            fixture.write_text(r"""package dev.pgs;
public final class ExportFixture {
    public static void main(String[] args)throws Exception{
        GpxRoute route=new GpxRoute("São Paulo \"A\" \\ 😃",new double[][]{{-0.0,180},{-23.5,-46.6},{-23.5,-46.6},{0.00000001,-180}});
        java.nio.file.Path dir=java.nio.file.Paths.get(args[0]);
        for(RouteExport.Format format:RouteExport.Format.values())
            java.nio.file.Files.write(dir.resolve("route"+format.extension),RouteExport.encode(route,format));
        GpxRoute parsed=GpxCodec.read(new java.io.ByteArrayInputStream(RouteExport.encode(route,RouteExport.Format.GPX)),"fallback").get(0);
        if(!java.util.Arrays.deepEquals(route.points(),parsed.points()))throw new AssertionError("GPX round trip");
        Thread.currentThread().interrupt();
        try{RouteExport.encode(route,RouteExport.Format.CSV);throw new AssertionError("cancel");}
        catch(java.io.InterruptedIOException expected){}finally{Thread.interrupted();}
        double[][] many=new double[GpxCodec.MAX_POINTS][2];
        GpxRoute large=new GpxRoute("large",many);
        for(RouteExport.Format format:RouteExport.Format.values())
            if(RouteExport.encode(large,format).length>GpxCodec.MAX_BYTES)throw new AssertionError("bound");
    }
}
""",encoding="utf-8")
            sources=[ROOT/"src/dev/pgs"/name for name in ("GpxRoute.java","GpxCodec.java","RouteExport.java")]+[fixture]
            result=subprocess.run([str(compiler),"-encoding","UTF-8","-d",str(work),*map(str,sources)],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            result=subprocess.run([str(runtime),"-cp",str(work),"dev.pgs.ExportFixture",str(work)],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            expected=[[-0.0,180.0],[-23.5,-46.6],[-23.5,-46.6],[0.00000001,-180.0]]
            obj=json.loads((work/"route.json").read_text(encoding="utf-8"))
            self.assertEqual(obj,{"version":1,"name":'São Paulo "A" \\ 😃',"points":expected})
            with (work/"route.csv").open(newline="",encoding="utf-8") as stream:
                rows=list(csv.reader(stream))
            self.assertEqual(rows[0],["index","latitude","longitude"])
            self.assertEqual([int(row[0]) for row in rows[1:]],[1,2,3,4])
            self.assertEqual([[float(v) for v in row[1:]] for row in rows[1:]],expected)
            self.assertEqual([[float(v) for v in row.split(",")] for row in (work/"route.txt").read_text().splitlines()],expected)
            self.assertNotIn("E",(work/"route.txt").read_text())

    def test_codec_and_route(self):
        compiler, runtime = java_tools()
        with tempfile.TemporaryDirectory(prefix='pgs-gpx-codec-') as directory:
            work = Path(directory)
            sources = [ROOT / 'src/dev/pgs/GpxRoute.java', ROOT / 'src/dev/pgs/GpxCodec.java',
                       ROOT / 'test/GpxRouteTest.java', ROOT / 'test/GpxCodecTest.java']
            compiled = subprocess.run([str(compiler), '-encoding', 'UTF-8', '-d', str(work), *map(str, sources)],
                                      capture_output=True, text=True, timeout=30)
            self.assertEqual(compiled.returncode, 0, compiled.stdout + compiled.stderr)
            result = subprocess.run([str(runtime), '-cp', str(work), 'GpxRouteTest'],
                                    capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn('PASS: GpxRoute', result.stdout)
            # Pass the user's real sample; GpxCodecTest treats a missing file as a skip.
            result = subprocess.run([str(runtime), '-cp', str(work), 'GpxCodecTest', str(SAMPLE)],
                                    capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn('PASS: GpxCodec parsing', result.stdout)


    def test_batch_planner(self):
        compiler, runtime = java_tools()
        with tempfile.TemporaryDirectory(prefix='pgs-route-planner-') as directory:
            work = Path(directory)
            sources = [ROOT / 'src/dev/pgs' / name for name in
                       ('GpxRoute.java','GpxCodec.java','CoordinateInput.java','RouteStart.java','RoutePlanner.java')]
            sources.append(ROOT / 'test/RoutePlannerTest.java')
            compiled = subprocess.run([str(compiler), '-encoding', 'UTF-8', '-d', str(work), *map(str, sources)],
                                      capture_output=True, text=True, timeout=30)
            self.assertEqual(compiled.returncode, 0, compiled.stdout + compiled.stderr)
            result = subprocess.run([str(runtime), '-cp', str(work), 'dev.pgs.RoutePlannerTest'],
                                    capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn('PASS: RoutePlanner', result.stdout)
            dialog = (ROOT / 'src/dev/pgs/GpxRouteDialog.java').read_text(encoding='utf-8')
            self.assertIn('case 4: pasteCoordinates(activity,selection);',dialog)
            self.assertIn('case 5: chooseOptimization(activity,source);',dialog)
            optimize = dialog.split('private static void optimizeCopy(',1)[1].split('// ---- import',1)[0]
            self.assertIn('promptSave(activity,new GpxRoute',optimize)
            self.assertNotIn('selection.onRoute',optimize)
            self.assertIn('case 6: editOrder(activity,',dialog)
            edit = dialog.split('private static void editOrder(',1)[1].split('/** Plan offline',1)[0]
            self.assertIn('editor.move(selected[0],position)',edit)
            self.assertIn('editor.reset()',edit)
            self.assertIn('promptSave(activity,copy)',edit)
            self.assertNotIn('selection.onRoute',edit)
            self.assertNotIn('GpxStore',edit)
            poi=(ROOT/'src/dev/pgs/MapPoiLayer.java').read_text(encoding='utf-8')
            self.assertIn('RoutePlanner.fromSnapshotSelection',poi)
            self.assertIn('GpxRouteDialog.reviewBatch(activity,route,snapshots.demo())',poi)
            batch=dialog.split('static void reviewBatch(',1)[1].split('/** Save the caller',1)[0]
            self.assertIn('if(!demo)builder.setPositiveButton',batch)
            self.assertNotIn('selection.onRoute',batch)

    def test_store(self):
        compiler, runtime = java_tools()
        with tempfile.TemporaryDirectory(prefix='pgs-gpx-store-') as directory:
            work = Path(directory)
            stub = work / 'android/content/Context.java'
            stub.parent.mkdir(parents=True, exist_ok=True)
            stub.write_text(CONTEXT_STUB, encoding='utf-8')
            profiles = work / 'AccountProfiles.java'
            profiles.write_text('''package dev.pgs;
final class AccountProfiles {
 static java.io.File file(android.content.Context context,String name) {
  return new java.io.File(context.getFilesDir(),name);
 }
}''', encoding='utf-8')
            data = work / 'data'
            data.mkdir()
            classes = work / 'classes'
            sources = [stub, profiles, ROOT / 'src/dev/pgs/GpxRoute.java', ROOT / 'src/dev/pgs/GpxCodec.java',
                       ROOT / 'src/dev/pgs/GpxStore.java', ROOT / 'test/GpxStoreTest.java']
            compiled = subprocess.run([str(compiler), '-encoding', 'UTF-8', '-d', str(classes), *map(str, sources)],
                                      capture_output=True, text=True, timeout=30)
            self.assertEqual(compiled.returncode, 0, compiled.stdout + compiled.stderr)
            result = subprocess.run([str(runtime), '-cp', str(classes), 'GpxStoreTest', str(data)],
                                    capture_output=True, text=True, timeout=60)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn('PASS: GpxStore', result.stdout)


if __name__ == '__main__':
    unittest.main()
