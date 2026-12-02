package dev.pgs;

import android.app.Activity;
import android.content.Context;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;

/** Shared test data and entry point restricted to the two independent controls preview packages. */
final class MapReviewPreview {
    private static final double LAT=-23.5875,LON=-46.6576;
    private MapReviewPreview(){}
    static boolean allowed(Context context){
        if(context==null)return false;
        String name=context.getPackageName();
        return "dev.pgs.preview".equals(name)||"dev.pgs.vector.preview".equals(name);
    }
    static void open(Activity owner,boolean dark){
        if(!allowed(owner))throw new IllegalArgumentException("Preview only");
        Control.setDarkTheme(dark);
        Control.engine.position(LAT,LON);
        // This preference store belongs to the preview application, never the game.
        AccountProfiles.preferences(owner,"pgs-map").edit().putBoolean("classicMapStyle",false)
            .putBoolean("lightweightVector",true).putBoolean("Stops",true)
            .putBoolean("Gyms",true).putBoolean("Raids",true).apply();
        WorldMapDialog.showVectorPreview(owner,LAT,LON,
            (lat,lon)->notice(owner),(lat,lon)->notice(owner),
            (points,loop)->notice(owner),new DemoPoints());
    }
    private static boolean notice(Activity owner){
        Toast.makeText(owner,"pt-BR".equals(I18n.language())?"Ação demonstrativa — sem movimento real.":"Demo action — no real movement.",Toast.LENGTH_SHORT).show();
        return false;
    }
    static final class DemoPoints implements MapPoiLayer.Snapshots{
        private boolean open;
        private final long now=System.currentTimeMillis();
        @Override public boolean demo(){return true;}
        @Override public void setOpen(boolean value){open=value;}
        @Override public String read(){
            if(!open)return "{\"points\":[]}";
            try{
                JSONArray points=new JSONArray();
                points.put(point("demo-stop-a","stop",.003,-.004));
                points.put(point("demo-stop-b","stop",-.004,.002));
                points.put(point("demo-stop-c","stop",.005,.003).put("incident",1).put("incidentEnd",now+1800000));
                points.put(point("demo-gym-blue","gym",-.003,-.005).put("team","mystic").put("slots",2));
                points.put(point("demo-gym-yellow","gym",.006,-.002).put("team","instinct").put("slots",4));
                points.put(point("demo-raid","gym",.001,.005).put("team","valor").put("slots",1)
                    .put("tier","_5").put("egg",false).put("boss",483).put("raidEnd",now+3600000));
                points.put(point("demo-egg","gym",-.006,-.001).put("team","mystic").put("slots",3)
                    .put("tier","_3").put("egg",true).put("raidStart",now+1800000).put("raidEnd",now+5400000));
                return new JSONObject().put("points",points).toString();
            }catch(org.json.JSONException unavailable){return "{\"error\":\"fixture\",\"points\":[]}";}
        }
        private JSONObject point(String id,String kind,double dy,double dx)throws org.json.JSONException{
            return new JSONObject().put("id",id).put("kind",kind).put("lat",LAT+dy).put("lon",LON+dx);
        }
    }
}
