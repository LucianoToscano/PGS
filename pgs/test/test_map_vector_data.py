"""Exercise bounded MVT decoding and overzoom math without Android or network access."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from test_control_java import java_tools

ROOT=Path(__file__).resolve().parents[1]

def var(n):
    out=bytearray()
    while n>=128:
        out.append((n&127)|128)
        n>>=7
    out.append(n)
    return bytes(out)

def field(number, payload):
    return var(number*8+2)+var(len(payload))+payload

def uint(number, value):
    return var(number*8)+var(value)

def packed(number, words):
    return field(number,b"".join(var(n) for n in words))

def zz(n):
    return (n<<1)^(n>>31)

def feature(kind, words, tags=()):
    return packed(2,tags)+uint(3,kind)+packed(4,words)

def layer(name, features, keys=(), values=(), extent=4096, version=2):
    # Fields deliberately not in schema order: the decoder must read the dictionaries first.
    return field(3,b"".join(field(2,f) for f in features)
        +b"".join(field(3,k.encode()) for k in keys)
        +b"".join(field(4,field(1,v.encode())) for v in values)
        +field(1,name.encode())+uint(5,extent)+uint(15,version))

class VectorDataTest(unittest.TestCase):
    def test_mvt_geometry_and_bounds(self):
        point=feature(1,[9,zz(1024),zz(2048)],(0,0,1,1))
        line=feature(2,[9,0,0,18,zz(2000),0,0,zz(2000)])
        # Outer clockwise ring and oppositely wound hole, cursor deltas carry across rings.
        polygon=feature(3,[9,0,0,26,zz(4000),0,0,zz(4000),zz(-4000),0,15,
            9,zz(1000),zz(-3000),26,0,zz(2000),zz(2000),0,0,zz(-2000),15])
        good=layer("place",[point],["class","name"],["city","São Paulo"])+layer("transportation",[line])+layer("water",[polygon])
        invalid={
            "truncated": good[:-1],
            "bad_geometry":layer("water",[feature(3,[9,0,0,15])]),
            "bad_tags":layer("place",[feature(1,[9,0,0],[0,1])],["name"],["X"]),
            "huge_extent":layer("place",[point],["class","name"],["city","X"],extent=999999),
            "unknown_command":layer("water",[feature(3,[11,0,0])]),
            "overflow":b"\xff"*11,
        }
        compiler,runtime=java_tools()
        with tempfile.TemporaryDirectory(prefix="map-vector-") as work:
            base=Path(work)
            (base/"good.pbf").write_bytes(good)
            for key,value in invalid.items():
                (base/(key+".pbf")).write_bytes(value)
            fixture=base/"VectorFixture.java"
            fixture.write_text("""package dev.pgs;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
public final class VectorFixture{
    static void check(boolean value){if(!value)throw new AssertionError("MVT contract");}
    public static void main(String[] args)throws Exception{
        MapVectorData.Tile t=MapVectorData.decode(Files.readAllBytes(Path.of(args[0],"good.pbf")));
        check(t.features.size()==3&&t.vertices==12);
        MapVectorData.Feature p=t.features.get(0),l=t.features.get(1),w=t.features.get(2);
        check(p.name.equals("São Paulo")&&p.kind.equals("city")&&p.xy[0]==1024&&p.xy[1]==2048);
        check(l.type==2&&l.xy.length==6&&l.maxY==2000);
        check(w.type==3&&w.parts.length==2&&w.parts[1]==4&&w.xy.length==16);
        check(w.xy[8]==1000&&w.xy[9]==1000);
        MapVectorData.Address a=new MapVectorData.Address(19,31,62);
        check(a.z==14&&a.x==0&&a.y==1&&a.factor==32&&a.childX==31&&a.childY==30);
        check(a.pixel(3968,4096,31)==0&&a.pixel(4096,4096,31)==256);
        check(MapVectorData.decode(new byte[0]).features.isEmpty());
        for(String name:new String[]{"truncated","bad_geometry","bad_tags","huge_extent","unknown_command","overflow"}){
            boolean rejected=false;
            try{MapVectorData.decode(Files.readAllBytes(Path.of(args[0],name+".pbf")));}catch(IOException expected){rejected=true;}
            check(rejected);
        }
        boolean rejected=false;
        try{MapVectorData.decode(new byte[MapVectorData.MAX_BYTES+1]);}catch(IOException expected){rejected=true;}
        check(rejected);
    }
}
""",encoding="utf-8")
            result=subprocess.run([str(compiler),"-encoding","UTF-8","-d",work,str(ROOT/"src/dev/pgs/MapVectorData.java"),str(fixture)],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            result=subprocess.run([str(runtime),"-cp",work,"dev.pgs.VectorFixture",work],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)

    def test_map_mode_and_privacy_boundaries(self):
        dialog=(ROOT/"src/dev/pgs/WorldMapDialog.java").read_text(encoding="utf-8")
        source=(ROOT/"src/dev/pgs/MapTileSource.java").read_text(encoding="utf-8")
        renderer=(ROOT/"src/dev/pgs/MapVectorTileRenderer.java").read_text(encoding="utf-8")
        self.assertIn('preferences.getBoolean("lightweightVector",false)',dialog)
        self.assertIn('tiles.setViewport(placed,lightweightTiles==null)',dialog)
        self.assertIn('postDelayed(rasterFallback,1200)',dialog)
        self.assertIn('tiles.setViewport(placed,!missing.isEmpty(),missing)',dialog)
        self.assertIn('if(!visibleKeys.contains(tile.key))continue;',source)
        self.assertIn('MapVectorStyle.loading(MapTheme.dark())',dialog)
        self.assertIn('else if (bitmap != null) canvas.drawBitmap(bitmap, null, bounds, lightweightTiles!=null?vectorTilePaint:tilePaint)',dialog)
        self.assertIn("closeLightweight();",dialog)
        self.assertIn("if(!load){main.removeCallbacks(request);return;}",source)
        self.assertIn("if(vectorRenderer!=null)return vectorRenderer.render(tile);",source)
        self.assertIn("https://tiles.openfreemap.org/planet/latest/",renderer)
        self.assertIn("setInstanceFollowRedirects(false)",renderer)
        self.assertIn("MapVectorData.MAX_BYTES",renderer)
        self.assertIn("DISK_LIMIT=16L*1024*1024",renderer)
        self.assertNotIn("import org.maplibre",renderer)
        for forbidden in ("Control.engine","AccountProfiles","Authorization","Cookie"):
            self.assertNotIn(forbidden,renderer)
