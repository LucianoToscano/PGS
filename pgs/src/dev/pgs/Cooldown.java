package dev.pgs;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.location.*;
import android.os.*;
import android.util.AtomicFile;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
public final class Cooldown {
    private static final CooldownState state=new CooldownState();
    private static final ExecutorService io=Executors.newSingleThreadExecutor();
    private static final ExecutorService geo=Executors.newSingleThreadExecutor();
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static AtomicFile file; private static long nextId;
    private static volatile IOException writeFailure;
    public static synchronized void init(Context app){file=new AtomicFile(AccountProfiles.file(app,"cooldown-history.txt"));try{state.decode(new String(file.readFully(),StandardCharsets.UTF_8));for(CooldownState.Entry e:state.rows)nextId=Math.max(nextId,e.id);}catch(IOException ignored){}}
    static void flush() throws IOException {
        try {io.submit(()->{}).get(2500,TimeUnit.MILLISECONDS);if(writeFailure!=null)throw writeFailure;}
        catch(Exception error){throw new IOException("Cooldown save did not finish",error);}
    }
    private static void save(){final String data=state.encode();final AtomicFile f=file;if(f==null)return;io.execute(()->{FileOutputStream out=null;try{out=f.startWrite();out.write(data.getBytes(StandardCharsets.UTF_8));f.finishWrite(out);writeFailure=null;}catch(IOException e){writeFailure=e;if(out!=null)f.failWrite(out);Control.event("cooldown-save-error",e.toString());}});}
    public static synchronized void record(String action){double lat=Control.currentLatitude(),lon=Control.currentLongitude();if(!CooldownState.valid(lat,lon))return;long now=System.currentTimeMillis();if(!state.rows.isEmpty()){CooldownState.Entry last=state.rows.get(0);if(action.equals("Gym battle")&&last.action.equals(action)&&CooldownState.distance(lat,lon,last.lat,last.lon)<0.01&&now-last.time<60000){state.rows.set(0,new CooldownState.Entry(last.id,now,lat,lon,action));if(now/5000!=last.time/5000)save();return;}if(last.action.equals(action)&&now-last.time<1500&&CooldownState.distance(lat,lon,last.lat,last.lon)<0.01)return;}state.add(new CooldownState.Entry(++nextId,now,lat,lon,action));save();}
    public static synchronized long remaining(){if(!Control.locationKnown())return 0;return state.remaining(System.currentTimeMillis(),Control.currentLatitude(),Control.currentLongitude());}
    /** Read-only destination estimate: never records teleporting as a cooldown action. */
    public static synchronized long remainingAt(double lat,double lon){return state.remaining(System.currentTimeMillis(),lat,lon);}
    public static synchronized boolean hasHistory(){return !state.rows.isEmpty();}
    static final class Display {
        final long remaining;
        final String label,description;
        Display(long remaining,String label,String description){this.remaining=remaining;this.label=label;this.description=description;}
    }
    private static String tr(String en,String pt){return "pt-BR".equals(I18n.language())?pt:I18n.t(en);}
    /** Read one presentation state. Do not change the automation or destination estimates. */
    static synchronized Display display(){
        boolean known=Control.locationKnown();
        double lat=Control.currentLatitude(),lon=Control.currentLongitude();
        long wait=state.displayRemaining(System.currentTimeMillis(),known,lat,lon);
        if(wait<0){
            String reason=!known||!CooldownState.valid(lat,lon)?tr("Location unavailable","Localização indisponível"):
                tr("No recorded actions yet","Nenhuma ação registrada");
            return new Display(-1,"Est. —",tr("Cooldown estimate unavailable: ","Estimativa de cooldown indisponível: ")+reason);
        }
        long seconds=(wait+999)/1000;
        String label=String.format(Locale.US,"Est. %d:%02d:%02d",seconds/3600,(seconds/60)%60,seconds%60);
        return new Display(wait,label,tr("Local cooldown estimate, not server status: ","Estimativa local de cooldown, não estado do servidor: ")+label);
    }
    public static synchronized String label(){return display().label;}
    private static synchronized ArrayList<CooldownState.Entry> entries(){return new ArrayList<>(state.rows);}
    private static synchronized void remove(long id){state.rows.removeIf(e->e.id==id);save();}
    private static Button button(Context c,String text){Button b=new Button(c);b.setText(text);b.setAllCaps(false);b.setTextSize(12);return b;}
    /** No coordinates are sent to a geocoder when rendering, paging or reopening history. */
    private static void country(Activity owner,Context ui,TextView label,CooldownState.Entry e,java.util.concurrent.atomic.AtomicBoolean active){
        label.setText("—");
        label.setContentDescription(tr("Identify country (optional lookup)","Identificar país (consulta opcional)"));
        label.setMinHeight((int)(48*ui.getResources().getDisplayMetrics().density));
        label.setGravity(Gravity.CENTER);
        final String profile=AccountProfiles.currentId();
        label.setOnClickListener(v->{
            if(!active.get()||!AccountProfiles.allowed()||!profile.equals(AccountProfiles.currentId()))return;
            AlertDialog confirm=new AlertDialog.Builder(ui)
                .setTitle(tr("Identify country?","Identificar país?"))
                .setMessage(tr("This optional lookup may send the coordinates of this history entry to the Android geocoding provider. No lookup is needed for cooldown or maps.",
                    "Esta consulta opcional pode enviar as coordenadas deste registro ao provedor de geocodificação do Android. Não é necessária para o cooldown ou os mapas."))
                .setNegativeButton(I18n.t("Cancel"),null)
                .setPositiveButton(tr("Look up","Consultar"),(d,w)->lookupCountry(owner,label,e,profile,active)).create();
            DialogLifecycle.bind(owner,confirm,null);
            confirm.setOnShowListener(d->MapTheme.styleButtons(confirm));
            confirm.show();
        });
    }
    private static void lookupCountry(Activity owner,TextView label,CooldownState.Entry e,String profile,java.util.concurrent.atomic.AtomicBoolean active){
        if(!active.get()||!label.isAttachedToWindow()||!AccountProfiles.allowed()||!profile.equals(AccountProfiles.currentId()))return;
        final Context app=owner.getApplicationContext();
        label.setEnabled(false);label.setText("…");
        geo.execute(()->{
            if(!active.get()||!AccountProfiles.allowed()||!profile.equals(AccountProfiles.currentId()))return;
            String value="—";
            try{
                if(Geocoder.isPresent()){
                    List<Address> found=new Geocoder(app,Locale.US).getFromLocation(e.lat,e.lon,1);
                    if(found!=null&&!found.isEmpty()){
                        String code=found.get(0).getCountryCode();
                        if(code!=null&&code.matches("[A-Z]{2}"))value=new String(Character.toChars(0x1f1e6+code.charAt(0)-'A'))+new String(Character.toChars(0x1f1e6+code.charAt(1)-'A'));
                    }
                }
            }catch(Exception ignored){}
            final String result=value;
            main.post(()->{
                if(!active.get()||owner.isFinishing()||owner.isDestroyed()||!label.isAttachedToWindow()||!AccountProfiles.allowed()||!profile.equals(AccountProfiles.currentId()))return;
                label.setText(result);label.setEnabled(true);
                label.setContentDescription("—".equals(result)?tr("Country unavailable; tap to retry","País indisponível; toque para tentar novamente"):tr("Country identified: ","País identificado: ")+result);
            });
        });
    }
    public static void show(Activity a){
        final Context ui=MapTheme.wrap(a); // full-screen, matching the PGS dark/light theme
        final java.util.concurrent.atomic.AtomicBoolean active=new java.util.concurrent.atomic.AtomicBoolean(true);
        int unit=(int)(48*a.getResources().getDisplayMetrics().density);
        LinearLayout root=new LinearLayout(ui);root.setOrientation(1);root.setPadding(16,12,16,12);
        TextView note=new TextView(ui);note.setText(I18n.t("Estimated from recorded actions and current location. Teleporting and walking do not reset it. Automatic: throws at wild, raid and Team GO Rocket Pokémon, encounter berries, spins and gym attacks. Use Add action for gym placement/feeding, accessories or an action performed outside this app. Quest catches are excluded. Deleting history changes only this estimate."));note.setTextSize(12);root.addView(note);
        TextView countryNote=new TextView(ui);countryNote.setText(tr("Tap — to identify a country with your permission.","Toque em — para identificar o país com sua permissão."));countryNote.setTextSize(12);root.addView(countryNote);
        Button add=button(ui,I18n.t("Add action at current location"));root.addView(add);
        final int[] page={0}; final Runnable[] repaint={null};
        LinearLayout paging=new LinearLayout(ui); paging.setGravity(Gravity.CENTER_VERTICAL);
        Button previous=button(ui,I18n.t("Previous")),next=button(ui,I18n.t("Next")); TextView pageLabel=new TextView(ui);pageLabel.setGravity(Gravity.CENTER);
        paging.addView(previous,new LinearLayout.LayoutParams(-2,-2));paging.addView(pageLabel,new LinearLayout.LayoutParams(0,-2,1));paging.addView(next,new LinearLayout.LayoutParams(-2,-2));root.addView(paging);
        ScrollView scroll=new ScrollView(ui);LinearLayout list=new LinearLayout(ui);list.setOrientation(1);scroll.addView(list);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        Runnable render=()->{list.removeAllViews();ArrayList<CooldownState.Entry> rows=entries();int pages=Math.max(1,(rows.size()+39)/40);page[0]=Math.min(page[0],pages-1);previous.setEnabled(page[0]>0);next.setEnabled(page[0]+1<pages);pageLabel.setText((page[0]+1)+" / "+pages);if(rows.isEmpty()){TextView empty=new TextView(ui);empty.setText(I18n.t("No recorded actions yet"));list.addView(empty);}for(CooldownState.Entry e:rows.subList(page[0]*40,Math.min(rows.size(),(page[0]+1)*40))){LinearLayout row=new LinearLayout(ui);row.setGravity(Gravity.CENTER_VERTICAL);TextView flag=new TextView(ui);flag.setTextSize(20);row.addView(flag,new LinearLayout.LayoutParams(unit/2,-2));country(a,ui,flag,e,active);TextView info=new TextView(ui);info.setText(new SimpleDateFormat("MM-dd HH:mm:ss",Locale.US).format(new Date(e.time))+"\n"+e.action+String.format(Locale.US,"\n%.5f, %.5f",e.lat,e.lon));info.setTextSize(12);row.addView(info,new LinearLayout.LayoutParams(0,-2,1));Button copy=button(ui,I18n.t("Copy")),map=button(ui,I18n.t("Map")),del=button(ui,I18n.t("Delete"));row.addView(copy,new LinearLayout.LayoutParams(unit,-2));row.addView(map,new LinearLayout.LayoutParams(unit,-2));row.addView(del,new LinearLayout.LayoutParams(unit,-2));copy.setOnClickListener(v->{((ClipboardManager)a.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Coordinates",String.format(Locale.US,"%.7f, %.7f",e.lat,e.lon)));Toast.makeText(a,I18n.t("Coordinates copied"),Toast.LENGTH_SHORT).show();});map.setOnClickListener(v->WorldMapDialog.show(a,e.lat,e.lon,(lat,lon)->mapApply(a,lat,lon,false),(lat,lon)->mapApply(a,lat,lon,true)));del.setOnClickListener(v->{remove(e.id);list.removeView(row);});list.addView(row);}MapTheme.style(list);};
        repaint[0]=render;
        previous.setOnClickListener(v->{if(page[0]>0){page[0]--;repaint[0].run();scroll.scrollTo(0,0);}});
        next.setOnClickListener(v->{page[0]++;repaint[0].run();scroll.scrollTo(0,0);});
        add.setOnClickListener(v->{String[] kinds={"Catch / ball throw","Berry feeding","Pok\u00e9Stop spin","Gym placement / feeding","Gym battle","Accessory action"};
            AlertDialog pick=ChoiceList.attach(new AlertDialog.Builder(ui).setTitle(I18n.t("Record action here")).setNegativeButton(I18n.t("Cancel"),null).create(),kinds,i->{record(kinds[i]);render.run();});
            pick.setOnShowListener(d->MapTheme.styleButtons(pick));pick.show();});render.run();
        AlertDialog dialog=new AlertDialog.Builder(ui).setTitle(I18n.t("Cooldown history")).setView(root).setPositiveButton(I18n.t("Done"),null).create();
        dialog.setOnShowListener(d->{MapTheme.fullScreen(dialog);MapTheme.style(root);MapTheme.styleButtons(dialog);});
        DialogLifecycle.bind(a,dialog,()->active.set(false));
        dialog.show();
    }
    /** Applies a destination chosen from the history map, validating adapter readiness first (never a dummy no-op). */
    private static boolean mapApply(Activity a,double lat,double lon,boolean walk){
        if(!Control.canEnable()){Toast.makeText(a,I18n.t("Location adapter is not ready"),Toast.LENGTH_SHORT).show();return false;}
        try{
            if(walk)Control.walkTo(lat,lon);else Control.teleport(lat,lon);
            Control.event(walk?"cooldown-map-walk":"cooldown-map-teleport",String.format(Locale.US,"lat=%.7f lon=%.7f",lat,lon));
            return true;
        }catch(IllegalArgumentException error){Toast.makeText(a,I18n.t("Select valid coordinates"),Toast.LENGTH_SHORT).show();return false;}
    }
}
