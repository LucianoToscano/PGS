package dev.pgs;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;

/** Draws and makes tappable the game-loaded nearby points (stops/gyms/raids) over the map.
 *  All map coupling is explicit: a {@link Projector} places lat/lon on screen, a {@link Snapshots}
 *  feeds the point data, a themed context hosts the detail dialogs, and a redraw callback
 *  requests frames. Map gestures, routes and selection stay in the dialog's view. */
final class MapPoiLayer {
    /** Screen placement for a lat/lon against the live viewport, plus the drawable bounds. */
    interface Projector {
        float screenX(double lon);
        float screenY(double lat);
        int width();
        int height();
        default int zoom(){return 14;}
    }
    /** The nearby-point feed; opening the layer signals the game to keep snapshots fresh. */
    interface Snapshots {
        void setOpen(boolean open);
        String read();
        default boolean demo(){return false;}
    }

    private final Context context; // asset access and density
    private final Context dialogContext; // themed chrome for POI detail dialogs
    private final Projector projector;
    private final Snapshots snapshots;
    private final Runnable invalidate;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    // Compact gym defender count has its own paints so the shared marker style is never disturbed.
    private final Paint labelFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    // A Team GO Rocket stop: the stop art darkened to the in-game near-black, keeping a hint of its shape.
    private final Paint rocketStopPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    {
        ColorMatrix dark = new ColorMatrix(); dark.setSaturation(0);
        dark.postConcat(new ColorMatrix(new float[]{.32f,0,0,0,8, 0,.30f,0,0,6, 0,0,.34f,0,10, 0,0,0,1,0}));
        rocketStopPaint.setColorFilter(new ColorMatrixColorFilter(dark));
    }
    private final Paint labelOutline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path gymFrame = new Path();
    // Raid-boss base-species id -> English game name, read once from the bundled table (null if unreadable).
    private Map<String, String> bossNames;
    private boolean bossNamesLoaded;
    private final List<AlertDialog> poiDialogs = new ArrayList<>();
    private final Runnable poiRefresh = this::refresh;
    private int layers;
    private TextView poiStatus;
    private JSONArray pois = new JSONArray();
    private String lastPois = "";
    private boolean closed;
    private JSONObject selection;
    private Runnable selectionChanged;
    private WorldMapDialog.DestinationListener walk, teleport;

    void setDestinationActions(WorldMapDialog.DestinationListener walk, WorldMapDialog.DestinationListener teleport) {
        this.walk = walk; this.teleport = teleport;
    }

    MapPoiLayer(Context context, Context dialogContext, Projector projector, Snapshots snapshots, Runnable invalidate) {
        this.context = context; this.dialogContext = dialogContext; this.projector = projector;
        this.snapshots = snapshots; this.invalidate = invalidate;
        for (String icon : new String[]{"stop.png","gym.png","raid-normal.png","raid-rare.png","raid-legendary.png","raid-primal.png","raid-ultra.png","raid-shadow.png","raid-active.png","raid-mega-active.png","raid-primal-active.png","raid-shadow-active.png"}) loadIcon(icon);
        // White glyphs on a dark outline keep the count legible over any street colour.
        labelFill.setColor(Color.WHITE); labelFill.setTextAlign(Paint.Align.CENTER); labelFill.setFakeBoldText(true);
        labelOutline.setColor(Color.rgb(20, 24, 28)); labelOutline.setTextAlign(Paint.Align.CENTER);
        labelOutline.setStyle(Paint.Style.STROKE); labelOutline.setFakeBoldText(true);
    }

    boolean hasLayers() { return layers != 0; }
    void setLayer(int bit, boolean on) {
        layers = on ? layers | bit : layers & ~bit;
        if(selection!=null&&!poiVisible(selection,System.currentTimeMillis()))clearSelection();
    }
    void setSelectionChanged(Runnable listener){selectionChanged=listener;}
    JSONObject selected(){return selection;}
    void notifySelection(){if(selectionChanged!=null)selectionChanged.run();}
    void clearSelection(){selection=null;notifySelection();invalidate.run();}
    private boolean selectedPoint(JSONObject point){
        if(selection==null)return false;
        String id=selection.optString("id","");
        return !id.isEmpty()&&id.equals(point.optString("id",""));
    }
    private void selectPoint(JSONObject point){
        String id=point.optString("id","");
        JSONObject live=id.isEmpty()?null:findPoi(id);
        if(!validPoint(point))return;
        selection=live!=null&&validPoint(live)?live:point;notifySelection();invalidate.run();
    }
    boolean selectionFresh(){
        if(selection==null)return false;
        JSONObject live=findPoi(selection.optString("id",""));
        return live!=null&&validPoint(live);
    }
    private static boolean validPoint(JSONObject p){
        double lat=p.optDouble("lat",Double.NaN),lon=p.optDouble("lon",Double.NaN);
        return Double.isFinite(lat)&&Double.isFinite(lon)&&Math.abs(lat)<=90&&Math.abs(lon)<=180;
    }
    private static String tr(String en,String pt){return "pt-BR".equals(I18n.language())?pt:I18n.t(en);}
    private String displayName(JSONObject p){return displayName(p,System.currentTimeMillis());}
    private String displayName(JSONObject p,long now){
        String name=p.optString("name","").trim();
        if(!name.isEmpty()&&!"null".equals(name))return name;
        if(p.optLong("raidEnd",0)>now&&!p.optBoolean("egg")){
            int boss=p.optInt("boss",0);String species=boss>0?bossName(boss):null;
            if(species!=null)return species;
        }
        return poiShortLabel(p,now);
    }
    private double distance(JSONObject p,double lat,double lon){
        if(!validPoint(p)||!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>90||Math.abs(lon)>180)return Double.POSITIVE_INFINITY;
        return RouteStart.meters(lat,lon,p.optDouble("lat"),p.optDouble("lon"));
    }
    private long eventEnd(JSONObject p,long now){
        long end=p.optLong("raidEnd",0),incident=p.optLong("incidentEnd",0);
        if(end>now)return end;if(incident>now)return incident;return Long.MAX_VALUE;
    }
    String cardTitle(){return selection==null?"":displayName(selection);}
    String cardText(double lat,double lon){
        if(selection==null)return "";
        JSONObject p=selection;
        double d=distance(p,lat,lon);
        String status=selectionFresh()?tr("Loaded; validity not supplied","Carregado; validade não informada"):tr("Last known data","Último dado conhecido");
        long now=System.currentTimeMillis(),end=eventEnd(p,now);
        if(selectionFresh()&&end!=Long.MAX_VALUE)status=tr("Ends in ","Termina em ")+countdown(end-now);
        else if(selectionFresh()&&(p.optLong("raidEnd",0)>0||p.optLong("incidentEnd",0)>0))status=tr("Event ended","Evento encerrado");
        return (snapshots.demo()?tr("Demo — ","Demonstração — "):"")+poiShortLabel(p)+" · "+(Double.isFinite(d)?RouteStart.distance(d):"—")+"\n"+
            CoordinateClipboard.text(p.optDouble("lat"),p.optDouble("lon"))+"\n"+status;
    }
    void showSelectedDetails(){if(selection!=null)showPoiDetails(selection);}

