"""Run real cache file and cancellation logic against small Android boundary shells."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from test_control_java import java_tools

ROOT = Path(__file__).resolve().parents[1]
STUBS = {
    "android/graphics/Bitmap.java": "package android.graphics; public class Bitmap {public int getAllocationByteCount(){return 262144;}}",
    "android/graphics/BitmapFactory.java": """package android.graphics;
public class BitmapFactory {
    public static class Options {public boolean inJustDecodeBounds;public int outWidth,outHeight;}
    public static Bitmap decodeByteArray(byte[] b,int p,int n,Options o){if(n>0){o.outWidth=256;o.outHeight=256;}return null;}
    public static Bitmap decodeByteArray(byte[] b,int p,int n){return n>0?new Bitmap():null;}
}""",
    "android/util/LruCache.java": """package android.util;
public class LruCache<K,V>{
    private final java.util.Map<K,V> values=new java.util.HashMap<>();
    public LruCache(int n){} protected int sizeOf(K k,V v){return 1;}
    public synchronized V get(K k){return values.get(k);}
    public synchronized V put(K k,V v){return values.put(k,v);}
}""",
}

class MapTileCacheJavaTests(unittest.TestCase):
    def test_cancellation_and_reopen(self):
        compiler, runtime = java_tools()
        with tempfile.TemporaryDirectory(prefix="pgs-map-cache-") as tmp:
            work = Path(tmp)
            files = []
            for name, content in STUBS.items():
                p = work / name
                p.parent.mkdir(parents=True, exist_ok=True)
                p.write_text(content, encoding="utf-8")
                files.append(p)
            files += [ROOT / "src/dev/pgs/MapTileCache.java",
                      ROOT / "src/dev/pgs/MapTileFile.java",
                      ROOT / "test/MapTileCacheTest.java"]
            result = subprocess.run([str(compiler), "-encoding", "UTF-8", "-d", tmp, *map(str, files)],
                                    capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            result = subprocess.run([str(runtime), "-cp", tmp, "dev.pgs.MapTileCacheTest"],
                                    capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn("PASS MapTileCache:", result.stdout)
