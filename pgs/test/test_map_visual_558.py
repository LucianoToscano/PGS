"""Offline checks for the fullscreen map and interim tile-only palette; not device validation."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from test_control_java import java_tools

ROOT = Path(__file__).resolve().parents[1]

class MapVisualTests(unittest.TestCase):
    def test_quick_location_dialog_action_touch_targets(self):
        source=(ROOT/"src/dev/pgs/QuickLocationDialogs.java").read_text(encoding="utf-8")
        show=source.split("private static void show(Activity activity,AlertDialog dialog){",1)[1].split("/** Names and saves",1)[0]
        self.assertLess(show.index("dialog.show();"),show.index("dialog.getButton(which)"))
        self.assertIn("dp(dialog.getContext(), 48)",show)
        for action in ("POSITIVE","NEGATIVE","NEUTRAL"):
            self.assertIn("AlertDialog.BUTTON_"+action,show)
        self.assertIn("if (button == null) continue;",show)
        self.assertIn("button.setMinimumHeight(Math.max(button.getMinimumHeight(), minimum))",show)
        self.assertIn("button.setMinimumWidth(Math.max(button.getMinimumWidth(), minimum))",show)
        self.assertNotIn("setOnClickListener",show)
        choices=(ROOT/"src/dev/pgs/ChoiceList.java").read_text(encoding="utf-8")
        self.assertIn("option.setMinHeight(dp(c, 52))",choices)

    def test_palette_matrix(self):
        compiler, runtime = java_tools()
        with tempfile.TemporaryDirectory(prefix="pgs-map-palette-") as work:
            fixture = Path(work) / "MapPaletteFixture.java"
            fixture.write_text("""package dev.pgs;
public class MapPaletteFixture {
    static int channel(float[] m,int row,int r,int g,int b) {
        int i=row*5;
        return Math.max(0,Math.min(255,Math.round(m[i]*r+m[i+1]*g+m[i+2]*b+m[i+3]*255+m[i+4])));
    }
    public static void main(String[] args) {
        for(boolean dark:new boolean[]{false,true}) {
            float[] m=MapRasterPalette.matrix(dark);
            if(m.length!=20||m[15]!=0||m[16]!=0||m[17]!=0||m[18]!=1||m[19]!=0) throw new AssertionError("alpha");
            for(float f:m)if(!Float.isFinite(f))throw new AssertionError("finite");
            int background=channel(m,1,240,240,240),label=channel(m,1,40,40,40);
            if(dark ? background>=label : background<=label)throw new AssertionError("contrast");
            if(Math.abs(background-label)<100)throw new AssertionError("contrast separation");
        }
        float[] m=MapRasterPalette.matrix(false);
        if(channel(m,1,200,240,200)<=channel(m,0,200,240,200))throw new AssertionError("green park");
        if(channel(m,2,170,211,223)<=channel(m,0,170,211,223))throw new AssertionError("blue water");
    }
}
""", encoding="utf-8")
            result=subprocess.run([str(compiler),"-encoding","UTF-8","-d",work,str(ROOT/"src/dev/pgs/MapRasterPalette.java"),str(fixture)],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            result=subprocess.run([str(runtime),"-cp",work,"dev.pgs.MapPaletteFixture"],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)

    def test_markers_reuse_existing_assets_and_respect_egg_state(self):
        source=(ROOT/"src/dev/pgs/MapPoiLayer.java").read_text(encoding="utf-8")
        self.assertNotIn("new LiveFeedIcons(context)",source)
        self.assertIn('!egg && tier.matches("_?[135]") ? PgsAssetManager.species(context,point.optInt("boss",0)) : null',source)
        self.assertIn("if(icon==null)icon=loadIcon(raidIcon(point));",source)
        self.assertIn("gymFrame.close()",source)
        self.assertIn("2f * radius / stopIcon.getWidth()",source)
        self.assertIn('point.optBoolean("egg")?point.optLong("raidStart",0):point.optLong("raidEnd",0)',source)
        self.assertIn("if(until<=now||until-now>7L*24*60*60*1000)return;",source)
        self.assertIn("drawDefenderLabel(canvas, point, x, y, radius)",source)
        self.assertIn("return PgsAssetManager.gameMapIcon(context,name);",source)
        self.assertNotIn("markerIcons",source)
        self.assertNotIn("https://pokemongo.com",source)

    def test_marker_detail_policy(self):
        compiler,runtime=java_tools()
        with tempfile.TemporaryDirectory() as work:
            fixture=Path(work)/"MapDetailFixture.java"
            fixture.write_text("""package dev.pgs;
