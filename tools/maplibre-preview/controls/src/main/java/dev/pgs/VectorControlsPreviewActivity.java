package dev.pgs;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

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
            new MapReviewPreview.DemoPoints());
    }
    private void message(String text){Toast.makeText(this,text,Toast.LENGTH_SHORT).show();}
}
