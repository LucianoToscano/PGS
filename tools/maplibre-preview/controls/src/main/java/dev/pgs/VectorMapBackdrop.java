package dev.pgs;

import android.app.Activity;
import android.graphics.PointF;
import android.view.View;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapLibreMapOptions;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;

/** Optional MapLibre background. The existing Canvas owns every interaction and marker. */
public final class VectorMapBackdrop implements MapBackdrop {
    private final Activity owner;
    private final MapView view;
    private final Runnable changed;
    private MapLibreMap map;
    private boolean started,resumed,closed,styleLoaded,cameraRequested,ready;
    private int styleGeneration,width,height;
    private double cx,cy,world;
    private String message="Aguardando mapa vetorial — raster";
    private final Runnable slow=()->{if(!closed&&!ready)state(false,"Vetorial ainda não disponível — raster");};

    public VectorMapBackdrop(Activity owner,Runnable changed){
        if(!MapBackdrop.previewAllowed(owner))throw new IllegalArgumentException("Preview only");
        this.owner=owner;this.changed=changed;
        MapLibre.getInstance(owner);
        view=new MapView(owner,MapLibreMapOptions.createFromAttributes(owner).textureMode(true));
        view.setClickable(false);view.setFocusable(false);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        view.onCreate(null);
        view.addOnDidFailLoadingMapListener(error->{if(!closed){cameraRequested=false;state(false,"Falha na cartografia vetorial — raster");}});
        view.addOnDidFinishRenderingFrameListener((boolean fully,double encoding,double rendering)->{
            if(closed||!styleLoaded||!cameraRequested||!fully)return;
            if(aligned()){
                view.removeCallbacks(slow);
                state(true,"Mapa vetorial · coordenadas alinhadas");
            }else state(false,"Projeção não alinhada — raster");
        });
        view.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(r-l!=or-ol||b-t!=ob-ot)applyCamera();
        });
    }

    @Override public View view(){return view;}
    @Override public void start(){
        if(closed||started)return;
        view.onStart();started=true;view.onResume();resumed=true;
        view.getMapAsync(readyMap->{
            if(closed)return;
            map=readyMap;
            map.getUiSettings().setAllGesturesEnabled(false);
            map.getUiSettings().setCompassEnabled(false);
            // Attribution is always visible in the existing map dialog, including fallback.
            map.getUiSettings().setAttributionEnabled(false);
            map.getUiSettings().setLogoEnabled(false);
            loadStyle();
        });
    }
    private String styleJson()throws Exception{
        try(InputStream in=owner.getAssets().open(MapTheme.dark()?"dark.json":"light.json");
            ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[4096];int n;
            while((n=in.read(b))!=-1){if(out.size()+n>262144)throw new IllegalStateException("Style size");out.write(b,0,n);}
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
    private void loadStyle(){
        if(closed||map==null)return;
        int generation=++styleGeneration;
        styleLoaded=false;cameraRequested=false;
        state(false,"Carregando cartografia vetorial — raster");
        view.removeCallbacks(slow);view.postDelayed(slow,15000);
        try{
            map.setStyle(new Style.Builder().fromJson(styleJson()),style->{
                if(closed||generation!=styleGeneration)return;
                styleLoaded=true;applyCamera();
            });
        }catch(Exception|LinkageError|OutOfMemoryError unavailable){
            state(false,"Estilo vetorial indisponível — raster");
        }
    }
    @Override public void viewport(double centerX,double centerY,double worldPixels,int w,int h){
        if(closed)return;
        if(cx==centerX&&cy==centerY&&world==worldPixels&&width==w&&height==h)return;
        cx=centerX;cy=centerY;world=worldPixels;width=w;height=h;
        cameraRequested=false;
        state(false,"Aguardando quadro vetorial — raster");
        applyCamera();
    }
    private void applyCamera(){
        if(closed||!styleLoaded||map==null)return;
        double z=MapViewportAlignment.vectorZoom(world,view.getPixelRatio());
        if(!MapViewportAlignment.supported(z,width,height)){
            cameraRequested=false;
            state(false,"Zoom global — mapa raster");
            return;
        }
        if(view.getWidth()!=width||view.getHeight()!=height){
            cameraRequested=false;
            state(false,"Aguardando tamanho da tela — raster");
            return;
        }
        try{
            cameraRequested=false;
            state(false,"Aguardando quadro vetorial — raster");
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(MapProjection.latitude(cy),MapProjection.longitude(cx)),z));
            cameraRequested=true;
            view.removeCallbacks(slow);view.postDelayed(slow,15000);
        }catch(RuntimeException|LinkageError|OutOfMemoryError unavailable){
            cameraRequested=false;
            state(false,"Câmera vetorial indisponível — raster");
        }
    }
    private boolean aligned(){
        if(map==null||view.getWidth()!=width||view.getHeight()!=height)return false;
        double[][] samples=MapViewportAlignment.samples(cx,cy,world,width,height);
        if(samples.length!=3)return false;
        try{
            for(double[] sample:samples){
                PointF p=map.getProjection().toScreenLocation(new LatLng(sample[0],sample[1]));
                if(p==null||!MapViewportAlignment.close(sample[2],sample[3],p.x,p.y))return false;
            }
            return true;
        }catch(RuntimeException|LinkageError unavailable){return false;}
    }
    private void state(boolean next,String detail){
        if(ready==next&&message.equals(detail))return;
        ready=next;message=detail;
        if(!closed)changed.run();
    }
    @Override public boolean ready(){return ready&&!closed;}
    @Override public String status(){return message;}
    @Override public void retry(){if(!closed)loadStyle();}
    @Override public void close(){
        if(closed)return;
        closed=true;ready=false;++styleGeneration;view.removeCallbacks(slow);
        if(resumed)try{view.onPause();}catch(RuntimeException|LinkageError ignored){}
        if(started)try{view.onStop();}catch(RuntimeException|LinkageError ignored){}
        try{view.onDestroy();}catch(RuntimeException|LinkageError ignored){}
        map=null;
    }
}
