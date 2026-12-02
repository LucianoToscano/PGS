"""Host fixture for the actual artwork resolver; no game data or network."""
from pathlib import Path
import subprocess
import tempfile
import unittest

from test_control_java import java_tools

ROOT = Path(__file__).resolve().parents[1]


class AssetManagerJavaTests(unittest.TestCase):
    def test_asset_identity_cache_and_fallback(self):
        compiler, runtime = java_tools()
        fixtures = {
            "android/content/Context.java": """package android.content;
public class Context {}""",
            "android/graphics/Bitmap.java": """package android.graphics;
public class Bitmap {
  public enum Config { ALPHA_8, ARGB_8888 }
  public static Bitmap createBitmap(int w,int h,Config c) { return new Bitmap(); }
  public int getAllocationByteCount() { return 1024; }
}""",
            "android/graphics/BitmapFactory.java": """package android.graphics;
import java.io.InputStream;
public class BitmapFactory {
  public static class Options { public Bitmap.Config inPreferredConfig; public int inSampleSize; }
  public static Bitmap decodeStream(InputStream in,Object padding,Options opts) { return new Bitmap(); }
}""",
            "android/util/LruCache.java": """package android.util;
import java.util.LinkedHashMap;
public class LruCache<K,V> {
  private final LinkedHashMap<K,V> map = new LinkedHashMap<>(16,0.75f,true);
  private final int max; private int size;
  public LruCache(int max) { this.max=max; }
  protected int sizeOf(K key,V value) { return 1; }
  public V get(K key) { return map.get(key); }
  public V put(K key,V value) {
    V old=map.put(key,value); size+=sizeOf(key,value);
    if(old!=null)size-=sizeOf(key,old);
    while(size>max){
      K first=map.keySet().iterator().next();
      size-=sizeOf(first,map.remove(first));
    }
    return old;
  }
}""",
            "dev/pgs/PgAssets.java": """package dev.pgs;
import android.content.Context;
import java.io.*;
public class PgAssets {
  static boolean root; static int opens; static String last;
  public static boolean rooted(){ return root; }
  public static InputStream open(Context context,String path)throws IOException {
    opens++; last=path;
    if(path.endsWith("missing.png"))throw new FileNotFoundException(path);
    return new ByteArrayInputStream(new byte[]{1});
  }
}""",
            "dev/pgs/AssetManagerTest.java": """package dev.pgs;
import android.content.Context;
import android.graphics.Bitmap;
public class AssetManagerTest {
  static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
  public static void main(String[] args){
    Context c=new Context();
    check(PgsAssetManager.berryPath(708).endsWith("berry-707.png"),"Silver Pinap mapping");
    check(PgsAssetManager.berryPath(707)==null,"Do not reinterpret unrelated item ID");
    check(PgsAssetManager.item(c,1)==null,"Unverified item retains fallback");
    check(PgsAssetManager.item(c,1402)==null,"Do not substitute a free ticket for a premium pass");
    check(PgsAssetManager.species(c,0)==null && PgsAssetManager.species(c,1026)==null,"Bounded species");
    check(PgsAssetManager.mapIcon(c,"../unknown.png")==null,"Reject path traversal");
    check(PgAssets.opens==0,"Invalid identities never load");
    Bitmap b=PgsAssetManager.berry(c,701);
    check(b!=null && PgsAssetManager.item(c,701)==b,"Share berry and item");
    check(PgsAssetManager.mapIcon(c,"berry-701.png")==b && PgAssets.opens==1,"Share map art");
    check(PgsAssetManager.mapIcon(c,"berry-701.png",8)!=b,"Keep sample sizes separate");
    check(PgsAssetManager.item(c,1401)==PgsAssetManager.mapIcon(c,"auto-raid.png"),"Exact free raid ticket");
    check(PgsAssetManager.mapIcon(c,"missing.png")==null,"Missing stays missing");
    int opens=PgAssets.opens;
    check(PgsAssetManager.mapIcon(c,"missing.png")==null && PgAssets.opens==opens,"Negative cache");
    PgAssets.root=true;
    check(PgsAssetManager.berry(c,701)!=b,"Separate Root and APK sources");
    check(PgsAssetManager.species(c,25)!=null && PgAssets.last.endsWith("/25.png"),"Exact dex key");
    for(int i=0;i<1600;i++)PgsAssetManager.mapIcon(c,"fixture-"+i+".png");
    opens=PgAssets.opens;
    PgsAssetManager.berry(c,701);
    check(PgAssets.opens==opens+1,"Bounded cache evicts old entry");
  }
}""",
        }
        with tempfile.TemporaryDirectory(prefix="pgs-asset-test-") as directory:
            work = Path(directory)
            sources = [ROOT / "src/dev/pgs/PgsAssetManager.java"]
            for relative, source in fixtures.items():
                target = work / relative
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_text(source, encoding="utf-8")
                sources.append(target)
            result = subprocess.run([str(compiler), "-encoding", "UTF-8", "-d", str(work), *map(str, sources)], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            result = subprocess.run([str(runtime), "-cp", str(work), "dev.pgs.AssetManagerTest"], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)


if __name__ == "__main__":
    unittest.main()