public final class MapDetailFixture {
    public static void main(String[] args){
        float last=0;
        for(int z=0;z<=19;z++){
            float r=MapOptics.markerRadiusDp(z);
            if(r<last||r<=0||MapOptics.markerTapRadiusDp(z)<r)throw new AssertionError("marker radius");
            last=r;
        }
        if(MapOptics.detailedMarkers(14)||!MapOptics.detailedMarkers(15))throw new AssertionError("detail threshold");
    }
}
""",encoding="utf-8")
            result=subprocess.run([str(compiler),"-encoding","UTF-8","-d",work,str(ROOT/"src/dev/pgs/MapOptics.java"),str(ROOT/"src/dev/pgs/MapProjection.java"),str(fixture)],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            result=subprocess.run([str(runtime),"-cp",work,"dev.pgs.MapDetailFixture"],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)

    def test_contextual_map_controls_preserve_destination(self):
        dialog=(ROOT/"src/dev/pgs/WorldMapDialog.java").read_text(encoding="utf-8")
        poi=(ROOT/"src/dev/pgs/MapPoiLayer.java").read_text(encoding="utf-8")
        self.assertIn("MapOptics.markerTapRadiusDp(projector.zoom())",poi)
        self.assertIn("MapOptics.detailedMarkers(projector.zoom())",poi)
        self.assertIn("case KeyEvent.KEYCODE_DPAD_LEFT",dialog)
        self.assertIn("case KeyEvent.KEYCODE_NUMPAD_ADD",dialog)
        reveal=dialog.split("void revealPoi(JSONObject p){",1)[1].split("void select(double",1)[0]
        self.assertNotIn("onDestination",reveal)
        self.assertNotIn("this.latitude",reveal)
        self.assertIn("nearPoiCard",dialog)
        self.assertIn("selectionFresh()",poi)
        self.assertIn("Loaded points; active layers",poi)
        self.assertIn("copySelected.setOnClickListener",dialog)


    def test_map_status_suspension_and_snapshot_errors(self):
        source=(ROOT/"src/dev/pgs/MapTileSource.java").read_text(encoding="utf-8")
        viewport=source.split("void setViewport(List<Tile> tiles,boolean load,Set<String> requested)",1)[1].split("List<Tile> tiles()",1)[0]
        self.assertIn("status.setVisibility(load ? android.view.View.VISIBLE : android.view.View.GONE)",viewport)
        self.assertIn("if(!load){main.removeCallbacks(request);return;}",viewport)
        self.assertEqual(source.count("readyStatus()"),3)
        self.assertIn("Toque no mapa para selecionar",source)
        poi=(ROOT/"src/dev/pgs/MapPoiLayer.java").read_text(encoding="utf-8")
        self.assertIn("Aguardando locais próximos do jogo",poi)
        self.assertIn('data.has("error")||data.optJSONArray("points")==null',poi)
        self.assertIn("catch (Exception ignored) { unavailable=true; }",poi)
        self.assertIn("if(live!=null&&validPoint(live))selection=live;",poi)
        self.assertIn("return live!=null&&validPoint(live);",poi)

    def test_library_orders_missing_last_and_keeps_source_immutable(self):
        compiler,runtime=java_tools()
        with tempfile.TemporaryDirectory() as work:
            fixture=Path(work)/"LibraryFixture.java"
            fixture.write_text("""package dev.pgs;
