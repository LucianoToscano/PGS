package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Rect;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.CheckBox;
import org.json.JSONObject;
import android.os.Handler;
import android.os.Looper;
import android.text.Html;
import android.text.InputFilter;
import android.text.InputType;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.text.TextUtils;
import android.graphics.ColorMatrixColorFilter;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** In-activity map picker. Merely browsing/selecting does not change location. */
public final class WorldMapDialog {
    /**
     * A GPX route imported or picked for the route builder. The system file picker pauses the host
     * and dismisses this dialog, so the choice is stashed here and restored as the draft when the
     * route builder is reopened. Cleared when the route is started or the draft is cleared.
     */
    static volatile GpxRoute pendingRoute;

    /**
     * How the walking route's stops are numbered on the map: a GPX route started part-way keeps its own
     * stop numbers. Valid only for the engine route generation it was noted for.
     */
    private static volatile long numberedGeneration;
    private static volatile int numberedFirst, numberedTotal;
    /** Called right after a route is handed to the engine: its first stop is stop {@code first+1} of {@code total}. */
    static void noteRouteStart(int first, int total) {
        numberedFirst=first; numberedTotal=total; numberedGeneration=Control.engine.routeGeneration();
    }
    /** The 1-based stop number shown for the engine route's index {@code i}. */
    static int shownStop(MotionEngine.RouteSnapshot route, int i) {
        if(route.generation!=numberedGeneration||numberedTotal<=0)return i+1;
        return (numberedFirst+i)%numberedTotal+1;
    }
    static int shownTotal(MotionEngine.RouteSnapshot route) {
        return route.generation==numberedGeneration&&numberedTotal>0?numberedTotal:route.points.length;
    }

    public interface DestinationListener {
        /** Return true after applying the destination, or false to keep the picker open. */
        boolean onDestination(double latitude, double longitude);
    }
    public interface RouteListener {
        /** Coordinates are copied in visit order; loop repeats from the first stop. Return true only after accepting the route. */
        boolean onRoute(double[][] waypoints, boolean loop);
    }

    public static AlertDialog show(Activity activity, double latitude, double longitude, DestinationListener listener) {
        return show(activity, latitude, longitude, listener, null);
    }

    public static AlertDialog show(Activity activity, double latitude, double longitude, DestinationListener listener, DestinationListener walk) {
        return show(activity,latitude,longitude,listener,walk,null);
    }

    public static AlertDialog show(Activity activity, double latitude, double longitude, DestinationListener listener, DestinationListener walk, RouteListener route) {
        return showInternal(activity,latitude,longitude,listener,walk,route,null);
    }