    /** List only the available, currently enabled snapshot categories. No global coverage claim. */
    void openNearby(double referenceLat,double referenceLon,java.util.function.Consumer<JSONObject> reveal){
        if(closed)return;
        android.widget.LinearLayout content=new android.widget.LinearLayout(dialogContext);
        content.setOrientation(android.widget.LinearLayout.VERTICAL);content.setPadding(dp(12),dp(4),dp(12),dp(4));
        TextView count=new TextView(dialogContext);content.addView(count);
        TextView coverage=new TextView(dialogContext);coverage.setTextSize(11);
        coverage.setText(tr("Only loaded Stops, Gyms, Raids and Rocket encounters are listed. Weather, Power Spots and official Routes are not provided by this snapshot.",
            "São listados apenas PokéStops, Ginásios, Reides e encontros Rocket carregados. Clima, Pontos de Poder e Rotas oficiais não são fornecidos por este snapshot."));
        content.addView(coverage);
        android.widget.EditText query=new android.widget.EditText(dialogContext);
        query.setSingleLine(true);query.setHint(tr("Search loaded places","Buscar recursos carregados"));content.addView(query);
        android.widget.Spinner order=new android.widget.Spinner(dialogContext);
        String[] options={tr("Distance","Distância"),tr("Name","Nome"),tr("Event end","Fim do evento")};
        android.widget.ArrayAdapter<String> orders=new android.widget.ArrayAdapter<>(dialogContext,android.R.layout.simple_spinner_item,options);
        orders.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);order.setAdapter(orders);content.addView(order);
        android.widget.LinearLayout filters=new android.widget.LinearLayout(dialogContext);
        android.widget.Spinner category=new android.widget.Spinner(dialogContext),tier=new android.widget.Spinner(dialogContext);
        String[] categories={tr("All active layers","Todas as camadas ativas"),tr("Stops","Paradas"),tr("Gyms","Ginásios"),tr("Raids","Reides"),"Team GO Rocket"};
        android.widget.ArrayAdapter<String> categoryAdapter=new android.widget.ArrayAdapter<>(dialogContext,android.R.layout.simple_spinner_item,categories);
        categoryAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);category.setAdapter(categoryAdapter);
        String[] tiers={tr("All levels","Todos os níveis"),tr("Level 1","Nível 1"),tr("Level 2","Nível 2"),tr("Level 3","Nível 3"),tr("Level 4","Nível 4"),tr("Level 5","Nível 5"),tr("Level 6","Nível 6"),tr("Other supplied tier","Outro nível informado"),tr("Unknown level","Nível não informado")};
        android.widget.ArrayAdapter<String> tierAdapter=new android.widget.ArrayAdapter<>(dialogContext,android.R.layout.simple_spinner_item,tiers);
        tierAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);tier.setAdapter(tierAdapter);
        category.setContentDescription(tr("Resource category","Categoria do recurso"));tier.setContentDescription(tr("Raid level","Nível da reide"));
        filters.addView(category,new android.widget.LinearLayout.LayoutParams(0,dp(48),1));
        filters.addView(tier,new android.widget.LinearLayout.LayoutParams(0,dp(48),1));content.addView(filters);
        int[] categoryValues={MapPoiFilter.ALL,MapPoiFilter.STOP,MapPoiFilter.GYM,MapPoiFilter.RAID,MapPoiFilter.ROCKET};
        android.widget.ListView list=new android.widget.ListView(dialogContext);
        int listHeight=Math.max(dp(96),Math.min(dp(260),context.getResources().getDisplayMetrics().heightPixels/3));
        content.addView(list,new android.widget.LinearLayout.LayoutParams(-1,listHeight));
        final List<JSONObject> rows=new ArrayList<>();
        final android.widget.ArrayAdapter<String> labels=new android.widget.ArrayAdapter<>(dialogContext,android.R.layout.simple_list_item_1,new ArrayList<String>());
        list.setAdapter(labels);
        Runnable rebuild=()->{
            rows.clear();long now=System.currentTimeMillis();
            int cat=categoryValues[Math.max(0,category.getSelectedItemPosition())];
            int level=Math.max(0,tier.getSelectedItemPosition());tier.setEnabled(cat==MapPoiFilter.RAID);
            String needle=query.getText().toString().trim().toLowerCase(Locale.ROOT);
            for(int i=0;i<pois.length();i++){
                JSONObject p=pois.optJSONObject(i);
                if(p==null||!validPoint(p)||!MapPoiFilter.matches(availableCategories(p,now),cat,level,p.optString("tier","")))continue;
                String name=displayName(p,now)+" "+poiShortLabel(p,now)+" "+CoordinateClipboard.text(p.optDouble("lat"),p.optDouble("lon"));
                if(name.toLowerCase(Locale.ROOT).contains(needle))rows.add(p);
            }
            int mode=order.getSelectedItemPosition();
            java.util.Collections.sort(rows,(a,b)->{
                int cmp=mode==1?displayName(a,now).compareToIgnoreCase(displayName(b,now)):
                    mode==2?Long.compare(eventEnd(a,now),eventEnd(b,now)):Double.compare(distance(a,referenceLat,referenceLon),distance(b,referenceLat,referenceLon));
                return cmp!=0?cmp:a.optString("id","").compareTo(b.optString("id",""));
            });
            labels.clear();
            for(JSONObject p:rows){
                double d=distance(p,referenceLat,referenceLon);long end=eventEnd(p,now);
                labels.add(displayName(p,now)+" · "+(Double.isFinite(d)?RouteStart.distance(d):"—")+"\n"+
                    poiShortLabel(p,now)+(end==Long.MAX_VALUE?"":" · "+countdown(end-now)));
            }
            count.setText((snapshots.demo()?tr("Demo — ","Demonstração — "):"")+rows.size()+" · "+tr("Loaded points; active layers","Pontos carregados; camadas ativas")+
                (rows.isEmpty()?"\n"+tr("No results for the current filters.","Nenhum resultado para os filtros atuais."):""));
        };
        query.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){rebuild.run();}
            public void afterTextChanged(android.text.Editable s){}
        });
        android.widget.AdapterView.OnItemSelectedListener filterChange=new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(android.widget.AdapterView<?> p,android.view.View v,int position,long id){rebuild.run();}
            public void onNothingSelected(android.widget.AdapterView<?> p){}
        };
        order.setOnItemSelectedListener(filterChange);category.setOnItemSelectedListener(filterChange);tier.setOnItemSelectedListener(filterChange);
        AlertDialog dialog=new AlertDialog.Builder(dialogContext).setTitle(tr("Nearby resources","Recursos próximos"))
            .setView(content).setNegativeButton(I18n.t("Close"),null).setNeutralButton(tr("Refresh","Atualizar"),null)
            .setPositiveButton(tr("Batch route","Rota em lote"),null).create();
        list.setOnItemClickListener((parent,view,position,id)->{
            if(position<0||position>=rows.size())return;
            JSONObject row=rows.get(position),p=findPoi(row.optString("id",""));
            int cat=categoryValues[Math.max(0,category.getSelectedItemPosition())];
            if(p==null||!validPoint(p)||!MapPoiFilter.matches(availableCategories(p,System.currentTimeMillis()),cat,
                Math.max(0,tier.getSelectedItemPosition()),p.optString("tier",""))){
                rebuild.run();android.widget.Toast.makeText(context,tr("Resource no longer available.","Recurso não está mais disponível."),android.widget.Toast.LENGTH_SHORT).show();return;
            }
            dialog.dismiss();selectPoint(p);reveal.accept(p);
        });
        dialog.setOnShowListener(d->{
            MapTheme.style(content);MapTheme.styleButtons(dialog);
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{refresh();rebuild.run();});
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                if(!(context instanceof android.app.Activity)||closed)return;
                int cat=categoryValues[Math.max(0,category.getSelectedItemPosition())],level=Math.max(0,tier.getSelectedItemPosition());
                String needle=query.getText().toString().trim().toLowerCase(Locale.ROOT);
                chooseBatch((android.app.Activity)context,dialog,new ArrayList<>(rows),cat,level,needle,rebuild);
            });
        });
        registerPoiDialog(dialog);dialog.show();rebuild.run();
    }

    private void chooseBatch(android.app.Activity activity,AlertDialog parent,List<JSONObject> displayed,int category,int level,String needle,Runnable rebuild){
        if(closed)return;
        if(displayed.isEmpty()){android.widget.Toast.makeText(context,tr("No results to select.","Nenhum resultado para selecionar."),android.widget.Toast.LENGTH_SHORT).show();return;}
        if(displayed.size()>GpxCodec.MAX_POINTS){android.widget.Toast.makeText(context,tr("Narrow your filters before creating a route.","Refine os filtros antes de criar uma rota."),android.widget.Toast.LENGTH_SHORT).show();return;}
        long now=System.currentTimeMillis();
        List<RoutePlanner.SnapshotPoint> shown=new ArrayList<>();List<String> labels=new ArrayList<>();
        java.util.Set<String> seen=new java.util.HashSet<>();
        for(JSONObject row:displayed){
            String id=row.optString("id","");
            if(id.isEmpty()||!validPoint(row)||!seen.add(id))continue;
            shown.add(new RoutePlanner.SnapshotPoint(id,row.optDouble("lat"),row.optDouble("lon")));
            labels.add(displayName(row,now)+"\n"+CoordinateClipboard.text(row.optDouble("lat"),row.optDouble("lon")));
        }
        if(shown.isEmpty()){android.widget.Toast.makeText(context,tr("No identified resources to select.","Nenhum recurso identificado para selecionar."),android.widget.Toast.LENGTH_SHORT).show();return;}
        boolean[] selected=new boolean[shown.size()];
        String title=(snapshots.demo()?tr("Demo: ","Demonstração: "):"")+tr("Select route stops","Selecionar paradas da rota");
        AlertDialog chooser=new AlertDialog.Builder(dialogContext).setTitle(title)
            .setMultiChoiceItems(labels.toArray(new String[0]),selected,(d,which,on)->selected[which]=on)
            .setNegativeButton(I18n.t("Cancel"),null).setNeutralButton(tr("Select all / clear","Marcar todos / limpar"),null)
            .setPositiveButton(tr("Review","Revisar"),null).create();
        chooser.setOnShowListener(d->{
            MapTheme.styleButtons(chooser);
            chooser.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
                boolean all=true;for(boolean value:selected)all&=value;
                for(int i=0;i<selected.length;i++){selected[i]=!all;chooser.getListView().setItemChecked(i,!all);}
            });
            chooser.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                if(closed||!parent.isShowing())return;
                int total=0;for(boolean value:selected)if(value)total++;
                if(total==0){android.widget.Toast.makeText(context,tr("Select at least one resource.","Selecione pelo menos um recurso."),android.widget.Toast.LENGTH_SHORT).show();return;}
                // Read current snapshot at confirmation, reapplying all active filters and exact coordinates.
                refresh();long freshNow=System.currentTimeMillis();Map<String,RoutePlanner.SnapshotPoint> eligible=new HashMap<>();
                for(int i=0;i<pois.length();i++){
                    JSONObject p=pois.optJSONObject(i);
                    if(p==null||!validPoint(p)||!MapPoiFilter.matches(availableCategories(p,freshNow),category,level,p.optString("tier","")))continue;
                    String text=displayName(p,freshNow)+" "+poiShortLabel(p,freshNow)+" "+CoordinateClipboard.text(p.optDouble("lat"),p.optDouble("lon"));
                    String id=p.optString("id","");
                    if(!id.isEmpty()&&text.toLowerCase(Locale.ROOT).contains(needle))
                        eligible.putIfAbsent(id,new RoutePlanner.SnapshotPoint(id,p.optDouble("lat"),p.optDouble("lon")));
                }
                GpxRoute route;
                try{route=RoutePlanner.fromSnapshotSelection(tr("Filtered resources","Recursos filtrados"),shown,selected,eligible);}
                catch(IllegalArgumentException changed){
                    chooser.dismiss();rebuild.run();
                    android.widget.Toast.makeText(context,tr("A selected resource changed. Review the refreshed list.","Um recurso selecionado mudou. Revise a lista atualizada."),android.widget.Toast.LENGTH_LONG).show();return;
                }
                chooser.dismiss();parent.dismiss();
                GpxRouteDialog.reviewBatch(activity,route,snapshots.demo());
            });
        });
        registerPoiDialog(chooser);chooser.show();
    }
    void setStatusView(TextView status) { poiStatus = status; }

    void refresh() {
        if (closed) return; snapshots.setOpen(layers != 0);
        String snapshot = snapshots.read();if(snapshot==null)snapshot="";
        if (!snapshot.equals(lastPois)) {
            lastPois=snapshot;
            try{JSONObject data=new JSONObject(snapshot);pois=data.has("error")?null:data.optJSONArray("points");}
            catch(Exception e){pois=null;}
            if(pois==null)pois=new JSONArray();invalidate.run();
        }
        if (poiStatus != null) {
            String message;
            if (layers == 0) message = tr("Nearby layers off","Camadas de recursos desativadas");
            else if (snapshot.isEmpty()) message = tr("Waiting for nearby game locations","Aguardando locais próximos do jogo");
            else {
                boolean unavailable;
                try { JSONObject data=new JSONObject(snapshot);unavailable=data.has("error")||data.optJSONArray("points")==null; }
                catch (Exception ignored) { unavailable=true; }
                message=unavailable?tr("Nearby layers unavailable","Recursos próximos indisponíveis"):
                    tr("Nearby locations loaded by the game","Locais próximos carregados pelo jogo")+" ("+pois.length()+")";
            }
            if(snapshots.demo())message=layers==0?tr("Demo layers off","Camadas demonstrativas desativadas"):
                tr("Demo","Demonstração")+" — "+pois.length()+" "+tr("fictional points","pontos fictícios");
            poiStatus.setText(message);
        }
        if(selection!=null){
            JSONObject live=findPoi(selection.optString("id",""));
            if(live!=null&&validPoint(live))selection=live;
            notifySelection();
        }
        invalidate.run(); main.removeCallbacks(poiRefresh); main.postDelayed(poiRefresh, 1000);
    }

    void draw(Canvas canvas) {
        if (layers == 0) return; float radius = dp(MapOptics.markerRadiusDp(projector.zoom())); long now = System.currentTimeMillis();
        for (int i = 0; i < pois.length(); i++) { JSONObject point = pois.optJSONObject(i); if (point == null || !poiVisible(point, now)) continue;
            double lat = point.optDouble("lat", Double.NaN), lon = point.optDouble("lon", Double.NaN); if (!Double.isFinite(lat) || !Double.isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180) continue;
            float x = projector.screenX(lon), y = projector.screenY(lat);
            float extent = radius+dp(20);
            if (x < -radius - 3 || x > projector.width() + radius + 3 || y < -extent || y > projector.height() + radius + 3) continue;
            if(selectedPoint(point)){
                paint.setStyle(Paint.Style.FILL);paint.setColor(Color.WHITE);canvas.drawCircle(x,y,radius+dp(5),paint);
                paint.setColor(0xff145ad0);canvas.drawCircle(x,y,radius+dp(3),paint);
            }
            if(MapOptics.detailedMarkers(projector.zoom()))drawMarker(canvas, point, x, y, radius, now);
            else{
                paint.setStyle(Paint.Style.FILL);paint.setColor(Color.WHITE);canvas.drawCircle(x,y,radius+dp(1),paint);
                paint.setColor(point.optLong("raidEnd",0)>now&&(layers&4)!=0?0xfff47d38:
                    "stop".equals(point.optString("kind"))?(rocketName(point,now)!=null?0xff414750:0xff20b9ee):teamColor(point.optString("team")));
                canvas.drawCircle(x,y,radius,paint);
            }
        }
    }

    /** Shared layer/time gate so only on-screen, currently drawn markers can be tapped. */
    private boolean poiVisible(JSONObject point, long now) {
        return availableCategories(point,now)!=0;
    }
    private int availableCategories(JSONObject point,long now){
        return MapPoiFilter.available(point.optString("kind"),layers,point.optLong("raidEnd",0),
            point.optInt("incident",0),point.optLong("incidentEnd",0),now);
    }

    private void drawMarker(Canvas canvas, JSONObject point, float x, float y, float radius, long now) {
        boolean showRaid = point.optLong("raidEnd") > now && (layers & 4) != 0;
        boolean stop = "stop".equals(point.optString("kind"));
        paint.setStyle(Paint.Style.FILL);
        if (showRaid) {
            // Draw category frames procedurally; use only already bundled assets.
            boolean egg = point.optBoolean("egg");
            paint.setColor(0x35000000); canvas.drawCircle(x,y+dp(1),radius+dp(3),paint);
            paint.setColor(0xffff813b); canvas.drawCircle(x,y,radius+dp(2),paint);
            paint.setColor(Color.WHITE); canvas.drawCircle(x,y,radius-dp(1),paint);
            String tier = point.optString("tier","");
            // Snapshot has species but not a verified form. Show base art only for ordinary confirmed raids,
            // never predict an egg boss or substitute a base sprite for Mega/Primal/Shadow/unknown tiers.
            Bitmap icon = !egg && tier.matches("_?[135]") ? PgsAssetManager.species(context,point.optInt("boss",0)) : null;
            // Native raid eggs use the enum-resolved local RaidLevel, not the external feed tier or boss ID.
            if(egg&&!tier.isEmpty())icon=PgsAssetManager.raidEgg(point.optInt("level",0));
            if(icon==null)icon=loadIcon(raidIcon(point));
            drawIconOrFallback(canvas,icon,x,y,radius*.76f,egg?"E":"R",0xfff47d38);
            if(tier.matches("_?[13456]")){
                int level=tier.charAt(tier.length()-1)-'0';
                float dot=Math.max(dp(1),radius*.10f);
                for(int k=0;k<level;k++){
                    float dx=(k-(level-1)/2f)*dot*2.65f;
                    paint.setColor(0xffff813b);canvas.drawCircle(x+dx,y+radius*.92f,dot+dp(1),paint);
                    paint.setColor(Color.WHITE);canvas.drawCircle(x+dx,y+radius*.92f,dot,paint);
                }
            }
        } else if (stop) {
            Bitmap stopIcon = loadIcon("stop.png");
            boolean rocket = rocketName(point, now) != null;
            if (stopIcon != null && stopIcon.getWidth() > 0 && stopIcon.getHeight() > 0) {
                // Keep the actual cube silhouette; do not place it on an oversized white disc.
                // The stored point remains the center for projection and hit-testing.
                float scale = Math.min(2f * radius / stopIcon.getWidth(), 2f * radius / stopIcon.getHeight());
                float halfW = stopIcon.getWidth() * scale / 2f, halfH = stopIcon.getHeight() * scale / 2f;
                canvas.drawBitmap(stopIcon, null, new RectF(x - halfW, y - halfH, x + halfW, y + halfH), rocket ? rocketStopPaint : paint);
                if (rocket) { // small red "R" badge, like the Team GO Rocket mark over an invaded stop
                    float r = radius * .48f, bx = x + radius * .72f, by = y - radius * .72f;
                    paint.setColor(Color.WHITE); canvas.drawCircle(bx, by, r + dp(1), paint);
                    paint.setColor(Color.rgb(208, 32, 38)); canvas.drawCircle(bx, by, r, paint);
                    paint.setColor(Color.WHITE); paint.setTextAlign(Paint.Align.CENTER); paint.setFakeBoldText(true); paint.setTextSize(r * 1.4f);
                    canvas.drawText(I18n.t("R"), bx, by + r * .5f, paint); paint.setFakeBoldText(false);
                }
            } else {
                // Fallback only if the asset can't be decoded: vector cyan disc with a thin white halo and white "S".
                paint.setColor(Color.WHITE); canvas.drawCircle(x, y, radius + 2, paint);
                paint.setColor(Color.rgb(20, 157, 208)); canvas.drawCircle(x, y, radius, paint);
                paint.setColor(Color.WHITE); paint.setTextAlign(Paint.Align.CENTER); paint.setTextSize(radius * 1.25f); canvas.drawText(I18n.t("S"), x, y + radius * .43f, paint);
            }
        } else { // triangular team marker, with an existing emblem and no extra asset
            int team=teamColor(point.optString("team",null));
            gymFrame.reset();gymFrame.moveTo(x-radius*.90f,y-radius*.55f);
            gymFrame.quadTo(x-radius,y-radius*.95f,x-radius*.55f,y-radius*.95f);
            gymFrame.lineTo(x+radius*.55f,y-radius*.95f);
            gymFrame.quadTo(x+radius,y-radius*.95f,x+radius*.90f,y-radius*.55f);
            gymFrame.lineTo(x+radius*.23f,y+radius*.85f);
            gymFrame.quadTo(x,y+radius*1.12f,x-radius*.23f,y+radius*.85f);
            gymFrame.close();
            paint.setColor(team);canvas.drawPath(gymFrame,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(1.5f));paint.setColor(Color.WHITE);canvas.drawPath(gymFrame,paint);paint.setStyle(Paint.Style.FILL);
            drawIconOrFallback(canvas,loadIcon("gym.png"),x,y-radius*.15f,radius*.56f,"G",team);
        }
        if(showRaid)drawRaidTimer(canvas,point,x,y,radius,now);
        if (!stop) drawDefenderLabel(canvas, point, x, y, radius); // gyms and gym-hosted raids; never stops
    }

    /** Compact countdown uses only the confirmed raid timestamps, never an invented timer. */
    private void drawRaidTimer(Canvas canvas,JSONObject point,float x,float y,float radius,long now){
        long until=point.optBoolean("egg")?point.optLong("raidStart",0):point.optLong("raidEnd",0);
        if(until<=now||until-now>7L*24*60*60*1000)return;
        long seconds=(until-now+999)/1000;
        String time=seconds>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60):
            String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60);
        paint.setTextSize(dp(10));paint.setTextAlign(Paint.Align.CENTER);paint.setFakeBoldText(true);
        float half=paint.measureText(time)/2+dp(4),bottom=y-radius-dp(4),top=bottom-dp(15);
        RectF frame=new RectF(x-half,top,x+half,bottom);
        paint.setStyle(Paint.Style.FILL);paint.setColor(point.optBoolean("egg")?0xfffbdfab:0xffff8543);
        canvas.drawRoundRect(frame,dp(6),dp(6),paint);
        paint.setColor(point.optBoolean("egg")?0xff724b32:0xff342d29);
        Paint.FontMetrics fm=paint.getFontMetrics();
        canvas.drawText(time,x,(top+bottom-fm.ascent-fm.descent)/2,paint);
        paint.setFakeBoldText(false);
    }

    /** "(6-slots)/6" defenders just below a gym/raid marker; invalid or missing slots show "--/6". */
    private void drawDefenderLabel(Canvas canvas, JSONObject point, float x, float y, float radius) {
        int slots = point.optInt("slots", -1);
        String text = (slots >= 0 && slots <= 6) ? ((6 - slots) + "/6") : "--/6"; // 0 slots open = full (6/6), 6 open = empty (0/6)
        float textSize = Math.max(dp(9), radius * 0.78f);
        labelFill.setTextSize(textSize); labelOutline.setTextSize(textSize); labelOutline.setStrokeWidth(Math.max(2f, textSize / 5f));
        float baseline = y + radius + dp(3) + textSize; // sits beneath the white marker halo, within the tap reach
        canvas.drawText(text, x, baseline, labelOutline);
        canvas.drawText(text, x, baseline, labelFill);
    }

    private void drawIconOrFallback(Canvas canvas, Bitmap icon, float x, float y, float radius, String letter, int fallbackColor) {
        if (icon != null) {
            float scale=Math.min(2*radius/icon.getWidth(),2*radius/icon.getHeight());
            float w=icon.getWidth()*scale/2f,h=icon.getHeight()*scale/2f;
            RectF bounds = new RectF(x-w,y-h,x+w,y+h);
            canvas.drawBitmap(icon, null, bounds, paint); return;
        }
        paint.setStyle(Paint.Style.FILL); paint.setColor(fallbackColor); canvas.drawCircle(x, y, radius, paint);
        paint.setColor(Color.WHITE); paint.setTextAlign(Paint.Align.CENTER); paint.setTextSize(radius * 1.25f); canvas.drawText(letter, x, y + radius * .43f, paint);
    }

    /** Asset name for a raid cue, chosen from the game-resolved tier text (never the icon file name). */
    private static String raidIcon(JSONObject point) {
        String tier = point.optString("tier", ""); String n = tier.toLowerCase(Locale.US);
        boolean egg = point.optBoolean("egg");
        if (n.contains("shadow")) return egg ? "raid-shadow.png" : "raid-shadow-active.png";
        if (n.contains("primal")) return egg ? "raid-primal.png" : "raid-primal-active.png";
        if (n.contains("ultra")) return "raid-ultra.png";
        if (n.contains("mega")) return "raid-mega-active.png";
        if (!egg) return "raid-active.png";
        if (tier.matches("_?[1-5]")) {
            int level = tier.charAt(tier.length() - 1) - '0';
            return level >= 5 ? "raid-legendary.png" : level >= 3 ? "raid-rare.png" : "raid-normal.png";
        }
        return "raid-active.png"; // Unknown/special tier: generic cue, never guess egg rarity.
    }
    /** Team colour keyed on the game-resolved constant name, so no numeric team id is assumed. */
    private static int teamColor(String name) {
        if (name == null) return Color.rgb(150, 150, 150);
        String n = name.toLowerCase(Locale.US);
        if (n.contains("mystic") || n.contains("blue")) return Color.rgb(29, 120, 230);
        if (n.contains("valor") || n.contains("red")) return Color.rgb(221, 60, 60);
        if (n.contains("instinct") || n.contains("yellow")) return Color.rgb(240, 190, 30);
        return Color.rgb(150, 150, 150);
    }
    private Bitmap loadIcon(String name) {
        return PgsAssetManager.gameMapIcon(context,name);
    }

    /** Visible markers within the tap radius, nearest first; respects the active layers. */
    List<JSONObject> hits(float px, float py) {
        List<JSONObject> hits = new ArrayList<>(); final List<Double> distances = new ArrayList<>();
        long now = System.currentTimeMillis(); float reach = dp(MapOptics.markerTapRadiusDp(projector.zoom()));
        for (int i = 0; i < pois.length(); i++) { JSONObject point = pois.optJSONObject(i); if (point == null || !poiVisible(point, now)) continue;
            double lat = point.optDouble("lat", Double.NaN), lon = point.optDouble("lon", Double.NaN); if (!Double.isFinite(lat) || !Double.isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180) continue;
            double dx = px - projector.screenX(lon), dy = py - projector.screenY(lat), distance = Math.hypot(dx, dy);
            boolean labelHit = MapOptics.detailedMarkers(projector.zoom())&&!"stop".equals(point.optString("kind")) && Math.abs(dx) <= dp(18) && dy >= 0 && dy <= dp(MapOptics.markerRadiusDp(projector.zoom())+18);
            if (distance <= reach || labelHit) { hits.add(point); distances.add(distance); }
        }
        List<Integer> order = new ArrayList<>(); for (int i = 0; i < hits.size(); i++) order.add(i);
        java.util.Collections.sort(order, (a, b) -> Double.compare(distances.get(a), distances.get(b)));
        List<JSONObject> sorted = new ArrayList<>(); for (int i : order) sorted.add(hits.get(i)); return sorted;
    }

    void openDetails(List<JSONObject> hits) {
        if (closed || hits.isEmpty()) return;
        if (hits.size() == 1) { if(selectionChanged!=null)selectPoint(hits.get(0));else showPoiDetails(hits.get(0)); return; }
        String[] labels = new String[hits.size()]; for (int i = 0; i < labels.length; i++) labels[i] = poiShortLabel(hits.get(i));
        AlertDialog chooser = ChoiceList.attach(new AlertDialog.Builder(dialogContext).setTitle(I18n.format("Nearby here (%1$s)", String.valueOf((Object)(hits.size()))))
            .setNegativeButton(I18n.t("Close"), null).create(), labels, which -> {if(selectionChanged!=null)selectPoint(hits.get(which));else showPoiDetails(hits.get(which));});
        registerPoiDialog(chooser); chooser.show();
    }
    private String poiShortLabel(JSONObject point){return poiShortLabel(point,System.currentTimeMillis());}
    private String poiShortLabel(JSONObject point,long now) {
        if (point.optLong("raidEnd") > now) { String tier = point.optString("tier", ""); return "Raid" + (tier.isEmpty() ? "" : " " + tier) + (point.optBoolean("egg") ? " (egg)" : ""); }
        if ("stop".equals(point.optString("kind"))) { String rocket = rocketName(point, now); return rocket == null ? "PokéStop" : "PokéStop · Team GO Rocket " + rocket; }
        String team = point.optString("team", ""); return "Gym" + (team.isEmpty() ? "" : " (" + team + ")");
    }
    private void registerPoiDialog(AlertDialog dialog) {
        poiDialogs.add(dialog); dialog.setOnDismissListener(d -> poiDialogs.remove(dialog));
    }
    private void showPoiDetails(JSONObject initial) {
        if (closed) return;
        final String id = initial.optString("id", "");
        final TextView body = new TextView(dialogContext);
        int pad = dp(18); body.setPadding(pad, pad, pad, pad); body.setTextSize(14);
        final double latitude = initial.optDouble("lat", Double.NaN), longitude = initial.optDouble("lon", Double.NaN);
        final boolean valid = Double.isFinite(latitude) && Double.isFinite(longitude) && Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180;
        AlertDialog.Builder builder = new AlertDialog.Builder(dialogContext).setTitle(poiTitle(initial)).setView(body).setNegativeButton(I18n.t("Close"), null);
        if (walk != null) builder.setNeutralButton(I18n.t("Walk"), null);
        if (teleport != null) builder.setPositiveButton(I18n.t("Teleport"), null);
        final AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            MapTheme.styleButtons(dialog);
            if (walk != null) {
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(valid);
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                    if (!closed && walk.onDestination(latitude, longitude)) dialog.dismiss();
                });
            }
            if (teleport != null) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(valid);
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    if (!closed && teleport.onDestination(latitude, longitude)) dialog.dismiss();
                });
            }
        });
        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            if (closed || !dialog.isShowing()) return;
            JSONObject live = id.isEmpty() ? null : findPoi(id);
            dialog.setTitle(poiTitle(live != null ? live : initial));
            body.setText(poiDetailsText(live != null ? live : initial, live == null));
            main.postDelayed(refresh[0], 1000);
        };
        dialog.setOnDismissListener(d -> { poiDialogs.remove(dialog); main.removeCallbacks(refresh[0]); });
        poiDialogs.add(dialog); dialog.show(); refresh[0].run();
    }
    private JSONObject findPoi(String id) {
        if(id==null||id.isEmpty())return null;
        for (int i = 0; i < pois.length(); i++) { JSONObject point = pois.optJSONObject(i); if (point != null && id.equals(point.optString("id"))) return point; }
        return null;
    }
    private static String poiTitle(JSONObject point) {
        long now = System.currentTimeMillis();
        if (point.optLong("raidEnd") > now) return "Raid";
        return "stop".equals(point.optString("kind")) ? "PokéStop" : "Gym";
    }
    /** Read-only; never changes the selected destination. "Unknown"/"unavailable" stay explicit. */
    private String poiDetailsText(JSONObject p, boolean gone) {
        StringBuilder sb = new StringBuilder();
        if(snapshots.demo())sb.append("Dados demonstrativos — não são dados do jogo.\n\n");
        double lat = p.optDouble("lat", Double.NaN), lon = p.optDouble("lon", Double.NaN);
        if (Double.isFinite(lat) && Double.isFinite(lon)) sb.append(String.format(Locale.US, "%.6f, %.6f\n\n", lat, lon));
        long now = System.currentTimeMillis();
        boolean stop = "stop".equals(p.optString("kind"));
        if (stop) {
            sb.append(snapshots.demo()?"PokéStop fictício para testar o mapa.\n":"PokéStop loaded nearby by the game.\n");
            String rocket = rocketName(p, now);
            if (rocket != null) sb.append("\nTeam GO Rocket ").append(rocket).append(" — ends in ").append(countdown(p.optLong("incidentEnd") - now)).append('\n');
        }
        else {
            String team = p.optString("team", "");
            sb.append("Team: ").append(team.isEmpty() ? "Unknown" : team).append('\n');
            // Six defenders per gym: official Pokemon GO Help Center, Battling at Gyms (verified 2026-10-21).
            int slots = p.optInt("slots", -1);
            if (slots >= 0 && slots <= 6) sb.append("Defenders: ").append(6 - slots).append("/6 (" + slots + " slots open)\n");
            else sb.append("Defenders: unavailable\n");
        }
        if (p.optLong("raidEnd") > now) {
            sb.append('\n'); boolean egg = p.optBoolean("egg"); String tier = p.optString("tier", "");
            sb.append("Raid tier: ").append(tier.isEmpty() ? "Unknown" : tier.replace("_", " ").replaceAll("([0-9])([A-Za-z])", "$1 $2").trim()).append('\n');
            if (egg) {
                long start = p.optLong("raidStart", 0);
                sb.append("Egg — boss not yet revealed");
                if (start > now) sb.append("; hatches in ").append(countdown(start - now));
                sb.append('\n');
            } else {
                int boss = p.optInt("boss", 0);
                String name = boss > 0 ? bossName(boss) : null; // base species only; forms (e.g. Mega X/Y) not inferred
                sb.append("Boss: ").append(boss > 0 ? (name != null ? name : ("#" + boss)) : "unknown").append('\n');
            }
            long end = p.optLong("raidEnd", 0); if (end > now) sb.append("Ends in ").append(countdown(end - now)).append('\n');
        }
        if (p.optLong("raidEnd") > 0 && p.optLong("raidEnd") <= now) sb.append("\nRaid ended.\n");
        if (gone) sb.insert(0, "Last known data - no fresh nearby snapshot.\n\n");
        return sb.toString().trim();
    }
    /** "Grunt", "Leader" or "Giovanni" for a stop with an unexpired Team GO Rocket invasion, else null.
     *  incident is the game's raw IncidentDisplayType: 1 grunt, 2 leader, 3 Giovanni, 4 grunt (variant). */
    private static String rocketName(JSONObject p, long now) {
        if (p.optLong("incidentEnd") <= now) return null;
        switch (p.optInt("incident", 0)) { case 1: case 4: return "Grunt"; case 2: return "Leader"; case 3: return "Giovanni"; default: return null; }
    }
    private static String countdown(long millis) {
        long total = Math.max(0, millis) / 1000;
        if (total >= 3600) return String.format(Locale.US, "%d:%02d:%02d", total / 3600, total / 60 % 60, total % 60);
        return String.format(Locale.US, "%d:%02d", total / 60, total % 60);
    }

    /** English name for a base-species id, or null to fall back to #id; the table is read once. */
    private String bossName(int id) {
        if (!bossNamesLoaded) { bossNamesLoaded = true; bossNames = loadBossNames(); } // one asset read per map, not per refresh
        return bossNames == null ? null : bossNames.get(Integer.toString(id));
    }
    /** Parse the bundled id->name table once; any missing/oversize/malformed file leaves #id fallbacks. */
    private Map<String, String> loadBossNames() {
        try (InputStream in = PgAssets.open(context, "pgs/map-icons/pokemon-names.json")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buffer = new byte[8192]; int count;
            while ((count = in.read(buffer)) != -1) { if (out.size() + count > 2 * 1024 * 1024) throw new IOException("Oversize name table"); out.write(buffer, 0, count); }
            JSONObject json = new JSONObject(new String(out.toByteArray(), "UTF-8"));
            Map<String, String> map = new HashMap<>();
            for (Iterator<String> keys = json.keys(); keys.hasNext();) {
                String key = keys.next(); String value = json.optString(key, "");
                if (!value.isEmpty()) map.put(key, value);
            }
            return map;
        } catch (IOException | org.json.JSONException | RuntimeException e) { return null; }
    }

    void close() {
        if (closed) return;
        closed = true;
        main.removeCallbacksAndMessages(null);
        for (AlertDialog dialog : new ArrayList<>(poiDialogs)) dialog.dismiss();
        poiDialogs.clear();
        selection=null;selectionChanged=null;
        snapshots.setOpen(false);
    }

    private int dp(float value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }
}