import java.util.*;
public class LibraryFixture {
    static void check(boolean ok){if(!ok)throw new AssertionError("library contract");}
    static MapPlaceOrder.Item i(String key,String name,int type,long date,int minute,double distance,long cd){
        return new MapPlaceOrder.Item(key,name,"detail",type,date,minute,distance,cd);
    }
    public static void main(String[] args){
        MapPlaceOrder.Item z=i("z","Zulu",1,0,-1,Double.NaN,-1),a=i("a","Alpha",2,2,600,10,10),b=i("b","Beta",4,3,100,5,20);
        List<MapPlaceOrder.Item> source=Arrays.asList(z,b,a);
        for(int sort:new int[]{MapPlaceOrder.DATE,MapPlaceOrder.LOCAL_TIME,MapPlaceOrder.DISTANCE,MapPlaceOrder.COOLDOWN})
            check(MapPlaceOrder.select(source,7,"",sort).get(2)==z);
        check(MapPlaceOrder.select(source,7,"",MapPlaceOrder.NAME).get(0)==a);
        check(MapPlaceOrder.select(source,7,"",MapPlaceOrder.DATE).get(0)==b);
        check(MapPlaceOrder.select(source,7,"",MapPlaceOrder.LOCAL_TIME).get(0)==b);
        check(MapPlaceOrder.select(source,7,"",MapPlaceOrder.DISTANCE).get(0)==b);
        check(MapPlaceOrder.select(source,7,"",MapPlaceOrder.COOLDOWN).get(0)==a);
        check(MapPlaceOrder.select(source,3,"ALPHA",0).equals(Arrays.asList(a)));
        check(MapPlaceOrder.select(source,0,"",0).isEmpty()&&source.get(0)==z);
        MapPlaceOrder.Item event=i("event","Festival",MapPlaceOrder.EVENT,5,100,0,0);
        MapPlaceOrder.Item tagged=i("route","Festival route",MapPlaceOrder.ROUTE|MapPlaceOrder.EVENT,4,200,5,10);
        List<MapPlaceOrder.Item> mixed=Arrays.asList(z,b,a,event,tagged);
        check(MapPlaceOrder.select(mixed,MapPlaceOrder.EVENT,"",0).equals(Arrays.asList(event,tagged)));
        check(MapPlaceOrder.select(mixed,MapPlaceOrder.ROUTE,"",0).equals(Arrays.asList(b,tagged)));
        check(MapPlaceOrder.select(mixed,MapPlaceOrder.EVENT|MapPlaceOrder.ROUTE,"Festival",0).equals(Arrays.asList(event,tagged)));
    }
}
""",encoding="utf-8")
            r=subprocess.run([str(compiler),"-encoding","UTF-8","-d",work,str(ROOT/"src/dev/pgs/MapPlaceOrder.java"),str(fixture)],capture_output=True,text=True,timeout=30)
            self.assertEqual(r.returncode,0,r.stdout+r.stderr)
            r=subprocess.run([str(runtime),"-cp",work,"dev.pgs.LibraryFixture"],capture_output=True,text=True,timeout=30)
            self.assertEqual(r.returncode,0,r.stdout+r.stderr)


    def test_nearby_filters_use_only_confirmed_snapshot_categories(self):
        compiler,runtime=java_tools()
        with tempfile.TemporaryDirectory() as work:
            fixture=Path(work)/"FilterFixture.java"
            fixture.write_text("""package dev.pgs;
