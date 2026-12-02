package dev.pgs;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;

/** Real map controls, synthetic data only. No game connection or location modification. */
public final class VectorControlsPreviewActivity extends Activity {
    private static final double LAT=-23.5875,LON=-46.6576;

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        I18nAndroid.init(getApplication());
        // Isolated process-local coordinates for the blue dot; no transport or GPS API.
        Control.engine.position(LAT,LON);
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);
        int p=SettingsUi.dp(this,20);layout.setPadding(p,p,p,p);
        TextView title=new TextView(this);title.setText("PGS · homologação visual do mapa");title.setTextSize(23);layout.addView(title);
        TextView info=new TextView(this);
        info.setText("Prévia do diálogo real do mapa. Não se conecta ao jogo. Os pontos são fictícios. Ative Stops, Gyms ou Raids e, em Filtros, Mapa vetorial leve ou MapLibre Native (prévia). OpenFreeMap recebe a área exibida. Ações de movimento são apenas demonstrações.");
        info.setTextSize(15);layout.addView(info);
        for(boolean dark:new boolean[]{false,true}){
            Button open=new Button(this);open.setText(dark?"Abrir mapa — tema escuro":"Abrir mapa — tema claro");open.setAllCaps(false);
            open.setOnClickListener(v->openMap(dark));layout.addView(open);
        }
        setContentView(layout);
    }
    private void openMap(boolean dark){
        Control.setDarkTheme(dark);
        WorldMapDialog.showVectorPreview(this,LAT,LON,
            (lat,lon)->{message("Destino demonstrativo confirmado — nenhuma localização alterada.");return false;},
            (lat,lon)->{message("Caminhada demonstrativa — nenhuma localização alterada.");return false;},
            (points,loop)->{message("Rota demonstrativa — nenhum movimento iniciado.");return false;},
            new DemoPoints());
    }
    private void message(String text){Toast.makeText(this,text,Toast.LENGTH_SHORT).show();}
    private static final class DemoPoints implements MapPoiLayer.Snapshots{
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
                points.put(point("demo-stop-c","stop",.005,.003));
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