    /** Test data are accepted only by the separately packaged controls preview. */
    static AlertDialog showVectorPreview(Activity activity,double latitude,double longitude,DestinationListener listener,DestinationListener walk,RouteListener route,MapPoiLayer.Snapshots demo) {
        if(!MapReviewPreview.allowed(activity)||demo==null||!demo.demo())throw new IllegalArgumentException("Preview-only map");
        return showInternal(activity,latitude,longitude,listener,walk,route,demo);
    }
    private static AlertDialog showInternal(Activity activity,double latitude,double longitude,DestinationListener listener,DestinationListener walk,RouteListener route,MapPoiLayer.Snapshots demo) {
        if (!Double.isFinite(latitude) || !Double.isFinite(longitude) || latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180)
            throw new IllegalArgumentException("Invalid map coordinates");
        Context ui = MapTheme.wrap(activity); // themed chrome; the map view itself keeps the real Activity
        FrameLayout root = new FrameLayout(ui);
        TextView hint = label(ui, I18n.t("Blue dot: you. Red pin: destination. Drag to pan; pinch to zoom."), 12);
        TextView selected = label(ui, "", 13);
        selected.setSingleLine(true); selected.setEllipsize(TextUtils.TruncateAt.END);
        TextView attribution = label(ui, "", 10);
        attribution.setGravity(Gravity.RIGHT);
        attribution.setText(Html.fromHtml("© <a href=\"https://www.openstreetmap.org/copyright\">OpenStreetMap contributors</a>", Html.FROM_HTML_MODE_LEGACY));
        attribution.setMovementMethod(LinkMovementMethod.getInstance());
        TextView status = label(ui, I18n.t("Loading map…"), 11);
        TextView coverage = label(ui, demo==null?I18n.t("Nearby locations loaded by the game"):"Dados demonstrativos — não são dados do jogo", 11);
        MapView map = new MapView(activity, latitude, longitude, selected, status, demo);
        root.addView(map, new FrameLayout.LayoutParams(-1, -1));
        // Map fills the complete safe viewport. Controls are siblings above it, not measured against its height.
        RelativeLayout overlay = new RelativeLayout(ui);
        overlay.setClickable(false);
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        int margin = dp(activity, 6);
        LinearLayout top = new LinearLayout(ui); top.setOrientation(LinearLayout.VERTICAL);
        top.setId(View.generateViewId());
        RelativeLayout.LayoutParams topParams = new RelativeLayout.LayoutParams(-1, -2);
        topParams.addRule(RelativeLayout.ALIGN_PARENT_TOP); topParams.setMargins(margin, margin, margin, 0);
        overlay.addView(top, topParams);
        LinearLayout searchRow = new LinearLayout(ui);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        Button search = button(ui, I18n.t("Search places, addresses or coordinates"));
        search.setSingleLine(true); search.setEllipsize(TextUtils.TruncateAt.END);
        search.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        search.setText("⌕  "+I18n.t("Search places, addresses or coordinates"));
        search.setContentDescription(I18n.t("Search places, addresses or coordinates"));
        searchRow.addView(search, new LinearLayout.LayoutParams(0, dp(activity, 48), 1));
        Button filters = button(ui, I18n.t("Filters"));
        filters.setMinHeight(dp(activity, 48));
        filters.setContentDescription(I18n.t("Filters"));
        searchRow.addView(filters, new LinearLayout.LayoutParams(dp(activity, 76), dp(activity, 48)));
        Button close = button(ui, "×"); close.setTextSize(22); close.setContentDescription(I18n.t("Close"));
        searchRow.addView(close, new LinearLayout.LayoutParams(dp(activity, 48), dp(activity, 48)));
        top.addView(searchRow);
        final AlertDialog[] searchDialog = {null}, hotspotsDialog = {null}, cooldownDialog = {null};
        search.setOnClickListener(v -> {
            if(searchDialog[0]!=null && searchDialog[0].isShowing()) return;
            searchDialog[0]=MapSearchDialog.show(activity, MapProjection.latitude(map.centerY),
                MapProjection.longitude(map.centerX), (lat,lon) -> map.select(lat,lon));
        });
        // Keep the three existing nearby layers accessible as compact chips, with advanced filters collapsible.
        LinearLayout poiRow = new LinearLayout(ui);
        SharedPreferences preferences=AccountProfiles.preferences(activity,"pgs-map");
        String[] names={"Stops","Gyms","Raids","Team GO Rocket"};
        for(int i=0;i<names.length;i++){
            final int bit=1<<i; CheckBox toggle=new CheckBox(ui);toggle.setText(I18n.t(names[i]));toggle.setTextSize(13);
            toggle.setMinHeight(dp(activity, 48)); toggle.setSingleLine(true);
            boolean enabled=preferences.getBoolean(names[i],false);if(enabled)map.setPoiLayer(bit,true);toggle.setChecked(enabled);
            final String key=names[i], title=I18n.t(names[i]);
            styleMapChip(toggle,title);
            toggle.setOnCheckedChangeListener((b,on)->{styleMapChip(toggle,title);map.setPoiLayer(bit,on);preferences.edit().putBoolean(key,on).apply();map.refreshPois();});
            LinearLayout.LayoutParams chipParams=new LinearLayout.LayoutParams(-2,dp(activity,48));
            chipParams.rightMargin=dp(activity,4);poiRow.addView(toggle,chipParams);
        }
        android.widget.HorizontalScrollView chips = new android.widget.HorizontalScrollView(ui);
        chips.setHorizontalScrollBarEnabled(false); chips.setFillViewport(false); chips.addView(poiRow);
        top.addView(chips);
        Button nearby=button(ui,mapText("Nearby resources","Recursos próximos"));
        nearby.setContentDescription(mapText("List loaded nearby resources","Listar recursos próximos carregados"));
        nearby.setMinHeight(dp(ui,48));poiRow.addView(nearby,new LinearLayout.LayoutParams(-2,dp(ui,48)));
        nearby.setOnClickListener(v->map.poiLayer.openNearby(map.referenceLatitude(),map.referenceLongitude(),p->map.revealPoi(p)));
        LinearLayout layers=new LinearLayout(ui); layers.setOrientation(LinearLayout.VERTICAL);
        LinearLayout gridRow=new LinearLayout(ui); layers.addView(gridRow);
        String[] gridLabels={"S2 L14 (blue)","S2 L17 (orange)"};
        for(int i=0;i<gridLabels.length;i++){
            final int level=i==0?14:17; final String key="s2Grid"+level;
            CheckBox toggle=new CheckBox(ui); toggle.setText(I18n.t(gridLabels[i])); toggle.setTextSize(13);
            boolean enabled=preferences.getBoolean(key,false); toggle.setChecked(enabled); map.setGridLayer(level,enabled);
            toggle.setOnCheckedChangeListener((b,on)->{map.setGridLayer(level,on);preferences.edit().putBoolean(key,on).apply();});
            gridRow.addView(toggle,new LinearLayout.LayoutParams(0,-2,1));
        }
        layers.addView(label(ui,I18n.t("S2 grid only. Zoom in if lines are hidden."),12));
        CheckBox classic = new CheckBox(ui); classic.setText(mapText("Classic map","Mapa clássico")); classic.setMinHeight(dp(activity,48));
        boolean classicStyle=preferences.getBoolean("classicMapStyle",false);
        classic.setChecked(classicStyle); map.setClassicStyle(classicStyle);
        layers.addView(classic);
        TextView vectorStatus=label(ui,"",11);
        CheckBox lightweight=new CheckBox(ui);lightweight.setText(mapText("Pokémon GO style (experimental)","Estilo Pokémon GO (experimental)"));
        lightweight.setMinHeight(dp(activity,48));layers.addView(lightweight);
        layers.addView(label(ui,mapText("OpenFreeMap receives the viewed map area. Raster is the fallback.","OpenFreeMap recebe a área visualizada. Se falhar, o mapa raster retorna."),11));
        final CheckBox nativeVector=MapBackdrop.previewAllowed(activity)?new CheckBox(ui):null;
        if(nativeVector!=null){
            nativeVector.setText("MapLibre Native (prévia)");nativeVector.setMinHeight(dp(activity,48));layers.addView(nativeVector);
            nativeVector.setOnCheckedChangeListener((b,on)->{
                if(on){lightweight.setChecked(false);classic.setChecked(false);}
                map.setVectorEnabled(on,activity,root,attribution,vectorStatus);
            });
        }
        classic.setOnCheckedChangeListener((b,on)->{
            if(on){lightweight.setChecked(false);if(nativeVector!=null)nativeVector.setChecked(false);}
            preferences.edit().putBoolean("classicMapStyle",on).apply();map.setClassicStyle(on);
        });
        lightweight.setOnCheckedChangeListener((b,on)->{
            if(on){classic.setChecked(false);if(nativeVector!=null)nativeVector.setChecked(false);}
            preferences.edit().putBoolean("lightweightVector",on).apply();
            map.setLightweightEnabled(on,activity,attribution,vectorStatus);
        });
        lightweight.setChecked(!classicStyle&&preferences.getBoolean("lightweightVector",false));
        CappedScroll advanced = new CappedScroll(ui);
        advanced.addView(layers); advanced.setVisibility(View.GONE); top.addView(advanced);
        filters.setOnClickListener(v -> {
            boolean open = advanced.getVisibility() != View.VISIBLE;
            advanced.setVisibility(open ? View.VISIBLE : View.GONE);
            filters.setText(I18n.t(open ? "Close" : "Filters"));
            filters.setContentDescription(I18n.t("Filters") + (open ? " — " + I18n.t("Close") : ""));
            filters.setSelected(open);
        });
        LinearLayout bottom=new LinearLayout(ui); bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setId(View.generateViewId());
        RelativeLayout.LayoutParams bottomParams=new RelativeLayout.LayoutParams(-1,-2);
        bottomParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM); bottomParams.setMargins(margin,0,margin,margin);
        overlay.addView(bottom,bottomParams);
        // Attribution remains visible for either raster palette; status describes game-loaded coverage.
        LinearLayout coordinateRow=new LinearLayout(ui);coordinateRow.setGravity(Gravity.CENTER_VERTICAL);
        selected.setSingleLine(false);selected.setMaxLines(2);
        coordinateRow.addView(selected,new LinearLayout.LayoutParams(0,-2,1));
        Button copySelected=button(ui,mapText("Copy","Copiar"));
        copySelected.setContentDescription(mapText("Copy selected coordinates without moving the map","Copiar coordenadas selecionadas sem mover o mapa"));
        coordinateRow.addView(copySelected,new LinearLayout.LayoutParams(dp(ui,72),dp(ui,48)));
        copySelected.setOnClickListener(v->CoordinateClipboard.copy(activity,map.latitude,map.longitude,I18n.t("Pin location copied")));
        bottom.addView(coordinateRow); bottom.addView(coverage); map.setPoiStatus(coverage);
        MapPoiCard poiCard=new MapPoiCard(activity,ui,root,top,bottom,map,preferences);
        map.poiLayer.setSelectionChanged(poiCard::update);
        bottom.addView(status);
        bottom.addView(vectorStatus);
        LinearLayout decision=new LinearLayout(ui);
        Button action=button(ui,I18n.t("Teleport"));
        Button walkButton=walk==null?null:button(ui,I18n.t("Walk here"));
        Button more=button(ui,mapText("More","Mais"));
        decision.addView(action,new LinearLayout.LayoutParams(0,dp(activity,48),1));
        if(walkButton!=null)decision.addView(walkButton,new LinearLayout.LayoutParams(0,dp(activity,48),1));
        decision.addView(more,new LinearLayout.LayoutParams(dp(activity,64),dp(activity,48)));
        bottom.addView(decision);
        CappedScroll detailsScroll=new CappedScroll(ui); detailsScroll.setVisibility(View.GONE);
        LinearLayout details=new LinearLayout(ui);details.setOrientation(LinearLayout.VERTICAL);
        detailsScroll.addView(details); bottom.addView(detailsScroll);
        details.addView(hint);
        Button hotspots=button(ui,I18n.t("Hotspots")); details.addView(hotspots,new LinearLayout.LayoutParams(-1,dp(activity,48)));
        hotspots.setOnClickListener(v -> {
            if(hotspotsDialog[0]!=null && hotspotsDialog[0].isShowing())return;
            hotspotsDialog[0]=HotspotsDialog.show(activity,spot->{map.select(spot.latitude,spot.longitude);});
        });
        LinearLayout copyRow = new LinearLayout(ui);
        Button current=button(ui,I18n.t("Copy my location")), pin=button(ui,I18n.t("Copy pin location"));
        current.setContentDescription(mapText("Copy current coordinates","Copiar coordenadas atuais"));
        pin.setContentDescription(mapText("Copy selected coordinates","Copiar coordenadas selecionadas"));
        current.setOnClickListener(v -> {
            double lat=map.referenceLatitude(),lon=map.referenceLongitude();
            if(!Double.isFinite(lat)||!Double.isFinite(lon)){Toast.makeText(activity,mapText("Location unavailable","Localização indisponível"),Toast.LENGTH_SHORT).show();return;}
            CoordinateClipboard.copy(activity,lat,lon,I18n.t("Your location copied"));
        });
        pin.setOnClickListener(v -> {CoordinateClipboard.copy(activity,map.latitude,map.longitude,I18n.t("Pin location copied"));});
        copyRow.addView(current,new LinearLayout.LayoutParams(0,dp(activity,48),1));
        copyRow.addView(pin,new LinearLayout.LayoutParams(0,dp(activity,48),1));
        details.addView(copyRow);
        LinearLayout actions = new LinearLayout(ui);
        Button globe=button(ui,I18n.t("World")), center=button(ui,I18n.t("Selected")), retry=button(ui,I18n.t("Retry"));
        Button gpx=route==null?null:button(ui,I18n.t("GPX"));
        if(gpx!=null){gpx.setContentDescription(I18n.t("Save, import, or export a GPX route"));gpx.setVisibility(View.GONE);}
        for(Button b:gpx==null?new Button[]{globe,center,retry}:new Button[]{globe,center,retry,gpx})actions.addView(b,new LinearLayout.LayoutParams(0,dp(activity,48),1));
        globe.setOnClickListener(v -> map.worldView());center.setOnClickListener(v -> map.centerSelection());retry.setOnClickListener(v -> map.retry());
        details.addView(actions,0);
        CheckBox loop=new CheckBox(ui);loop.setText(I18n.t("Loop route"));loop.setTextSize(13);
        loop.setContentDescription(I18n.t("Repeat the route from the first stop after the last"));loop.setVisibility(View.GONE);
        LinearLayout routeTools=new LinearLayout(ui);routeTools.setGravity(Gravity.CENTER_VERTICAL);
        routeTools.addView(loop,new LinearLayout.LayoutParams(0,dp(activity,48),1));
        Button clearRoute=button(ui,I18n.t("Clear route"));clearRoute.setContentDescription(I18n.t("Clear all stops from the route draft"));
        clearRoute.setVisibility(View.GONE);routeTools.addView(clearRoute,new LinearLayout.LayoutParams(dp(activity,112),dp(activity,48)));
        details.addView(routeTools,1);
        bottom.addView(attribution);
        // Floating tools scroll within the space between the two overlays, including in landscape.
        ScrollView toolScroll=new ScrollView(ui);toolScroll.setVerticalScrollBarEnabled(false);
        RelativeLayout.LayoutParams toolParams=new RelativeLayout.LayoutParams(dp(activity,58),-2);
        toolParams.addRule(RelativeLayout.BELOW,top.getId());toolParams.addRule(RelativeLayout.ABOVE,bottom.getId());
        toolParams.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);toolParams.setMargins(0,margin,margin,margin);
        overlay.addView(toolScroll,toolParams);
        LinearLayout tools=new LinearLayout(ui);tools.setOrientation(LinearLayout.VERTICAL);
        toolScroll.setFillViewport(true);toolScroll.addView(tools);
        tools.setGravity(Gravity.BOTTOM);
        Button saved=mapTool(ui,tools,"☆",I18n.t("Favorites"));
        saved.setTextSize(24);
        Button routeMode=mapTool(ui,tools,I18n.t("Route"),I18n.t("Open route builder"));
        routeMode.setVisibility(route==null?View.GONE:View.VISIBLE);
        Button routeShortcut=button(ui,I18n.t("Route"));routeShortcut.setVisibility(route==null?View.GONE:View.VISIBLE);
        details.addView(routeShortcut,new LinearLayout.LayoutParams(-1,dp(activity,48)));
        Button locate=mapTool(ui,tools,"◎",mapText("My location","Minha localização"));locate.setTextSize(24);
        locate.setOnClickListener(v -> map.centerCurrentLocation());
        Button plus=mapTool(ui,tools,"+",mapText("Zoom in","Aumentar zoom"));plus.setTextSize(24);plus.setOnClickListener(v -> map.zoom(1));
        Button minus=mapTool(ui,tools,"−",mapText("Zoom out","Diminuir zoom"));minus.setTextSize(24);minus.setOnClickListener(v -> map.zoom(-1));
        map.refreshPois();
        PlaceUi places=new PlaceUi(activity,ui,map,saved);
        saved.setOnClickListener(v -> places.openLibrary());
        RouteUi routes=route==null?null:new RouteUi(activity,ui,map,routeMode,hint,globe,center,retry,gpx,clearRoute,loop,route,walk!=null,action,walkButton,more,detailsScroll);
        places.routeUi=routes;
        if(routes!=null){routes.reopen=()->showInternal(activity,map.latitude,map.longitude,listener,walk,route,demo);routes.teleport=listener;routeShortcut.setOnClickListener(v -> routes.toggleEditing());}
        more.setOnClickListener(v -> {
            if(routes!=null&&routes.editing){routes.toggleEditing();return;}
            boolean open=detailsScroll.getVisibility()!=View.VISIBLE;
            detailsScroll.setVisibility(open?View.VISIBLE:View.GONE);more.setText((open?I18n.t("Close"):mapText("More","Mais")));
        });
        AlertDialog dialog=new AlertDialog.Builder(ui).create();
        dialog.setView(root,0,0,0,0);
        close.setOnClickListener(v -> dialog.dismiss());
        places.teleport = (lat, lon) -> { if (!listener.onDestination(lat, lon)) return false; dialog.dismiss(); return true; };
        if (walk != null) places.walk = (lat, lon) -> { if (!walk.onDestination(lat, lon)) return false; dialog.dismiss(); return true; };
        map.poiLayer.setDestinationActions(walk == null ? null : (lat, lon) -> {
            if (!walk.onDestination(lat, lon)) return false;
            dialog.dismiss(); return true;
        }, (latitudePoi, longitudePoi) -> {
            if (cooldownDialog[0] != null && cooldownDialog[0].isShowing()) return false;
            cooldownDialog[0] = TeleportDialog.confirm(activity, latitudePoi, longitudePoi, (lat, lon) -> {
                if (!listener.onDestination(lat, lon)) return false;
                dialog.dismiss(); return true;
            });
            return false; // Keep details visible if the cooldown confirmation is cancelled.
        });
        DialogLifecycle.bind(activity, dialog, () -> { if(hotspotsDialog[0]!=null)hotspotsDialog[0].dismiss(); if(cooldownDialog[0]!=null)cooldownDialog[0].dismiss(); if(searchDialog[0]!=null)searchDialog[0].dismiss(); if(routes!=null)routes.close(); places.close(); poiCard.close(); map.close(); });
        dialog.setOnShowListener(d -> {
            MapTheme.fullScreen(dialog);
            // Independent floating surfaces keep the cartography visible between controls.
            top.setBackgroundColor(Color.TRANSPARENT);
            stylePanel(advanced); stylePanel(bottom); MapTheme.style(tools); tools.setBackgroundColor(Color.TRANSPARENT);
            for(Button b:new Button[]{search,filters,saved,routeMode,locate,plus,minus,close,nearby})styleFloatingButton(b);
            search.setPadding(dp(ui,14),0,dp(ui,12),0);
            if(routes!=null)routes.attach(dialog);
            action.setOnClickListener(v -> {
                if(routes!=null && routes.editing) { routes.start(); return; }
                if(cooldownDialog[0]!=null && cooldownDialog[0].isShowing())return;
                cooldownDialog[0]=TeleportDialog.confirm(activity,map.latitude,map.longitude,(lat,lon)->{
                    if(!listener.onDestination(lat,lon))return false;
                    dialog.dismiss();return true;
                });
            });
            if (walkButton != null) walkButton.setOnClickListener(v -> {
                if (walk.onDestination(map.latitude, map.longitude)) dialog.dismiss();
            });
        });
        dialog.show();
        return dialog;
    }

    private static String mapText(String en,String pt) { return "pt-BR".equals(I18n.language())?pt:I18n.t(en); }
    private static int dp(Context c, float value) { return Math.round(value * c.getResources().getDisplayMetrics().density); }
    private static TextView label(Context c, String text, int size) { TextView v = new TextView(c); v.setText(text); v.setTextSize(size); return v; }
    private static Button button(Context c, String text) { Button b = new Button(c); b.setText(text); b.setAllCaps(false); b.setTextSize(13); b.setPadding(0, 0, 0, 0); return b; }

    private static Button mapTool(Context ui,LinearLayout tools,String text,String description) {
        Button b=button(ui,text);b.setContentDescription(description);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,dp(ui,48));
        params.topMargin=dp(ui,4);tools.addView(b,params);return b;
    }
    private static void stylePanel(View v) {
        MapTheme.style(v);
        v.setBackground(SettingsUi.shape(v.getContext(),SettingsUi.surface(),14,SettingsUi.border()));
        v.setPadding(dp(v.getContext(),5),dp(v.getContext(),3),dp(v.getContext(),5),dp(v.getContext(),3));
    }
    /** Retain a real checked/accessibility state while drawing compact rounded filter capsules. */
    private static void styleMapChip(CheckBox chip,String title){
        Context ui=chip.getContext();boolean checked=chip.isChecked(),dark=MapTheme.dark();
        int fill=checked?(dark?0xff85cec8:0xff0d716e):(dark?0xff202a30:0xfffcffff);
        int ink=checked?(dark?0xff123e43:Color.WHITE):(dark?0xffe4eeee:0xff263a40);
        int border=checked?fill:(dark?0xff536268:0xffd9e2e2);
        chip.setButtonDrawable((android.graphics.drawable.Drawable)null);
        chip.setText((checked?"✓ ":"○ ")+title);
        chip.setContentDescription(title);
        chip.setGravity(Gravity.CENTER);
        chip.setBackground(SettingsUi.ripple(SettingsUi.shape(ui,fill,24,border)));
        chip.setPadding(dp(ui,12),0,dp(ui,12),0);
        chip.setTextColor(ink);
        chip.setMinWidth(dp(ui,48));
    }
    private static void styleFloatingButton(Button b) {
        b.setBackground(SettingsUi.ripple(SettingsUi.shape(b.getContext(),SettingsUi.raised(),24,SettingsUi.border())));
        b.setTextColor(SettingsUi.textColors());
    }
    /** Advanced controls scroll rather than consuming the whole map on short displays. */
    private static final class CappedScroll extends ScrollView {
        CappedScroll(Context c){super(c);setFillViewport(false);}
        @Override protected void onMeasure(int w,int h) {
            int cap=Math.max(dp(getContext(),48),Math.min(dp(getContext(),168),getResources().getDisplayMetrics().heightPixels/5));
            if(MeasureSpec.getMode(h)!=MeasureSpec.UNSPECIFIED)cap=Math.min(cap,MeasureSpec.getSize(h));
            super.onMeasure(w,MeasureSpec.makeMeasureSpec(cap,MeasureSpec.AT_MOST));
        }
    }

    /** Contextual card uses the same snapshot, never applies a destination by selection. */
    private static final class MapPoiCard {
        final Activity activity;final Context ui;final FrameLayout root;final View top;final LinearLayout bottom,card;
        final MapView map;final SharedPreferences prefs;final TextView title,body;final Button mode;
        boolean near,closed;
        MapPoiCard(Activity activity,Context ui,FrameLayout root,View top,LinearLayout bottom,MapView map,SharedPreferences prefs){
            this.activity=activity;this.ui=ui;this.root=root;this.top=top;this.bottom=bottom;this.map=map;this.prefs=prefs;
            near=prefs.getBoolean("nearPoiCard",false);card=new LinearLayout(ui);card.setOrientation(LinearLayout.VERTICAL);
            LinearLayout header=new LinearLayout(ui);header.setGravity(Gravity.CENTER_VERTICAL);
            title=label(ui,"",14);title.setMaxLines(1);title.setEllipsize(TextUtils.TruncateAt.END);title.setTypeface(null,android.graphics.Typeface.BOLD);
            header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
            mode=button(ui,"");mode.setContentDescription(mapText("Change card position","Mudar posição do cartão"));
            header.addView(mode,new LinearLayout.LayoutParams(dp(ui,80),dp(ui,48)));
            Button close=button(ui,"×");close.setContentDescription(mapText("Close point card","Fechar cartão do ponto"));
            header.addView(close,new LinearLayout.LayoutParams(dp(ui,48),dp(ui,48)));card.addView(header);
            body=label(ui,"",12);card.addView(body);
            LinearLayout actions=new LinearLayout(ui);
            Button copy=button(ui,mapText("Copy","Copiar")),favorite=button(ui,"☆"),details=button(ui,mapText("Details","Detalhes"));
            favorite.setContentDescription(mapText("Save selected resource to favorites","Salvar recurso selecionado nos favoritos"));
            for(Button b:new Button[]{copy,favorite,details})actions.addView(b,new LinearLayout.LayoutParams(0,dp(ui,48),1));
            card.addView(actions);bottom.addView(card,0,new LinearLayout.LayoutParams(-1,-2));stylePanel(card);card.setVisibility(View.GONE);
            close.setOnClickListener(v->map.poiLayer.clearSelection());
            mode.setOnClickListener(v->{near=!near;prefs.edit().putBoolean("nearPoiCard",near).apply();update();});
            copy.setOnClickListener(v->{JSONObject p=map.poiLayer.selected();if(p!=null)CoordinateClipboard.copy(activity,p.optDouble("lat"),p.optDouble("lon"),I18n.t("Copy"));});
            favorite.setOnClickListener(v->{JSONObject p=map.poiLayer.selected();if(p!=null)QuickLocationDialogs.saveFavorite(activity,p.optDouble("lat"),p.optDouble("lon"));});
            details.setOnClickListener(v->map.poiLayer.showSelectedDetails());
        }
        void update(){
            if(closed)return;JSONObject p=map.poiLayer.selected();
            if(p==null){card.setVisibility(View.GONE);return;}
            title.setText(map.poiLayer.cardTitle());body.setText(map.poiLayer.cardText(map.referenceLatitude(),map.referenceLongitude()));
            mode.setText(near?mapText("At pin","No ponto"):mapText("Bottom","Rodapé"));
            float x=map.projectX(p.optDouble("lon")),y=map.projectY(p.optDouble("lat"));
            int margin=dp(ui,8),width=Math.min(dp(ui,290),root.getWidth()-dp(ui,76));
            int minY=top.getBottom()+margin,maxY=bottom.getTop()-margin;
            boolean anchored=near&&width>=dp(ui,200)&&maxY-minY>=dp(ui,175)&&x>=0&&x<=root.getWidth()&&y>=minY&&y<=maxY;
            if(anchored){
                if(card.getParent()!=root){((ViewGroup)card.getParent()).removeView(card);root.addView(card,new FrameLayout.LayoutParams(width,-2));}
                else if(card.getLayoutParams().width!=width){ViewGroup.LayoutParams lp=card.getLayoutParams();lp.width=width;card.setLayoutParams(lp);}
                card.setVisibility(View.VISIBLE);
                card.setTranslationX(Math.max(margin,Math.min(root.getWidth()-dp(ui,66)-width,x-width/2f)));
                int h=Math.max(dp(ui,150),card.getMeasuredHeight());
                card.setTranslationY(Math.max(minY,Math.min(maxY-h,y-h-margin)));
            }else{
                if(card.getParent()!=bottom){((ViewGroup)card.getParent()).removeView(card);bottom.addView(card,0,new LinearLayout.LayoutParams(-1,-2));}
                card.setTranslationX(0);card.setTranslationY(0);card.setVisibility(View.VISIBLE);
            }
        }
        void close(){closed=true;card.setVisibility(View.GONE);}
    }

    /** Route mode reuses the map toolbar and explicit floating action. */
    private static final class RouteUi {
        /** Manual builder cap; imported GPX routes may be larger, up to {@link #MAX}. */
        static final int LIMIT=50;
        static final int MAX=GpxCodec.MAX_POINTS;
        final Activity activity;
        final Context ui;
        final MapView map;
        final Button mode,add,undo,stops,gpx,clearRoute,action,walkButton,more;
        final View detailsScroll;
        final TextView hint;
        final CheckBox loop;
        final RouteListener listener;
        final boolean hasWalk;
        final List<double[]> draft=new ArrayList<>();
        final List<AlertDialog> dialogs=new ArrayList<>();
        AlertDialog parent;
        boolean editing;
        /** The current draft came from a GPX import/selection, so it may exceed the manual LIMIT. */
        boolean imported;
        String routeName="Route";
        Runnable reopen;
        /** The map's own teleport, used by "Teleport to the beginning". */
        DestinationListener teleport;
        boolean closed;
        /** Redraws the route being walked (progress) while the map is open outside the builder. */
        private final android.os.Handler ticker=new android.os.Handler(android.os.Looper.getMainLooper());
        private final Runnable progress=new Runnable(){public void run(){if(closed)return;if(!editing)refresh();ticker.postDelayed(this,2000);}};
        RouteUi(Activity activity,Context ui,MapView map,Button mode,TextView hint,Button add,Button undo,Button stops,Button gpx,Button clearRoute,CheckBox loop,RouteListener listener,boolean hasWalk,Button action,Button walkButton,Button more,View detailsScroll) {
            this.activity=activity;this.ui=ui;this.map=map;this.mode=mode;this.hint=hint;this.loop=loop;
            this.add=add;this.undo=undo;this.stops=stops;this.gpx=gpx;this.clearRoute=clearRoute;this.listener=listener;this.hasWalk=hasWalk;
            this.action=action;this.walkButton=walkButton;this.more=more;this.detailsScroll=detailsScroll;
            clearRoute.setOnClickListener(v -> clearDraft());
            mode.setOnClickListener(v -> toggleEditing());
            add.setOnClickListener(v -> {if(editing)addStop();else map.worldView();});
            undo.setOnClickListener(v -> {if(editing)undo();else map.centerSelection();});
            stops.setOnClickListener(v -> {if(editing)showStops();else map.retry();});
            gpx.setOnClickListener(v -> {if(editing)GpxRouteDialog.menu(activity,this::sourceRoute,this::onGpxChosen);});
        }
        void toggleEditing() {
            editing=!editing;
            if(editing){detailsScroll.setVisibility(View.VISIBLE);maybeLoadPending();}
            else detailsScroll.setVisibility(View.GONE);
            refresh();
        }
        void attach(AlertDialog parent) {
            this.parent=parent;if(pendingRoute!=null){editing=true;maybeLoadPending();}refresh();
            ticker.postDelayed(progress,2000);
            MotionEngine.RouteSnapshot walked=editing?null:Control.engine.routeSnapshot();
            if(walked!=null&&walked.points.length>0){double[] next=walked.points[Math.min(walked.visited,walked.points.length-1)];map.select(next[0],next[1]);}
        }
        void refresh() {
            if(draft.isEmpty())imported=false;
            boolean big=draft.size()>LIMIT;
            mode.setText(editing ? I18n.t("Map") : I18n.t("Route"));
            mode.setContentDescription(editing ? I18n.t("Leave route builder without starting") : I18n.t("Open route builder"));
            MotionEngine.RouteSnapshot walked=editing?null:Control.engine.routeSnapshot();
            hint.setText(walked!=null ? walkedText(walked) : !editing ? I18n.t("Blue dot: you. Red pin: destination. Tap to select; drag to pan.")
                : big ? "GPX route: "+draft.size()+" stops. Tap Start to walk it in order."
                : "Route: "+draft.size()+"/"+LIMIT+" stops. Tap map, then Add stop.");
            add.setText(editing ? I18n.t("Add stop") : I18n.t("World")); add.setContentDescription(editing ? I18n.t("Add selected destination as next route stop") : I18n.t("Show world map"));
            undo.setText(editing ? I18n.t("Undo") : I18n.t("Selected")); undo.setContentDescription(editing ? I18n.t("Undo last route stop") : I18n.t("Center selected destination"));
            stops.setText(editing ? "Stops ("+draft.size()+")" : I18n.t("Retry")); stops.setContentDescription(editing ? I18n.t("View ordered route stops and clear route") : I18n.t("Retry map tiles"));
            gpx.setText(I18n.t("GPX")); gpx.setVisibility(editing ? View.VISIBLE : View.GONE);
            clearRoute.setVisibility(editing ? View.VISIBLE : View.GONE);clearRoute.setEnabled(!draft.isEmpty());
            add.setEnabled(!editing || draft.size()<LIMIT);undo.setEnabled(!editing || !draft.isEmpty());
            loop.setVisibility(editing ? View.VISIBLE : View.GONE); // route-only toggle; defaults to stopping at the last stop
            if(parent!=null) {
                if(editing)detailsScroll.setVisibility(View.VISIBLE);
                more.setText((editing?I18n.t("Map"):detailsScroll.getVisibility()==View.VISIBLE?I18n.t("Close"):mapText("More","Mais")));
                action.setText(editing ? I18n.t("Start route") : I18n.t("Teleport"));
                action.setContentDescription(editing ? I18n.t("Start route in numbered stop order") : I18n.t("Teleport to selected destination"));
                action.setEnabled(!editing || (draft.size()>=(imported?1:2) && draft.size()<=MAX));
                if(walkButton!=null && hasWalk)walkButton.setVisibility(editing ? View.GONE : View.VISIBLE);
            }
            if(walked!=null)map.setWalkedRoute(walked);else map.setRoute(draft);
        }
        /** "Route: 12 of 140 stops done · next stop 13 · 2.3 km left" for the route being walked. */
        private String walkedText(MotionEngine.RouteSnapshot walked) {
            int total=shownTotal(walked),done=walked.visited,first=shownStop(walked,0)-1;
            int doneShown=walked.looping?done:Math.min(total,first+done);
            String next=walked.visited<walked.points.length?I18n.format(" · next stop %1$d",shownStop(walked,walked.visited)):"";
            MotionEngine.RouteProgress p=Control.engine.routeProgress();
            String progress=p.total==walked.points.length?" · "+mapText("Est. progress ","Progresso estimado ")+p.estimatedPercent+"% · "+
                RouteStart.distance(p.completedMeters)+" / "+RouteStart.distance(p.totalMeters):"";
            return I18n.format("Walking a route: %1$d of %2$d stops done",doneShown,total)+next+" · "
                +I18n.format("%1$s left. Gray stops are done.",RouteStart.distance(p.remainingMeters))+progress;
        }
        void addStop() {
            if(draft.size()>=LIMIT)return;
            double lat=map.latitude,lon=map.longitude;
            if(!Double.isFinite(lat) || !Double.isFinite(lon) || Math.abs(lat)>90 || Math.abs(lon)>180) {
                Toast.makeText(activity,I18n.t("Select valid coordinates for this stop."),Toast.LENGTH_SHORT).show();return;
            }
            draft.add(new double[]{lat,lon});refresh();
        }
        void undo() {if(!draft.isEmpty())draft.remove(draft.size()-1);refresh();}
        void clearDraft() {draft.clear();imported=false;routeName="Route";WorldMapDialog.pendingRoute=null;refresh();}
        void showStops() {
            AlertDialog.Builder builder=new AlertDialog.Builder(ui).setTitle(I18n.format("Route stops (%1$s%2$s)", String.valueOf((Object)(draft.size())), String.valueOf((Object)((draft.size()>LIMIT?"":"/"+LIMIT)))))
                .setNegativeButton(I18n.t("Close"),null).setPositiveButton(I18n.t("Clear route"),null);
            if(draft.isEmpty())builder.setMessage(I18n.t("Select a destination on the map and tap Add stop. Add at least two stops before starting."));
            AlertDialog dialog=builder.create();dialogs.add(dialog);
            if(!draft.isEmpty()){
                String[] rows=new String[draft.size()];
                for(int i=0;i<rows.length;i++)rows[i]=String.format(Locale.US,"Stop %d\n%.6f, %.6f",i+1,draft.get(i)[0],draft.get(i)[1]);
                ChoiceList.attach(dialog,rows,index -> {double[] stop=draft.get(index);map.select(stop[0],stop[1]);});
            }
            dialog.setOnDismissListener(d -> dialogs.remove(dialog));
            dialog.setOnShowListener(d -> {
                Button clear=dialog.getButton(AlertDialog.BUTTON_POSITIVE);clear.setEnabled(!draft.isEmpty());
                clear.setOnClickListener(v -> {clearDraft();dialog.dismiss();});
            });
            dialog.show();
        }
        /** Load a chosen GPX route as the current draft; it stays an explicit Start, never auto-walks. */
        void onGpxChosen(GpxRoute route) {
            WorldMapDialog.pendingRoute=route; // survive the picker round-trip / dialog dismissal
            if(route==null)return;
            if(closed){if(reopen!=null)GpxRouteDialog.whenResumed(activity,reopen);return;}
            routeName=route.name;
            if(!editing)editing=true;
            apply(route.points());
            refresh();
            if(!draft.isEmpty())map.select(draft.get(0)[0],draft.get(0)[1]); // bring the route into view
        }
        /** Restore an imported/selected route when the builder is reopened, without clobbering a manual draft. */
        void maybeLoadPending() {
            GpxRoute pending=WorldMapDialog.pendingRoute;
            if(pending!=null && draft.isEmpty()){routeName=pending.name;apply(pending.points());if(!draft.isEmpty())map.select(draft.get(0)[0],draft.get(0)[1]);}
        }
        private void apply(double[][] points) {
            draft.clear();
            for(double[] p:points)draft.add(new double[]{p[0],p[1]});
            imported=true;
        }
        /** The current draft offered to the GPX menu for Save/Export; a placeholder name is renamed on Save. */
        GpxRoute sourceRoute() {
            if(draft.isEmpty())return null;
            try {GpxRoute current=new GpxRoute(routeName,toArray());WorldMapDialog.pendingRoute=current;return current;}
            catch(IllegalArgumentException invalid){return null;}
        }
        private double[][] toArray() {
            double[][] points=new double[draft.size()][2];
            for(int i=0;i<points.length;i++) {points[i][0]=draft.get(i)[0];points[i][1]=draft.get(i)[1];}
            return points;
        }
        /**
         * Starts the draft. Away from its first stop it asks first, as Auto-walk does: walk from the closest
         * stop, walk from the beginning, or teleport to the beginning and walk the whole route.
         */
        void start() {
            if(draft.size()<(imported?1:2) || draft.size()>MAX)return;
            final double[][] points=toArray();final boolean looping=loop.isChecked();
            final double lat=Control.engine.latitude,lon=Control.engine.longitude;
            final double toStart=RouteStart.meters(lat,lon,points[0][0],points[0][1]);
            if(toStart<=40){walk(points,looping,0,points.length);return;}
            final int nearest=RouteStart.closest(points,lat,lon);
            final double toNearest=RouteStart.meters(lat,lon,points[nearest][0],points[nearest][1]);
            List<String> labels=new ArrayList<>();List<Runnable> actions=new ArrayList<>();
            if(nearest>0&&toNearest<toStart){
                labels.add(I18n.t("Walk from the closest point")+"\n"+I18n.format("Stop %1$d of %2$d, %3$s away",nearest+1,points.length,RouteStart.distance(toNearest)));
                actions.add(()->walk(RouteStart.from(points,nearest,looping),looping,nearest,points.length));
            }
            labels.add(I18n.t("Walk from the beginning")+"\n"+I18n.format("%1$s away",RouteStart.distance(toStart)));
            actions.add(()->walk(points,looping,0,points.length));
            if(teleport!=null){
                labels.add(I18n.t("Teleport to the beginning")+"\n"+I18n.t("Then walk the whole route"));
                actions.add(()->{AlertDialog confirm=TeleportDialog.confirm(activity,points[0][0],points[0][1],(tlat,tlon)->{
                    if(closed||!teleport.onDestination(tlat,tlon))return false;
                    walk(points,looping,0,points.length);return true;
                });if(confirm!=null)dialogs.add(confirm);});
            }
            AlertDialog choose=ChoiceList.attach(new AlertDialog.Builder(ui).setTitle(I18n.format("Start “%1$s”",routeName))
                .setNegativeButton(I18n.t("Cancel"),null).create(),labels.toArray(new String[0]),which->actions.get(which).run());
            dialogs.add(choose);choose.setOnDismissListener(d->dialogs.remove(choose));
            choose.setOnShowListener(d->MapTheme.styleButtons(choose));
            choose.show();
        }
        /** Hands the route to the walker; {@code first} of {@code total} keeps the GPX stop numbers on the map. */
        private void walk(double[][] points,boolean looping,int first,int total) {
            if(closed)return;
            if(listener.onRoute(points,looping)){noteRouteStart(first,total);WorldMapDialog.pendingRoute=null;parent.dismiss();}
        }
        void close() {closed=true;ticker.removeCallbacks(progress);for(AlertDialog dialog:new ArrayList<>(dialogs))dialog.dismiss();draft.clear();}
    }

    /** Favorites on the World map: the same options as the quick menu's, plus Show on map. */
    private static final class PlaceUi {
        final Activity activity;
        final Context ui;
        final MapView map;
        final Button opener;
        final Handler main = new Handler(Looper.getMainLooper());
        final ThreadPoolExecutor storage = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<Runnable>(8));
        final List<AlertDialog> dialogs = new ArrayList<>();
        SavedPlaces places,events;
        boolean closed;
        // Set once the map dialog exists: they apply a favorite and close the map, like its own buttons.
        QuickLocationDialogs.TeleportTarget teleport, walk;
        RouteUi routeUi;
        PlaceUi(Activity activity, Context ui, MapView map, Button opener) { this.activity = activity; this.ui = ui; this.map = map; this.opener = opener; }
        private SavedPlaces store() { if (places == null) places = new SavedPlaces(activity); return places; }
        private SavedPlaces eventStore(){if(events==null)events=new SavedPlaces(activity,true);return events;}
        private void show(AlertDialog dialog) {
            if (closed) return;
            dialogs.add(dialog);
            dialog.setOnDismissListener(d -> dialogs.remove(dialog));
            dialog.show();
        }
        private static final class LibraryData{
            final List<MapPlaceOrder.Item> items=new ArrayList<>();
            final java.util.Map<String,SavedPlaces.Entry> favorites=new java.util.HashMap<>();
            final java.util.Map<String,SavedPlaces.Entry> localEvents=new java.util.HashMap<>();
            final java.util.Map<String,Hotspots.Spot> hotspots=new java.util.HashMap<>();
            final java.util.Map<String,GpxStore.Entry> routes=new java.util.HashMap<>();
            boolean damaged,routeError,eventError;
        }
        private MapPlaceOrder.Item item(String key,String name,String detail,int category,double lat,double lon,long date,long now,double hereLat,double hereLon){
            double meters=Double.isFinite(hereLat)&&Double.isFinite(hereLon)?RouteStart.meters(hereLat,hereLon,lat,lon):Double.POSITIVE_INFINITY;
            int minute=LocalTimeClock.localMinute(lat,lon,now);
            String local=LocalTimeClock.dateTime(lat,lon,now,android.text.format.DateFormat.is24HourFormat(activity),Locale.forLanguageTag(I18n.language()));
            long cd=Cooldown.hasHistory()?Cooldown.remainingAt(lat,lon):-1;
            String row=detail+" · "+(Double.isFinite(meters)?RouteStart.distance(meters):"—")+"\n"+CoordinateClipboard.text(lat,lon)+
                (local==null?"":"\n"+local);
            if(date>0)row+="\n"+((category&MapPlaceOrder.ROUTE)!=0?mapText("Modified: ","Alterado: "):mapText("Added: ","Adicionado: "))+
                java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT,Locale.forLanguageTag(I18n.language())).format(new java.util.Date(date));
            if(cd>=0)row+=" · "+mapText("Est. cooldown: ","Cooldown estimado: ")+TeleportDialog.duration(cd);
            return new MapPlaceOrder.Item(key,name,row,category,date,minute,meters,cd);
        }
        void openLibrary() {
            if (closed) return;
            opener.setEnabled(false);
            final boolean includeRoutes=routeUi!=null;
            storage.execute(() -> {
                try {
                    SavedPlaces.Snapshot snapshot=store().read();
                    LibraryData data=new LibraryData();data.damaged=snapshot.damaged;
                    long now=System.currentTimeMillis();
                    double lat=Control.locationKnown()?Control.currentLatitude():Double.NaN;
                    double lon=Control.locationKnown()?Control.currentLongitude():Double.NaN;
                    for(SavedPlaces.Entry e:snapshot.entries){
                        String key="favorite:"+e.id;data.favorites.put(key,e);
                        data.items.add(item(key,e.name,mapText("Favorite","Favorito"),MapPlaceOrder.FAVORITE,e.latitude,e.longitude,e.createdAtMs,now,lat,lon));
                    }
                    try{
                        SavedPlaces.Snapshot local=eventStore().read();data.eventError=local.damaged;
                        for(SavedPlaces.Entry e:local.entries){
                            String key="local-event:"+e.id;data.localEvents.put(key,e);
                            data.items.add(item(key,e.name,mapText("Local event bookmark (user-entered)","Ponto de evento local (informado por você)"),MapPlaceOrder.EVENT,e.latitude,e.longitude,e.createdAtMs,now,lat,lon));
                        }
                    }catch(RuntimeException unavailable){data.eventError=true;}
                    int index=0;for(Hotspots.Spot e:Hotspots.ALL){
                        String key="place:"+(index++);data.hotspots.put(key,e);
                        data.items.add(item(key,e.name,e.city+", "+e.country,MapPlaceOrder.PLACE,e.latitude,e.longitude,0,now,lat,lon));
                    }
                    if(includeRoutes)try{
                        for(GpxStore.Entry e:new GpxStore(activity).list()){
                            String key="route:"+e.id;data.routes.put(key,e);
                            String meta=GpxRouteDialog.metadataSummary(e,now);
                            // An event-tagged route is one item visible in either category, never a duplicate.
                            int category=MapPlaceOrder.ROUTE;
                            if(e.metadata!=null&&!e.metadata.event.isEmpty())category|=MapPlaceOrder.EVENT;
                            data.items.add(item(key,e.name,e.count+" "+mapText("GPX points","pontos GPX")+(meta.isEmpty()?"":" · "+meta),category,e.firstLatitude,e.firstLongitude,e.modifiedAtMs,now,lat,lon));
                        }
                    }catch(IOException|RuntimeException unavailable){data.routeError=true;}
                    main.post(()->{if(!closed){opener.setEnabled(true);showLibrary(data);}});
                } catch (RuntimeException e) {
                    main.post(() -> { if (!closed) { opener.setEnabled(true); Toast.makeText(activity, I18n.t("Favorites could not be opened."), Toast.LENGTH_LONG).show(); } });
                }
            });
        }
        private void showLibrary(LibraryData data){
            SharedPreferences prefs=AccountProfiles.preferences(activity,"pgs-map");
            LinearLayout panel=new LinearLayout(ui);panel.setOrientation(LinearLayout.VERTICAL);
            panel.setPadding(dp(ui,10),0,dp(ui,10),0);
            EditText query=new EditText(ui);query.setSingleLine(true);query.setHint(mapText("Search places","Buscar locais"));panel.addView(query);
            TextView count=label(ui,"",12);panel.addView(count);
            LinearLayout chips=new LinearLayout(ui);
            String[] categories={mapText("Favorites","Favoritos"),mapText("Places","Pontos"),mapText("Routes","Rotas"),mapText("Local events","Eventos locais")};
            CheckBox[] flags=new CheckBox[categories.length];
            int initialMask=prefs.getInt("libraryCategoryMaskV2",prefs.getInt("libraryCategoryMask",7)|MapPlaceOrder.EVENT);
            for(int i=0;i<categories.length;i++){
                CheckBox c=new CheckBox(ui);flags[i]=c;c.setText(categories[i]);
                c.setChecked((initialMask&(1<<i))!=0);c.setEnabled(i!=2||routeUi!=null);c.setMinHeight(dp(ui,48));
                chips.addView(c,new LinearLayout.LayoutParams(-2,dp(ui,48)));
            }
            android.widget.HorizontalScrollView scroll=new android.widget.HorizontalScrollView(ui);
            scroll.setHorizontalScrollBarEnabled(false);scroll.addView(chips);panel.addView(scroll);
            TextView notice=label(ui,mapText("Local events are your saved points or event-tagged routes, not a live verified event feed. Route distances refer to the first point.",
                "Eventos locais são seus pontos salvos ou rotas com evento informado, não um feed de eventos verificado. Distâncias das rotas referem-se ao primeiro ponto."),11);
            panel.addView(notice);
            android.widget.Spinner order=new android.widget.Spinner(ui);
            String[] sorts={mapText("Name","Nome"),mapText("Date","Data"),mapText("Local time","Horário local"),mapText("Distance","Distância"),mapText("Estimated cooldown","Cooldown estimado")};
            android.widget.ArrayAdapter<String> sortAdapter=new android.widget.ArrayAdapter<>(ui,android.R.layout.simple_spinner_item,sorts);
            sortAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);order.setAdapter(sortAdapter);
            order.setSelection(Math.max(0,Math.min(sorts.length-1,prefs.getInt("librarySort",0))));panel.addView(order);
            android.widget.ListView list=new android.widget.ListView(ui);panel.addView(list,new LinearLayout.LayoutParams(-1,
                Math.max(dp(ui,120),Math.min(dp(ui,320),activity.getResources().getDisplayMetrics().heightPixels/2))));
            android.widget.ArrayAdapter<String> adapter=new android.widget.ArrayAdapter<>(ui,android.R.layout.simple_list_item_1,new ArrayList<String>());
            list.setAdapter(adapter);List<MapPlaceOrder.Item> visible=new ArrayList<>();
            Runnable rebuild=()->{
                int mask=0;for(int i=0;i<flags.length;i++)if(flags[i].isChecked()&&flags[i].isEnabled())mask|=1<<i;
                int sort=order.getSelectedItemPosition();
                int persisted=mask;for(int i=0;i<flags.length;i++)if(!flags[i].isEnabled()&&(initialMask&(1<<i))!=0)persisted|=1<<i;
                prefs.edit().putInt("libraryCategoryMaskV2",persisted).putInt("librarySort",Math.max(0,sort)).apply();
                visible.clear();visible.addAll(MapPlaceOrder.select(data.items,mask,query.getText().toString(),sort));
                adapter.clear();for(MapPlaceOrder.Item e:visible)adapter.add(e.name+"\n"+e.details);
                count.setText(visible.size()+" "+mapText("results","resultados")+
                    (data.damaged?mapText(" · Some favorites unavailable"," · Alguns favoritos indisponíveis"):"")+
                    (data.routeError?mapText(" · Routes unavailable"," · Rotas indisponíveis"):"")+
                    (data.eventError?mapText(" · Some local events unavailable"," · Alguns eventos locais indisponíveis"):""));
            };
            for(CheckBox c:flags)c.setOnCheckedChangeListener((b,on)->rebuild.run());
            query.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){rebuild.run();}
                public void afterTextChanged(android.text.Editable s){}
            });
            order.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
                public void onItemSelected(android.widget.AdapterView<?> p,View v,int position,long id){rebuild.run();}
                public void onNothingSelected(android.widget.AdapterView<?> p){}
            });
            AlertDialog dialog=new AlertDialog.Builder(ui).setTitle(mapText("Places library","Biblioteca de locais")).setView(panel)
                .setNegativeButton(I18n.t("Close"),null).setPositiveButton(I18n.t("Add selected"),null)
                .setNeutralButton(mapText("Save event","Salvar evento"),null).create();
            list.setOnItemClickListener((parent,v,pos,id)->{
                if(pos<0||pos>=visible.size()||closed)return;
                MapPlaceOrder.Item e=visible.get(pos);dialog.dismiss();
                if(e.category==MapPlaceOrder.FAVORITE){
                    SavedPlaces.Entry entry=data.favorites.get(e.key);
                    if(entry!=null)QuickLocationDialogs.favoriteActions(activity,entry,teleport,walk,p->map.select(p.latitude,p.longitude),()->{if(!closed)openLibrary();});
                }else if(e.category==MapPlaceOrder.PLACE){
                    Hotspots.Spot p=data.hotspots.get(e.key);if(p!=null)map.select(p.latitude,p.longitude);
                }else if(data.localEvents.containsKey(e.key)){
                    showEventActions(data.localEvents.get(e.key));
                }else if((e.category&MapPlaceOrder.ROUTE)!=0&&routeUi!=null){
                    GpxStore.Entry entry=data.routes.get(e.key);
                    if(entry!=null)GpxRouteDialog.showEntry(activity,entry,selected->{if(!closed)routeUi.onGpxChosen(selected);});
                }
            });
            dialog.setOnShowListener(d->{MapTheme.style(panel);MapTheme.styleButtons(dialog);
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->showSave(dialog,false));
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->showSave(dialog,true));});
            show(dialog);rebuild.run();
        }
        private void showEventActions(SavedPlaces.Entry entry){
            if(closed||entry==null)return;
            String[] labels={mapText("Show on map","Mostrar no mapa"),I18n.t("Copy"),I18n.t("Rename"),I18n.t("Delete")};
            AlertDialog options=ChoiceList.attach(new AlertDialog.Builder(ui).setTitle(entry.name)
                .setNegativeButton(I18n.t("Close"),(d,w)->openLibrary()).create(),labels,which->{
                    if(closed)return;
                    if(which==0)map.select(entry.latitude,entry.longitude);
                    else if(which==1){CoordinateClipboard.copy(activity,entry.latitude,entry.longitude,I18n.t("Copy"));openLibrary();}
                    else if(which==2)editEvent(entry,false);
                    else if(which==3)editEvent(entry,true);
                });
            show(options);
        }
        private void editEvent(SavedPlaces.Entry entry,boolean remove){
            if(closed)return;
            EditText name=new EditText(ui);name.setSingleLine(true);name.setText(entry.name);
            name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(SavedPlaces.NAME_LIMIT)});
            AlertDialog.Builder builder=new AlertDialog.Builder(ui)
                .setTitle(remove?mapText("Delete local event?","Excluir evento local?"):mapText("Rename local event","Renomear evento local"))
                .setNegativeButton(I18n.t("Cancel"),(d,w)->openLibrary()).setPositiveButton(remove?I18n.t("Delete"):I18n.t("Save"),null);
            if(remove)builder.setMessage(entry.name+"\n"+mapText("Only this local bookmark is removed.","Apenas este ponto local será removido."));
            else builder.setView(name);
            AlertDialog dialog=builder.create();
            dialog.setOnShowListener(d->{
                MapTheme.styleButtons(dialog);MapTheme.style(name);
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                    String value=name.getText().toString();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                    storage.execute(()->{
                        boolean ok;
                        try{ok=remove?eventStore().remove(entry.id):eventStore().rename(entry.id,value);}
                        catch(IOException|RuntimeException ex){ok=false;}
                        final boolean result=ok;
                        main.post(()->{
                            if(closed||!dialog.isShowing())return;
                            if(result){dialog.dismiss();openLibrary();}
                            else {dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                                Toast.makeText(activity,mapText("Could not update the event. Check its name or reload the library.","Não foi possível atualizar o evento. Confira o nome ou reabra a biblioteca."),Toast.LENGTH_LONG).show();}
                        });
                    });
                });
            });
            show(dialog);
        }
        private void showSave(AlertDialog library,boolean event) {
            final double latitude = map.latitude, longitude = map.longitude;
            LinearLayout form = new LinearLayout(ui); form.setOrientation(LinearLayout.VERTICAL);
            int pad = dp(activity, 20); form.setPadding(pad, 0, pad, 0);
            form.addView(label(ui, String.format(Locale.US, "%.6f, %.6f", latitude, longitude), 14));
            EditText name = new EditText(ui); name.setHint(I18n.t("Place name (up to 40 characters)")); name.setSingleLine(true);
            name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            name.setFilters(new InputFilter[] {new InputFilter.LengthFilter(SavedPlaces.NAME_LIMIT)});
            form.addView(name);
            if(event)form.addView(label(ui,mapText("This is a private bookmark for an event you know about, not a verified live event.","Este é um ponto privado de um evento que você conhece, não um evento ao vivo verificado."),12));
            AlertDialog dialog = new AlertDialog.Builder(ui).setTitle(event?mapText("Save local event point","Salvar ponto de evento local"):I18n.t("Add to Favorites")).setView(form)
                .setNegativeButton(I18n.t("Cancel"), null).setPositiveButton(I18n.t("Save"), null).create();
            dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                final SavedPlaces.Entry entry;
                try { entry = new SavedPlaces.Entry(name.getText().toString(), latitude, longitude); }
                catch (IllegalArgumentException e) { name.setError(e.getMessage()); return; }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                storage.execute(() -> {
                    try {
                        (event?eventStore():store()).add(entry);
                        main.post(() -> {
                            if (!closed && dialog.isShowing()) {
                                dialog.dismiss(); library.dismiss(); Toast.makeText(activity,event?mapText("Local event saved","Evento local salvo"):I18n.format("Added %1$s to Favorites", String.valueOf((Object)(entry.name))), Toast.LENGTH_SHORT).show(); openLibrary();
                            }
                        });
                    } catch (IOException | RuntimeException e) {
                        main.post(() -> { if (!closed && dialog.isShowing()) { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true); name.setError(e.getMessage()); } });
                    }
                });
            }));
            show(dialog);
        }
        void close() {
            closed = true;
            for (AlertDialog dialog : new ArrayList<>(dialogs)) dialog.dismiss();
            main.removeCallbacksAndMessages(null);
            storage.shutdown(); // Finish any explicitly requested persistence write; callbacks ignore the closed UI.
        }
    }

    private static final class MapView extends View {
        private final TextView selectionLabel;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint tilePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private boolean classicStyle;
        private MapBackdrop backdrop;
        private MapTileSource lightweightTiles;
        private TextView lightweightAttribution;
        private final Paint vectorTilePaint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private FrameLayout backdropParent;
        private TextView vectorStatus,vectorAttribution;
        private boolean vectorActive;
        private final int tileSize, slop;
        private final MapTileSource tiles;
        private final MapPoiLayer poiLayer;
        private final boolean previewData;
        private final S2GridLayer grid;
        private List<double[]> route = Collections.emptyList();
        /** For a route being walked: stops before this index are done; -1 for a draft. Labels: shown stop numbers. */
        private int routeVisited = -1;
        private int[] routeLabels;
        private volatile boolean closed;
        private double centerX, centerY, latitude, longitude;
        private int zoom = 14;
        private double zoomScale=1;
        private final ScaleGestureDetector pinch;
        private float downX, downY, previousX, previousY;
        private boolean dragged, multiTouch;
        private final Runnable rasterFallback = new Runnable() {
            public void run() {
                if(closed||lightweightTiles==null||vectorActive)return;
                List<MapTileSource.Tile> placed=tiles.tiles();
                Set<String> missing=new HashSet<>();
                for(MapTileSource.Tile tile:placed)if(lightweightTiles.bitmap(tile.key)==null)missing.add(tile.key);
                // Only request tiles that are still missing, not an entire second map.
                tiles.setViewport(placed,!missing.isEmpty(),missing);
                invalidate();
            }
        };
        private final Runnable locationRefresh = new Runnable() {
            public void run() {
                if(closed) return;
                invalidate(); // Refresh the live player marker without requesting new tiles.
                postDelayed(this, 250);
            }
        };

        MapView(Activity activity, double latitude, double longitude, TextView selection, TextView status,MapPoiLayer.Snapshots demo) {
            super(activity);
            previewData=demo!=null;
            this.latitude = latitude; this.longitude = longitude;
            if(demo!=null)zoom=15;
            centerX = MapProjection.x(longitude); centerY = MapProjection.y(latitude);
            selectionLabel = selection;
            tileSize = dp(activity, 256); slop = ViewConfiguration.get(activity).getScaledTouchSlop();
            tiles = new MapTileSource(new MapTileSource.Host() {
                public int zoom() { return zoom; }
                public void onTilesChanged() { invalidate(); }
            }, status, new File(activity.getCacheDir(), "pgs-map-tiles-v1"));
            poiLayer = new MapPoiLayer(activity, MapTheme.wrap(activity), new MapPoiLayer.Projector() {
                public float screenX(double lon) { return projectX(lon); }
                public float screenY(double lat) { return projectY(lat); }
                public int width() { return getWidth(); }
                public int height() { return getHeight(); }
                public int zoom(){return zoom;}
            }, demo!=null?demo:new MapPoiLayer.Snapshots() {
                public void setOpen(boolean open) { Control.setMapPoiOpen(open); }
                public String read() { return Control.mapPoiSnapshot(); }
            }, this::invalidate);
            grid = new S2GridLayer(this);
            setFocusable(true);setFocusableInTouchMode(true);
            setContentDescription(I18n.t("World map. Blue dot is your current location; red pin is the destination. Drag to pan, pinch to zoom, tap to select destination."));
            // Use the activity hardware renderer; tile I/O stays on the worker.
            pinch=new ScaleGestureDetector(activity,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
                public boolean onScaleBegin(ScaleGestureDetector detector){multiTouch=true;return true;}
                public boolean onScale(ScaleGestureDetector detector){
                    double old=world(),minimum=Math.max(1,Math.min(getWidth(),getHeight()));
                    double next=MapOptics.clampWorld(old*detector.getScaleFactor(),tileSize,minimum);
                    double dx=detector.getFocusX()-getWidth()/2.0,dy=detector.getFocusY()-getHeight()/2.0;
                    double anchorX=MapProjection.offsetX(centerX,dx,old),anchorY=MapProjection.offsetY(centerY,dy,old);
                    zoom=MapOptics.levelFor(next,tileSize,minimum);
                    zoomScale=MapOptics.scaleFor(next,tileSize,minimum,zoom);
                    centerX=MapProjection.offsetX(anchorX,-dx,next);centerY=MapProjection.offsetY(anchorY,-dy,next);
                    viewportChanged();return true;
                }
            });
            updateSelection();
        }

        private void rasterAttribution(TextView attribution){
            if(attribution!=null)attribution.setText(Html.fromHtml("© <a href=\"https://www.openstreetmap.org/copyright\">OpenStreetMap contributors</a>",Html.FROM_HTML_MODE_LEGACY));
        }
        private void vectorAttribution(TextView attribution){
            attribution.setText(Html.fromHtml("© <a href=\"https://www.openstreetmap.org/copyright\">OpenStreetMap</a> · <a href=\"https://openmaptiles.org/\">OpenMapTiles</a> · <a href=\"https://openfreemap.org/\">OpenFreeMap</a>",Html.FROM_HTML_MODE_LEGACY));
        }
        void setLightweightEnabled(boolean enabled,Activity activity,TextView attribution,TextView status){
            if(closed)return;
            if(!enabled){closeLightweight();status.setText("");updateRasterTiles();invalidate();return;}
            if(lightweightTiles!=null)return;
            closeBackdrop();
            lightweightAttribution=attribution;
            final boolean dark=MapTheme.dark();
            MapVectorTileRenderer renderer=new MapVectorTileRenderer(new File(activity.getCacheDir(),"pgs-map-vector-v1"),dark);
            lightweightTiles=new MapTileSource(new MapTileSource.Host(){
                public int zoom(){return zoom;}
                public void onTilesChanged(){
                    if(lightweightTiles!=null){
                        boolean complete=true;
                        for(MapTileSource.Tile tile:tiles.tiles())if(lightweightTiles.bitmap(tile.key)==null){complete=false;break;}
                        if(complete){removeCallbacks(rasterFallback);tiles.setViewport(tiles.tiles(),false);}
                    }
                    invalidate();
                }
                public void onTilesFailed(){
                    if(closed||lightweightTiles==null)return;
                    closeLightweight();
                    status.setText(mapText("Vector unavailable — raster. Toggle the vector mode to retry.","Vetorial indisponível — raster. Desative e reative o modo para tentar novamente."));
                    updateRasterTiles();invalidate();
                }
            },status,new File(activity.getCacheDir(),"pgs-map-vector-v1"),renderer,dark?"vector-night-v3:":"vector-day-v3:");
            vectorAttribution(attribution);
            status.setText(mapText("Loading lightweight vector map…","Carregando mapa vetorial leve…"));
            updateRasterTiles();invalidate();
        }
        private void closeLightweight(){
            removeCallbacks(rasterFallback);
            MapTileSource old=lightweightTiles;lightweightTiles=null;
            if(old!=null)old.close();
            rasterAttribution(lightweightAttribution);
            lightweightAttribution=null;
        }
        void setVectorEnabled(boolean enabled,Activity activity,FrameLayout root,TextView attribution,TextView status) {
            if(closed||!MapBackdrop.previewAllowed(activity))return;
            if(!enabled){closeBackdrop();status.setText("Mapa raster");updateRasterTiles();invalidate();return;}
            if(backdrop!=null)return;
            closeLightweight();
            vectorStatus=status;vectorAttribution=attribution;backdropParent=root;
            MapBackdrop candidate=MapBackdrop.open(activity,()->post(this::backdropChanged));
            if(candidate==null){status.setText("Vetorial indisponível — usando raster");return;}
            try {
                backdrop=candidate;
                root.addView(backdrop.view(),0,new FrameLayout.LayoutParams(-1,-1));
                attribution.setText(Html.fromHtml("© <a href=\"https://www.openstreetmap.org/copyright\">OpenStreetMap</a> · <a href=\"https://openmaptiles.org/\">OpenMapTiles</a> · <a href=\"https://openfreemap.org/\">OpenFreeMap</a>",Html.FROM_HTML_MODE_LEGACY));
                backdrop.start();
                viewportChanged();
                backdropChanged();
            } catch(RuntimeException|LinkageError|OutOfMemoryError unavailable){
                closeBackdrop();status.setText("Vetorial indisponível — usando raster");updateRasterTiles();invalidate();
            }
        }
        private void backdropChanged(){
            if(closed||backdrop==null)return;
            boolean ready=backdrop.ready();
            if(vectorStatus!=null)vectorStatus.setText(backdrop.status());
            if(vectorActive!=ready){vectorActive=ready;updateRasterTiles();}
            invalidate();
        }
        private void closeBackdrop(){
            MapBackdrop old=backdrop;backdrop=null;vectorActive=false;
            if(old!=null){
                try{old.close();}catch(RuntimeException|LinkageError ignored){}
                if(backdropParent!=null)backdropParent.removeView(old.view());
            }
            if(vectorAttribution!=null)vectorAttribution.setText(Html.fromHtml("© <a href=\"https://www.openstreetmap.org/copyright\">OpenStreetMap contributors</a>",Html.FROM_HTML_MODE_LEGACY));
            backdropParent=null;vectorStatus=null;vectorAttribution=null;
        }
        void setClassicStyle(boolean classic) {
            classicStyle=classic;
            tilePaint.setColorFilter(classic?null:new ColorMatrixColorFilter(MapRasterPalette.matrix(MapTheme.dark())));
            invalidate();
        }
        void setPoiLayer(int bit, boolean on) { poiLayer.setLayer(bit, on); }
        void setGridLayer(int level, boolean on) { grid.set(level,on); updateGrid(); }
        private void updateGrid() { grid.update(centerX,centerY,world(),getWidth(),getHeight()); }
        void setPoiStatus(TextView view) { poiLayer.setStatusView(view); }
        void refreshPois() { poiLayer.refresh(); }

        private void updateSelection() {
            selectionLabel.setText(I18n.format("Selected: %.6f, %.6f", latitude, longitude));
        }
        private double displayedTileSize() { return (zoom == 0 ? Math.max(1, Math.min(getWidth(), getHeight())) : tileSize)*zoomScale; }
        private double world() { return MapProjection.worldPixels(zoom, displayedTileSize()); }
        void zoom(int amount) { int next = MapOptics.step(zoom, amount); if (next != zoom) { zoom = next; zoomScale=1; viewportChanged(); } }
        void worldView() { zoomScale=1; zoom = 0; centerX = .5; centerY = .5; viewportChanged(); }
        void centerCurrentLocation() {
            double lat=referenceLatitude(),lon=referenceLongitude();
            if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>90||Math.abs(lon)>180){
                Toast.makeText(getContext(),mapText("Location unavailable","Localização indisponível"),Toast.LENGTH_SHORT).show();return;
            }
            zoomScale=1;if(zoom==0)zoom=14;
            centerX=MapProjection.x(lon);centerY=MapProjection.y(lat);viewportChanged();
        }
        void centerSelection() { zoomScale=1; if (zoom == 0) zoom = 14; centerX = MapProjection.x(longitude); centerY = MapProjection.y(latitude); viewportChanged(); }
        double referenceLatitude(){return previewData?Control.engine.latitude:Control.locationKnown()?Control.currentLatitude():Double.NaN;}
        double referenceLongitude(){return previewData?Control.engine.longitude:Control.locationKnown()?Control.currentLongitude():Double.NaN;}
        void revealPoi(JSONObject p){
            double lat=p.optDouble("lat",Double.NaN),lon=p.optDouble("lon",Double.NaN);
            if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>90||Math.abs(lon)>180)return;
            centerX=MapProjection.x(lon);centerY=MapProjection.y(lat);
            if(zoom<14){zoom=14;zoomScale=1;}viewportChanged();
        }
        void select(double latitude, double longitude) {
            poiLayer.clearSelection();
            this.latitude = latitude; this.longitude = longitude;
            zoomScale=1; zoom = 14; centerX = MapProjection.x(longitude); centerY = MapProjection.y(latitude);
            updateSelection(); viewportChanged();
        }
        void retry() { tiles.clearFailures(); if(lightweightTiles!=null)lightweightTiles.clearFailures(); if(backdrop!=null)backdrop.retry(); viewportChanged(); }
        void setRoute(List<double[]> points) {
            List<double[]> copy=new ArrayList<>(points.size());
            for(double[] point:points)copy.add(new double[]{point[0],point[1]});
            route=copy;routeVisited=-1;routeLabels=null;invalidate();
        }
        /** The route being walked: done stops in gray, the next one in green, with its own stop numbers. */
        void setWalkedRoute(MotionEngine.RouteSnapshot walked) {
            List<double[]> copy=new ArrayList<>(walked.points.length);int[] labels=new int[walked.points.length];
            for(int i=0;i<walked.points.length;i++){copy.add(walked.points[i]);labels[i]=shownStop(walked,i);}
            route=copy;routeVisited=walked.visited;routeLabels=labels;invalidate();
        }
        protected void onSizeChanged(int w, int h, int oldw, int oldh) { viewportChanged(); }

        private void viewportChanged() {
            if (closed || getWidth() <= 0 || getHeight() <= 0) return;
            if (zoom == 0 && zoomScale<=1) { centerX = .5; centerY = .5; }
            if(backdrop!=null){
                try{backdrop.viewport(centerX,centerY,world(),zoom==0?0:getWidth(),getHeight());vectorActive=backdrop.ready();}
                catch(RuntimeException|LinkageError|OutOfMemoryError unavailable){closeBackdrop();}
            }
            updateRasterTiles();
            updateGrid();
            invalidate();poiLayer.notifySelection();
        }
        private void updateRasterTiles(){
            if(closed||getWidth()<=0||getHeight()<=0)return;
            removeCallbacks(rasterFallback);
            if(vectorActive){tiles.setViewport(Collections.<MapTileSource.Tile>emptyList(),false);return;}
            int count = 1 << zoom;
            double pixels = displayedTileSize();
            double originX = centerX * world() - getWidth() / 2.0;
            double originY = centerY * world() - getHeight() / 2.0;
            int left = zoom == 0 ? 0 : (int)Math.floor(originX / pixels), top = (int)Math.floor(originY / pixels);
            int right = zoom == 0 ? 0 : (int)Math.floor((originX + getWidth() - 1) / pixels), bottom = (int)Math.floor((originY + getHeight() - 1) / pixels);
            List<MapTileSource.Tile> placed = new ArrayList<>();
            for (int y = Math.max(0, top); y <= Math.min(count - 1, bottom); y++) {
                for (int x = left; x <= right && placed.size() < 32; x++) {
                    placed.add(new MapTileSource.Tile(zoom, Math.floorMod(x, count), y, (float)(x * pixels - originX), (float)(y * pixels - originY)));
                }
            }
            tiles.setViewport(placed,lightweightTiles==null);
            if(lightweightTiles!=null){
                lightweightTiles.setViewport(placed);
                postDelayed(rasterFallback,1200);
            }
        }

        protected void onDraw(Canvas canvas) {
            if(!vectorActive){
            canvas.drawColor(MapVectorStyle.loading(MapTheme.dark()));
            paint.setStyle(Paint.Style.FILL);
            for (MapTileSource.Tile tile : tiles.tiles()) {
                Bitmap bitmap = tiles.bitmap(tile.key);
                Bitmap vectorBitmap=lightweightTiles==null?null:lightweightTiles.bitmap(tile.key);
                float pixels = (float)displayedTileSize();
                RectF bounds = new RectF(tile.left, tile.top, tile.left + pixels, tile.top + pixels);
                if(vectorBitmap!=null)canvas.drawBitmap(vectorBitmap,null,bounds,vectorTilePaint);
                else if(lightweightTiles!=null&&drawParent(canvas,tile,bounds,lightweightTiles,vectorTilePaint)){}
                else if (bitmap != null) canvas.drawBitmap(bitmap, null, bounds, lightweightTiles!=null?vectorTilePaint:tilePaint);
                else if(!drawParent(canvas,tile,bounds,tiles,lightweightTiles!=null?vectorTilePaint:tilePaint)) {
                    paint.setColor(Color.rgb(202, 211, 216)); paint.setStyle(Paint.Style.STROKE); canvas.drawRect(bounds, paint); paint.setStyle(Paint.Style.FILL);
                }
            }
            }
            grid.draw(canvas);
            poiLayer.draw(canvas);
            drawRoute(canvas,false);
            float markerX = (float)(getWidth() / 2.0 + MapProjection.deltaX(MapProjection.x(longitude), centerX) * world());
            float markerY = (float)(getHeight() / 2.0 + (MapProjection.y(latitude) - centerY) * world());
            float radius = Math.max(8, tileSize / 28f);
            paint.setColor(Color.WHITE); canvas.drawCircle(markerX, markerY, radius + 3, paint);
            paint.setColor(Color.rgb(197, 35, 52)); canvas.drawCircle(markerX, markerY, radius, paint);
            paint.setColor(Color.WHITE); canvas.drawCircle(markerX, markerY, radius / 3, paint);
            drawRoute(canvas,true);
            drawCurrentLocation(canvas);
        }

        /** Independent of the destination: selecting or searching never changes this position. */
        private void drawCurrentLocation(Canvas canvas) {
            double lat=referenceLatitude(),lon=referenceLongitude();
            if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>90||Math.abs(lon)>180)return;
            float x=projectX(lon),y=projectY(lat),radius=dp(getContext(),5);
            if(x < -radius*3 || x > getWidth()+radius*3 || y < -radius*3 || y > getHeight()+radius*3)return;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x403493fa);canvas.drawCircle(x,y,radius*2.5f,paint);
            paint.setColor(Color.WHITE);canvas.drawCircle(x,y,radius+dp(getContext(),2),paint);
            paint.setColor(0xff1674e8);canvas.drawCircle(x,y,radius,paint);
        }

        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if(!closed){removeCallbacks(locationRefresh);post(locationRefresh);}
        }

        private boolean drawParent(Canvas canvas,MapTileSource.Tile tile,RectF bounds,MapTileSource source,Paint bitmapPaint){
            for(int z=tile.zoom-1;z>=Math.max(0,tile.zoom-5);z--){int factor=1<<(tile.zoom-z);Bitmap parent=source.bitmap(z+"-"+(tile.x/factor)+"-"+(tile.y/factor));if(parent==null)continue;
                int size=256/factor,x=(tile.x%factor)*size,y=(tile.y%factor)*size;
                canvas.drawBitmap(parent,new Rect(x,y,x+size,y+size),bounds,bitmapPaint);return true;
            }return false;
        }
        private float projectX(double lon){return (float)(getWidth()/2.0+MapProjection.deltaX(MapProjection.x(lon),centerX)*world());}
        private float projectY(double lat){return (float)(getHeight()/2.0+(MapProjection.y(lat)-centerY)*world());}

        /** Each segment takes the shortest horizontal wrap, splitting at the dateline when needed. */
        private void drawRoute(Canvas canvas,boolean markers) {
            if(route.isEmpty() || getWidth()<=0 || getHeight()<=0)return;
            double pixels=world();float radius=Math.max(11,tileSize/20f);
            int saved=canvas.save();
            if(zoom==0)canvas.clipRect((float)((getWidth()-pixels)/2),(float)((getHeight()-pixels)/2),(float)((getWidth()+pixels)/2),(float)((getHeight()+pixels)/2));
            paint.setStyle(Paint.Style.FILL);paint.setStrokeWidth(Math.max(2,tileSize/90f));
            for(int i=0;i<route.size();i++) {
                double[] point=route.get(i);
                double pointX=MapProjection.x(point[1]);
                double x=getWidth()/2.0+MapProjection.deltaX(pointX,centerX)*pixels;
                double y=getHeight()/2.0+(MapProjection.y(point[0])-centerY)*pixels;
                if(!markers && i>0) {
                    double[] previous=route.get(i-1);
                    double previousX=MapProjection.x(previous[1]);
                    double start=getWidth()/2.0+MapProjection.deltaX(previousX,centerX)*pixels;
                    double end=start+MapProjection.deltaX(pointX,previousX)*pixels;
                    double startY=getHeight()/2.0+(MapProjection.y(previous[0])-centerY)*pixels;
                    int first=(int)Math.ceil(-Math.max(start,end)/pixels),last=(int)Math.floor((getWidth()-Math.min(start,end))/pixels);
                    paint.setColor(routeVisited>=0&&i<=routeVisited?Color.rgb(154,160,166):Color.rgb(25,103,190));
                    for(int repeat=first;repeat<=last && repeat<first+32;repeat++)canvas.drawLine((float)(start+repeat*pixels),(float)startY,(float)(end+repeat*pixels),(float)y,paint);
                }
                if(markers) {
                    int first=(int)Math.ceil((-radius-x)/pixels),last=(int)Math.floor((getWidth()+radius-x)/pixels);
                    for(int repeat=first;repeat<=last && repeat<first+32;repeat++) {
                        float shownX=(float)(x+repeat*pixels),shownY=(float)y;
                        if(shownY < -radius || shownY > getHeight()+radius)continue;
                        paint.setColor(Color.WHITE);canvas.drawCircle(shownX,shownY,radius+2,paint);
                        paint.setColor(routeVisited<0?Color.rgb(25,103,190):i<routeVisited?Color.rgb(154,160,166):i==routeVisited?Color.rgb(30,142,62):Color.rgb(25,103,190));
                        canvas.drawCircle(shownX,shownY,radius,paint);
                        paint.setTextSize(radius*1.1f);paint.setTextAlign(Paint.Align.CENTER);paint.setColor(Color.WHITE);
                        int label=routeLabels!=null&&i<routeLabels.length?routeLabels[i]:i+1;
                        Paint.FontMetrics font=paint.getFontMetrics();canvas.drawText(Integer.toString(label),shownX,shownY-(font.ascent+font.descent)/2,paint);
                    }
                }
            }
            canvas.restoreToCount(saved);
        }

        @Override public boolean onKeyDown(int key,KeyEvent event){
            if(closed||getWidth()<=0||getHeight()<=0||event.isCtrlPressed()||event.isAltPressed())return super.onKeyDown(key,event);
            double dx=0,dy=0;
            switch(key){
                case KeyEvent.KEYCODE_DPAD_LEFT:dx=-getWidth()/5.0;break;
                case KeyEvent.KEYCODE_DPAD_RIGHT:dx=getWidth()/5.0;break;
                case KeyEvent.KEYCODE_DPAD_UP:dy=-getHeight()/5.0;break;
                case KeyEvent.KEYCODE_DPAD_DOWN:dy=getHeight()/5.0;break;
                case KeyEvent.KEYCODE_PLUS:case KeyEvent.KEYCODE_EQUALS:case KeyEvent.KEYCODE_NUMPAD_ADD:zoom(1);return true;
                case KeyEvent.KEYCODE_MINUS:case KeyEvent.KEYCODE_NUMPAD_SUBTRACT:zoom(-1);return true;
                case KeyEvent.KEYCODE_ENTER:case KeyEvent.KEYCODE_DPAD_CENTER:
                    poiLayer.clearSelection();latitude=MapProjection.latitude(centerY);longitude=MapProjection.longitude(centerX);
                    updateSelection();invalidate();return true;
                default:return super.onKeyDown(key,event);
            }
            if(zoom!=0||zoomScale>1){centerX=MapProjection.offsetX(centerX,dx,world());centerY=MapProjection.offsetY(centerY,dy,world());viewportChanged();}
            return true;
        }
        public boolean onTouchEvent(MotionEvent event) {
            pinch.onTouchEvent(event);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    requestFocus();getParent().requestDisallowInterceptTouchEvent(true);
                    downX = previousX = event.getX(); downY = previousY = event.getY(); dragged = false; multiTouch = false; return true;
                case MotionEvent.ACTION_POINTER_DOWN: multiTouch = true; return true;
                case MotionEvent.ACTION_MOVE:
                    if (multiTouch) return true;
                    float x = event.getX(), y = event.getY();
                    if (Math.hypot(x - downX, y - downY) > slop) dragged = true;
                    if (dragged && (zoom != 0 || zoomScale>1)) {
                        centerX = MapProjection.offsetX(centerX, previousX - x, world());
                        centerY = MapProjection.offsetY(centerY, previousY - y, world());
                        viewportChanged();
                    }
                    previousX = x; previousY = y; return true;
                case MotionEvent.ACTION_UP:
                    boolean insideWorld = zoom != 0 || (Math.abs(event.getX() - getWidth() / 2.0) <= world() / 2 && Math.abs(event.getY() - getHeight() / 2.0) <= world() / 2);
                    if (!dragged && !multiTouch) {
                        // Browsing marker details never moves the destination; movement needs an explicit action.
                        List<JSONObject> hits = poiLayer.hasLayers() ? poiLayer.hits(event.getX(), event.getY()) : Collections.<JSONObject>emptyList();
                        if (!hits.isEmpty()) { performClick(); poiLayer.openDetails(hits); getParent().requestDisallowInterceptTouchEvent(false); return true; }
                        if (insideWorld) {
                            poiLayer.clearSelection();
                            longitude = MapProjection.longitude(MapProjection.offsetX(centerX, event.getX() - getWidth() / 2.0, world()));
                            latitude = MapProjection.latitude(MapProjection.offsetY(centerY, event.getY() - getHeight() / 2.0, world()));
                            updateSelection(); invalidate(); performClick();
                        }
                    }
                    getParent().requestDisallowInterceptTouchEvent(false); return true;
                case MotionEvent.ACTION_CANCEL: getParent().requestDisallowInterceptTouchEvent(false); return true;
                default: return true;
            }
        }
        public boolean performClick() { super.performClick(); return true; }

        void close() {
            removeCallbacks(locationRefresh);
            if (closed) return;
            closed = true;
            closeBackdrop();
            closeLightweight();
            poiLayer.close();
            grid.close();
            tiles.close();
        }
        protected void onDetachedFromWindow() { close(); super.onDetachedFromWindow(); }
    }
}
