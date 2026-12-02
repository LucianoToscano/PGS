"""Offline style contract: no claim of Android or official-site pixel parity."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from test_control_java import java_tools

ROOT=Path(__file__).resolve().parents[1]
class MapVectorStyleTests(unittest.TestCase):
    def test_semantic_layers_and_road_casing(self):
        compiler,runtime=java_tools()
        with tempfile.TemporaryDirectory(prefix="vector-style-") as tmp:
            fixture=Path(tmp)/"StyleFixture.java"
            fixture.write_text("""package dev.pgs;
public final class StyleFixture {
    static void check(boolean b){if(!b)throw new AssertionError("style contract");}
    static MapVectorData.Feature f(String layer,String kind,int type){
        return new MapVectorData.Feature(layer,kind,"",0,type,4096,new int[]{0,0,4096,4096},new int[]{0});
    }
    public static void main(String[] args){
        MapVectorData.Feature park=f("park","park",3),water=f("water","lake",3),urban=f("landuse","residential",3);
        MapVectorData.Feature minor=f("transportation","minor",2),secondary=f("transportation","primary",2),major=f("transportation","motorway",2);
        for(boolean dark:new boolean[]{false,true}){
            check(MapVectorStyle.background(dark)!=MapVectorStyle.loading(dark));
            int p=MapVectorStyle.ink(park,2,2,dark),w=MapVectorStyle.ink(water,3,3,dark),u=MapVectorStyle.ink(urban,0,0,dark);
            check(p!=w&&p!=u&&u!=w);
            check((w&255)>((w>>>16)&255));
            check(((p>>>8)&255)>((p>>>16)&255));
            int building=MapVectorStyle.ink(f("building","",3),4,4,dark);
            check(building!=u&&building!=p&&building!=w);
            int edge=MapVectorStyle.ink(minor,9,9,dark),surface=MapVectorStyle.ink(minor,9,10,dark);
            check(((surface>>>16)&255)<(surface&255));
            check(((edge>>>16)&255)>(edge&255)||dark);
            int previous=-1;
            for(MapVectorData.Feature road:new MapVectorData.Feature[]{minor,secondary,major}){
                int o=MapVectorStyle.order(road,14);
                check(o>previous&&MapVectorStyle.road(o)&&MapVectorStyle.paintInPass(o,o)&&MapVectorStyle.paintInPass(o,o+1));
                check(!MapVectorStyle.paintInPass(o,o+2));
                check(MapVectorStyle.ink(road,o,o,dark)!=MapVectorStyle.ink(road,o,o+1,dark));
                check(MapVectorStyle.width(o,o,14)>MapVectorStyle.width(o,o+1,14));
                check(MapVectorStyle.width(o,o+1,17)>MapVectorStyle.width(o,o+1,13));
                previous=o;
            }
            check(MapVectorStyle.order(minor,10)<0);
            check(MapVectorStyle.order(f("building","",3),14)<0);
            check(MapVectorStyle.order(f("building","",3),15)==4);
        }
    }
}
""",encoding="utf-8")
            result=subprocess.run([str(compiler),"-encoding","UTF-8","-d",tmp,str(ROOT/"src/dev/pgs/MapVectorData.java"),str(ROOT/"src/dev/pgs/MapVectorStyle.java"),str(fixture)],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            result=subprocess.run([str(runtime),"-cp",tmp,"dev.pgs.StyleFixture"],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