public final class FilterFixture {
    static void check(boolean ok){if(!ok)throw new AssertionError("filter policy");}
    public static void main(String[] args){
        long now=100;
        int raid=MapPoiFilter.available("gym",15,101,0,0,now);
        check(raid==(MapPoiFilter.GYM|MapPoiFilter.RAID));
        check(MapPoiFilter.matches(raid,MapPoiFilter.RAID,3,"_3"));
        check(!MapPoiFilter.matches(raid,MapPoiFilter.RAID,5,"_3"));
        check(MapPoiFilter.matches(raid,MapPoiFilter.RAID,7,"_3_SHADOW"));
        check(!MapPoiFilter.matches(raid,MapPoiFilter.RAID,3,"_3_SHADOW"));
        check(MapPoiFilter.matches(raid,MapPoiFilter.RAID,8,"UNKNOWN"));
        check(MapPoiFilter.matches(raid,MapPoiFilter.RAID,8,null));
        check(MapPoiFilter.matches(raid,MapPoiFilter.GYM,5,"_3"));
        check(MapPoiFilter.available("gym",4,100,0,0,now)==0);
        check(MapPoiFilter.available("gym",2,101,0,0,now)==MapPoiFilter.GYM);
        check(MapPoiFilter.available("stop",8,0,1,101,now)==MapPoiFilter.ROCKET);
        check(MapPoiFilter.available("stop",8,0,1,100,now)==0);
        check(MapPoiFilter.available("stop",8,0,5,101,now)==0);
        check(MapPoiFilter.available("unknown",15,101,1,101,now)==0);
        check(!MapPoiFilter.matches(0,MapPoiFilter.ALL,0,""));
    }
}
""",encoding="utf-8")
            result=subprocess.run([str(compiler),"-encoding","UTF-8","-d",work,str(ROOT/"src/dev/pgs/MapPoiFilter.java"),str(fixture)],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            result=subprocess.run([str(runtime),"-cp",work,"dev.pgs.FilterFixture"],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            poi=(ROOT/"src/dev/pgs/MapPoiLayer.java").read_text(encoding="utf-8")
            self.assertIn("tier.setEnabled(cat==MapPoiFilter.RAID)",poi)
            self.assertIn("MapPoiFilter.matches(availableCategories(p,System.currentTimeMillis())",poi)
            self.assertIn("return availableCategories(point,now)!=0",poi)

    def test_local_event_library_uses_separate_private_storage(self):
        store=(ROOT/"src/dev/pgs/SavedPlaces.java").read_text(encoding="utf-8")
        dialog=(ROOT/"src/dev/pgs/WorldMapDialog.java").read_text(encoding="utf-8")
        self.assertIn('eventBookmarks?"pgs-local-events-v1":"pgs-saved-places-v1"',store)
        self.assertIn('this(context,false)',store)
        self.assertIn('category|=MapPlaceOrder.EVENT',dialog)
        self.assertIn('(event?eventStore():store()).add(entry)',dialog)
        self.assertIn('eventStore().remove(entry.id):eventStore().rename(entry.id,value)',dialog)
        self.assertIn('libraryCategoryMaskV2',dialog)
        event=dialog.split("private void showEventActions(",1)[1].split("private void showSave(",1)[0]
        self.assertNotIn("Control.teleport",event)
        self.assertNotIn("Control.walkTo",event)
        self.assertIn("map.select(entry.latitude,entry.longitude)",event)

    def test_history_country_lookup_requires_explicit_consent(self):
        source=(ROOT/"src/dev/pgs/Cooldown.java").read_text(encoding="utf-8")
        setup=source.split("private static void country(",1)[1].split("private static void lookupCountry(",1)[0]
        lookup=source.split("private static void lookupCountry(",1)[1].split("public static void show(",1)[0]
        render=source.split("public static void show(",1)[1]
        self.assertIn("setOnClickListener",setup)
        self.assertIn('setPositiveButton(tr("Look up","Consultar"),(d,w)->lookupCountry',setup)
        self.assertNotIn("geo.execute",setup)
        self.assertNotIn("getFromLocation",setup)
        self.assertNotIn("getFromLocation",render)
        self.assertIn("getFromLocation(e.lat,e.lon,1)",lookup)
        self.assertIn("!active.get()",lookup)
        self.assertIn("profile.equals(AccountProfiles.currentId())",lookup)
        self.assertIn("active.set(false)",render)
        self.assertEqual(source.count("getFromLocation("),1)

    def test_local_search_and_current_location_are_read_only(self):
        source=(ROOT/"src/dev/pgs/MapSearchDialog.java").read_text(encoding="utf-8")
        local=source.split("private void showLocalSuggestions(){",1)[1].split("void pasteAndPreview()",1)[0]
        self.assertIn("Hotspots.ALL",local)
        self.assertIn("favorites",local)
        self.assertNotIn(".search(",local)
        self.assertNotIn("onDestination",local)
        self.assertIn("++generation;explicitSearch=false",source)
        dialog=(ROOT/"src/dev/pgs/WorldMapDialog.java").read_text(encoding="utf-8")
        self.assertIn("private void drawCurrentLocation(Canvas canvas) {\n            double lat=referenceLatitude(),lon=referenceLongitude();",dialog)
        self.assertIn("void centerCurrentLocation() {\n            double lat=referenceLatitude(),lon=referenceLongitude();",dialog)
