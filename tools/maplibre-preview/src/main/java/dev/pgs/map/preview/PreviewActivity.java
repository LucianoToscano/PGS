package dev.pgs.map.preview;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapLibreMapOptions;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;
import org.maplibre.android.style.layers.CircleLayer;
import org.maplibre.android.style.sources.GeoJsonSource;
import static org.maplibre.android.style.layers.PropertyFactory.*;

/** Standalone visual/SDK acceptance app. No game integration, location permission or account data. */
public final class PreviewActivity extends Activity {
    private MapView mapView;
    private MapLibreMap map;
    private TextView status,coordinates;
    private Button theme;
    private boolean dark,standard,closed,loading;
    private int styleGeneration;
    private LatLng selected = new LatLng(-23.5875,-46.6576);
    private static final String SELECTED_SOURCE="preview-selected", SELECTED_LAYER="preview-pin";

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        if(saved!=null){
            dark=saved.getBoolean("dark");
            standard=saved.getBoolean("standard");
            selected=new LatLng(saved.getDouble("lat",-23.5875),saved.getDouble("lon",-46.6576));
        }
        MapLibre.getInstance(this);
        FrameLayout root = new FrameLayout(this);
        mapView = new MapView(this,MapLibreMapOptions.createFromAttributes(this).textureMode(true));
        root.addView(mapView,new FrameLayout.LayoutParams(-1,-1));
        mapView.onCreate(saved);
        LinearLayout top=panel();
        TextView banner=new TextView(this); banner.setText("PRÉVIA VETORIAL · sem dados do jogo");banner.setTextSize(12);
        top.addView(banner);
        LinearLayout search=new LinearLayout(this);search.setGravity(Gravity.CENTER_VERTICAL);
        Button find=button("Coordenadas");find.setOnClickListener(v->promptCoordinates());
        search.addView(find,new LinearLayout.LayoutParams(0,dp(48),1));
        theme=button("Tema");theme.setOnClickListener(v->{if(map!=null&&!closed){standard=false;dark=!dark;loadStyle();}});
        search.addView(theme,new LinearLayout.LayoutParams(0,dp(48),1));
        Button close=button("×");close.setContentDescription("Fechar prévia");close.setOnClickListener(v->finish());
        search.addView(close,new LinearLayout.LayoutParams(dp(48),dp(48)));
        top.addView(search);
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP);p.setMargins(dp(8),dp(8),dp(8),0);root.addView(top,p);
        LinearLayout side=new LinearLayout(this);side.setOrientation(LinearLayout.VERTICAL);
        addTool(side,"+","Aumentar zoom",()->zoom(1));
        addTool(side,"−","Diminuir zoom",()->zoom(-1));
        addTool(side,"◎","Centralizar seleção",()->center());
        FrameLayout.LayoutParams tools=new FrameLayout.LayoutParams(dp(52),-2,Gravity.RIGHT|Gravity.CENTER_VERTICAL);tools.rightMargin=dp(8);root.addView(side,tools);
        LinearLayout bottom=panel();coordinates=new TextView(this);status=new TextView(this);
        bottom.addView(coordinates);bottom.addView(status);
        LinearLayout row=new LinearLayout(this);
        Button retry=button("Recarregar");retry.setOnClickListener(v->loadStyle());row.addView(retry,new LinearLayout.LayoutParams(0,dp(48),1));
        Button reference=button("Base padrão");reference.setOnClickListener(v->{standard=!standard;loadStyle();});row.addView(reference,new LinearLayout.LayoutParams(0,dp(48),1));
        bottom.addView(row);
        TextView attribution=new TextView(this);attribution.setText(android.text.Html.fromHtml("© <a href=\"https://www.openstreetmap.org/copyright\">OpenStreetMap</a> · <a href=\"https://openmaptiles.org/\">OpenMapTiles</a> · <a href=\"https://openfreemap.org/\">OpenFreeMap</a>",0));attribution.setTextSize(11);attribution.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());bottom.addView(attribution);
        FrameLayout.LayoutParams b=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);b.setMargins(dp(8),0,dp(8),dp(8));root.addView(bottom,b);
        setContentView(root);updateCoordinates();
        status.setText("Carregando cartografia…");
        mapView.addOnDidFailLoadingMapListener(message->{if(!closed){loading=false;status.setText("Mapa indisponível. Recarregue ou use a base padrão.");}});
        mapView.getMapAsync(ready->{
            if(closed)return;
            map=ready;map.getUiSettings().setRotateGesturesEnabled(false);map.getUiSettings().setTiltGesturesEnabled(false);
            map.getUiSettings().setAttributionEnabled(true);
            map.getUiSettings().setAttributionMargins(dp(8),dp(8),dp(8),dp(148));
            map.getUiSettings().setLogoEnabled(true);
            if(saved==null)map.moveCamera(CameraUpdateFactory.newLatLngZoom(selected,14));
            map.addOnMapClickListener(point->{selected=point;updateCoordinates();updatePin();return true;});
            loadStyle();
        });
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout panel(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setPadding(dp(8),dp(5),dp(8),dp(5));GradientDrawable g=new GradientDrawable();g.setColor(0xfff5f9f4);g.setCornerRadius(dp(12));g.setStroke(dp(1),0xffa4c3b7);l.setBackground(g);return l;}
    private Button button(String label){Button b=new Button(this);b.setText(label);b.setAllCaps(false);return b;}
    private void addTool(LinearLayout side,String label,String accessibility,Runnable action){Button b=button(label);b.setTextSize(23);b.setContentDescription(accessibility);b.setOnClickListener(v->action.run());side.addView(b,new LinearLayout.LayoutParams(-1,dp(52)));}
    private void zoom(double by){if(map!=null)map.moveCamera(CameraUpdateFactory.zoomBy(by));}
    private void center(){if(map!=null)map.moveCamera(CameraUpdateFactory.newLatLngZoom(selected,Math.max(14,map.getCameraPosition().zoom)));}
    private void updateCoordinates(){coordinates.setText(String.format(Locale.US,"Seleção: %.6f, %.6f",selected.getLatitude(),selected.getLongitude()));}
    private void promptCoordinates(){
        EditText input=new EditText(this);input.setSingleLine(true);input.setText(String.format(Locale.US,"%.6f, %.6f",selected.getLatitude(),selected.getLongitude()));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Latitude, longitude").setView(input).setNegativeButton("Cancelar",null).setPositiveButton("Mostrar",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{String[] p=input.getText().toString().trim().split(",",-1);if(p.length!=2)throw new IllegalArgumentException();
                double lat=Double.parseDouble(p[0].trim()),lon=Double.parseDouble(p[1].trim());
                if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>85.05112878||Math.abs(lon)>180)throw new IllegalArgumentException();
                selected=new LatLng(lat,lon);updateCoordinates();center();updatePin();dialog.dismiss();
            }catch(RuntimeException invalid){input.setError("Use latitude, longitude válidas (ponto decimal)");}
        }));dialog.show();
    }
    private String pinJson(){return String.format(Locale.US,"{\"type\":\"Feature\",\"properties\":{},\"geometry\":{\"type\":\"Point\",\"coordinates\":[%.9f,%.9f]}}",selected.getLongitude(),selected.getLatitude());}
    private void updatePin(){if(map==null||loading||closed)return;Style s=map.getStyle();if(s!=null){GeoJsonSource source=s.getSourceAs(SELECTED_SOURCE);if(source!=null)source.setGeoJson(pinJson());}}
    private String readAsset(String name)throws Exception{try(InputStream in=getAssets().open(name);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toString(StandardCharsets.UTF_8.name());}}
    private void loadStyle(){
        if(map==null||closed)return;
        int generation=++styleGeneration;loading=true;
        theme.setText(dark&&!standard?"Tema: escuro":standard?"Tema":"Tema: claro");
        status.setText("Carregando cartografia…");
        try{
            Style.Builder builder=standard?new Style.Builder().fromUri("https://tiles.openfreemap.org/styles/liberty"):
                new Style.Builder().fromJson(readAsset(dark?"dark.json":"light.json"));
            map.setStyle(builder,s->{
                if(closed||generation!=styleGeneration)return;
                try{
                    s.addSource(new GeoJsonSource(SELECTED_SOURCE,pinJson()));
                    s.addLayer(new CircleLayer(SELECTED_LAYER,SELECTED_SOURCE).withProperties(circleColor(0xffe84c4c),circleRadius(7f),circleStrokeColor(Color.WHITE),circleStrokeWidth(2f)));
                    loading=false;status.setText(standard?"Base padrão · selecione um ponto":"Estilo vetorial carregado · selecione um ponto");
                }catch(RuntimeException error){loading=false;status.setText("Falha ao criar marcador. Recarregue.");}
            });
        }catch(Exception error){loading=false;status.setText("Estilo indisponível. Use a base padrão.");}
    }
    @Override public void onStart(){super.onStart();mapView.onStart();}
    @Override public void onResume(){super.onResume();mapView.onResume();}
    @Override public void onPause(){mapView.onPause();super.onPause();}
    @Override public void onStop(){mapView.onStop();super.onStop();}
    @Override public void onLowMemory(){super.onLowMemory();if(mapView!=null)mapView.onLowMemory();}
    @Override public void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);mapView.onSaveInstanceState(out);out.putBoolean("dark",dark);out.putBoolean("standard",standard);out.putDouble("lat",selected.getLatitude());out.putDouble("lon",selected.getLongitude());}
    @Override public void onDestroy(){closed=true;++styleGeneration;if(mapView!=null)mapView.onDestroy();map=null;super.onDestroy();}
}
