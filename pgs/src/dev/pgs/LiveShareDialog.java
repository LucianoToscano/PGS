package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.util.AtomicFile;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.HttpsURLConnection;

/** One live map setting, private destination only. A new destination requires its own first-use notice. */
final class LiveShareDialog {
    private static final String ORIGIN = "https://pgs-liveshare.lucianotoscano.workers.dev";
    private static final Object STATE = new Object(), NETWORK = new Object();
    private static final AtomicBoolean busy = new AtomicBoolean(), autoPending = new AtomicBoolean(), noticePosted = new AtomicBoolean();
    private static final ThreadPoolExecutor sends = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
        new ArrayBlockingQueue<Runnable>(32), r -> { Thread t = new Thread(r, "live-share-events"); t.setDaemon(true); return t; });
    static { sends.allowCoreThreadTimeOut(true); }
    private static Pair cached;
    private static boolean loaded;
    private static volatile Choice choice;
    private static volatile String lastStatus = "", displayName = "";
    private static volatile long lastAuto, lastRegister, lastSentAt;
    private static volatile boolean autoMarker;
    private static volatile double[] lastMarker;
    // Pending encounter: the spawn currently on screen. Its eid is reused by the
    // catch that follows it, so the server promotes the encounter instead of
    // storing two records. Cleared on catch, on revocation and on queue discard.
    private static volatile String pendingEncounterEid = "", pendingEncounterGameId = "";
    private static volatile long pendingEncounterAt;
    private static volatile double pendingEncounterLat = Double.NaN, pendingEncounterLon = Double.NaN;
    private static final Set<String> seenEncounterIds = Collections.synchronizedSet(new HashSet<>());
    private static void clearPendingEncounter(){pendingEncounterEid="";pendingEncounterGameId="";pendingEncounterAt=0;pendingEncounterLat=Double.NaN;pendingEncounterLon=Double.NaN;}
    private static void clearMarkerMemory(){lastMarker=null;}
    private static String appVersion(){String v=BuildVersion.NAME;return v.length()>32?v.substring(0,32):v;}

    private LiveShareDialog() {}
    private static String tr(String en,String pt){return "pt-BR".equals(I18n.language())?pt:I18n.t(en);}

    static String summary(){return tr("PGS live map: virtual position and catches. Turn off at any time.","Mapa ao vivo PGS: posição virtual e capturas. Desative a qualquer momento.");}

    private static String disclosure(){
        return tr("Virtual position, activity and confirmed captures go to the PGS server while virtual mode is active. The operator can view these data and your optional nickname associated with a random installation ID; infrastructure may see your IP. Verified encounter coordinates may accompany captures only with position permission. Encounters you open also share the spawn location and kind for up to 30 minutes; a catch replaces its encounter instead of duplicating it. No physical GPS, game account or credentials. Position expires in 120 seconds and captures in 7 days. Stop sharing or delete data at any time. Recovery backups may retain deleted data for 7–30 days.",
            "Posição virtual, atividade e capturas confirmadas vão ao servidor PGS enquanto o modo virtual estiver ativo. O operador pode ver esses dados e seu apelido opcional associado a um ID aleatório; a infraestrutura pode ver seu IP. Coordenadas verificadas do encontro podem acompanhar capturas somente com autorização de posição. Encontros que você abrir também compartilham a localização e o tipo do spawn por até 30 minutos; uma captura substitui o encontro em vez de duplicá-lo. Sem GPS físico, conta ou credenciais do jogo. Posição expira em 120 segundos e capturas em 7 dias. Desative ou exclua os dados a qualquer momento. Backups de recuperação podem mantê-los por 7–30 dias.");
    }

    private static final class Choice {
        final boolean enabled, noticed, position, catches, encounters;
        final String name;
        Choice(boolean enabled,boolean noticed,boolean position,boolean catches,boolean encounters,String name){
            this.enabled=enabled;this.noticed=noticed;this.position=position;this.catches=catches;this.encounters=encounters;this.name=name;
        }
        JSONObject json() throws Exception{return new JSONObject().put("enabled",enabled).put("noticed",noticed)
            .put("position",position).put("catches",catches).put("encounters",encounters).put("name",name);}
    }

    private static final class Pair {
        final String secret,alias;
        final boolean position,catches,encounters,automatic,deleting;
        Pair(String secret,boolean position,boolean catches,boolean encounters,boolean automatic,boolean deleting){
            this(secret,position,catches,encounters,automatic,deleting,"");
        }
        Pair(String secret,boolean position,boolean catches,boolean encounters,boolean automatic,boolean deleting,String alias){
            this.secret=secret;this.alias=alias;this.position=position&&!deleting;this.catches=catches&&!deleting;
            this.encounters=encounters&&!deleting;
            this.automatic=automatic&&this.position;this.deleting=deleting;
        }
        Pair stopPosition(){return new Pair(secret,false,catches,encounters,false,deleting,alias);}
        Pair stopCatches(){return new Pair(secret,position,false,encounters,automatic,deleting,alias);}
        Pair stopEncounters(){return new Pair(secret,position,catches,false,automatic,deleting,alias);}
        Pair delete(){return new Pair(secret,false,false,false,false,true,alias);}
        JSONObject json() throws Exception{return new JSONObject().put("secret",secret).put("alias",alias).put("position",position)
            .put("catches",catches).put("encounters",encounters).put("automatic",automatic).put("deleting",deleting);}
    }
    private static AtomicFile file(Context c,String name){return new AtomicFile(new File(c.getNoBackupFilesDir(),name));}
    private static AtomicFile credential(Context c){return file(c,"live-share-installation");}
    private static AtomicFile preferences(Context c){return file(c,"live-share-choice-v2");}
    private static void write(AtomicFile f,JSONObject o) throws Exception{
        FileOutputStream out=f.startWrite();
        try{out.write(o.toString().getBytes(StandardCharsets.UTF_8));f.finishWrite(out);}
        catch(Exception e){f.failWrite(out);throw e;}
    }
    private static Pair pair(Context c) throws Exception{
        synchronized(STATE){
            if(loaded)return cached;
            try{
                String raw=new String(credential(c).readFully(),StandardCharsets.UTF_8);
                if(raw.matches("[a-f0-9]{64}"))cached=new Pair(raw,true,false,false,false,false);
                else{
                    JSONObject o=new JSONObject(raw);String secret=o.getString("secret");
                    if(!secret.matches("[a-f0-9]{64}"))throw new IOException();
                    cached=new Pair(secret,o.getBoolean("position"),o.getBoolean("catches"),
                        o.optBoolean("encounters",false),
                        o.optBoolean("automatic",false),o.optBoolean("deleting",false),o.optString("alias",""));
                }
            }catch(FileNotFoundException missing){cached=null;}
            loaded=true;if(cached!=null)displayName=cached.alias;return cached;
        }
    }
    private static void store(Context c,Pair p) throws Exception{
        synchronized(STATE){
            if(p==null){credential(c).delete();cached=null;loaded=true;return;}
            if(!p.secret.matches("[a-f0-9]{64}"))throw new IOException();
            write(credential(c),p.json());cached=p;loaded=true;
        }
    }
    private static Choice loadChoice(Context c) throws Exception{
        synchronized(STATE){
            if(choice!=null)return choice;
            Choice next;
            try{
                JSONObject o=new JSONObject(new String(preferences(c).readFully(),StandardCharsets.UTF_8));
                next=new Choice(o.getBoolean("enabled"),o.getBoolean("noticed"),o.getBoolean("position"),
                    o.getBoolean("catches"),o.optBoolean("encounters",false),o.optString("name",""));
            }catch(FileNotFoundException missing){
                Pair p=pair(c);
                // Preserve previous opt-out. A previously manual or limited pairing is never broadened silently.
                boolean priorAuto=p!=null&&p.position&&p.catches&&p.automatic&&!p.deleting;
                // New capture-location disclosure requires acceptance even for existing private pairings.
                // Encounters are likewise off for existing pairings: sharing them needs a
                // new registration after the updated first-use notice, never a silent widening.
                next=new Choice(p==null?LiveShare.previousEnabled():priorAuto,false,
                    p==null||p.position,p==null||p.catches,p==null,LiveShare.previousName());
                write(preferences(c),next.json());
            }
            choice=next;return next;
        }
    }
    private static void saveChoice(Context c,Choice next) throws Exception{
        synchronized(STATE){
            if(!next.enabled||!next.noticed||!next.position){choice=next;discardQueued();clearMarkerMemory();}
            if(!next.encounters)clearPendingEncounter();
            write(preferences(c),next.json());choice=next;
        }
    }
    private static boolean same(Pair a,Pair b){return a!=null&&b!=null&&a.secret.equals(b.secret);}
    static boolean enabled(){Choice s=choice;return s!=null&&s.enabled;}
    static boolean needsMapNotice(){Choice s=choice;return s!=null&&s.enabled&&!s.noticed;}
    private static boolean authorized(){Choice s=choice;return s!=null&&s.enabled&&s.noticed&&(s.position||s.catches);}
    private static boolean ready(){return Control.liveShareReady()&&Control.engine.enabled;}
    private static double[] point(){
        if(!ready())return null;
        double lat,lon;synchronized(Control.engine){lat=Control.engine.latitude;lon=Control.engine.longitude;}
        return ready()&&LiveShare.validCoordinates(lat,lon)?new double[]{lat,lon}:null;
    }
    private static String activity(double[] p){
        double[] prev=lastMarker;
        boolean jumped=prev!=null&&PgsLiveShareCapture.distanceMeters(prev[0],prev[1],p[0],p[1])>=PgsLiveShareCapture.TELEPORT_JUMP_M;
        return PgsLiveShareCapture.activityOf(AutoRaid.running(),AutoRocket.running(),StampRally.running(),
            ShundoSniper.active(),Control.routeRunning(),AutoMax.running()||OneShotAutomation.incenseRunning(),jumped,Control.engine.walking);
    }
    private static String eid(){return UUID.randomUUID().toString().replace("-","").substring(0,16);}
    private static JSONObject event(String type) throws Exception{return new JSONObject().put("type",type).put("eid",eid()).put("ts",System.currentTimeMillis()/1000);}
    private static JSONObject marker(double[] p) throws Exception{return event("pos")
        .put("lat",PgsLiveShareCapture.round6(p[0])).put("lon",PgsLiveShareCapture.round6(p[1])).put("activity",activity(p));}
    private static boolean send(Pair p,JSONObject e) throws Exception{
        boolean accepted=request("POST","/v1/events",p.secret,new JSONObject().put("v",1)
            .put("sent_at",System.currentTimeMillis()/1000).put("app_version",appVersion())
            .put("events",new JSONArray().put(e)),202).optInt("accepted")==1;
        if(accepted&&"pos".equals(e.optString("type"))){
            synchronized(STATE){
                Choice s=choice;
                if(authorized()&&s!=null&&s.position&&ready())lastMarker=new double[]{e.optDouble("lat"),e.optDouble("lon")};
            }
        }else if(accepted&&"bye".equals(e.optString("type")))clearMarkerMemory();
        return accepted;
    }
    private static void status(String en,String pt){lastStatus=tr(en,pt);}
    private static void discardQueued(){sends.getQueue().clear();autoPending.set(false);clearPendingEncounter();}
    private static boolean submit(Runnable r){
        try{sends.execute(r);return true;}
        catch(RejectedExecutionException e){status("Queue full; event not sent.","Fila cheia; evento não enviado.");return false;}
    }
    private static void unknown(Context c,Pair expected) throws Exception{
        synchronized(STATE){if(same(pair(c),expected)){store(c,null);discardQueued();autoMarker=false;clearMarkerMemory();clearPendingEncounter();displayName="";lastSentAt=0;}}
    }
    private static void error(Context c,Pair p,Exception e){
        if(e instanceof Status){
            int code=((Status)e).code;
            if(code==401&&p!=null)try{unknown(c,p);}catch(Exception ignored){}
            lastStatus=tr("Server response: HTTP ","Resposta do servidor: HTTP ")+code;
        }else status("No connection; retry later.","Sem conexão; nova tentativa posteriormente.");
    }

    /** Called only inside NETWORK after a saved consent and while virtual mode is active. */
    private static Pair register(Context c) throws Exception{
        Choice s=choice;
        if(!authorized()||!ready()||s==null)return null;
        long now=SystemClock.elapsedRealtime();
        if(lastRegister!=0&&now-lastRegister<60000)return null;
        lastRegister=now;
        JSONObject consent=new JSONObject().put("version",1).put("position",s.position).put("catches",s.catches).put("encounters",s.encounters);
        JSONObject body=new JSONObject().put("app_version",appVersion()).put("build",PgAssets.rooted()?"root":"nonroot").put("consent",consent);
        JSONObject result=request("POST","/v1/register",null,body,201);
        Pair p=new Pair(result.getString("secret"),s.position,s.catches,s.encounters,true,false,result.optString("display_name",""));
        try{store(c,p);}catch(Exception failure){try{request("DELETE","/v1/me",p.secret,null,200);}catch(Exception ignored){}throw failure;}
        displayName=result.optString("display_name","");
        status("Registered with PGS.","Cadastrado no servidor PGS.");
        // The latest local choice wins if it changed during registration.
        Choice latest=choice;
        if(latest!=null&&authorized()&&ready()&&!latest.name.isEmpty()&&PgsLiveShareCapture.validAlias(latest.name)){
            try{rename(p,latest.name);}catch(Exception ignored){}
        }
        return p;
    }
    private static void rename(Pair p,String name) throws Exception{
        JSONObject result=request("PATCH","/v1/me",p.secret,new JSONObject().put("name",name.isEmpty()?JSONObject.NULL:name),200);
        String alias=result.optString("display_name",displayName);
        synchronized(STATE){
            Context c=Control.application();Pair current=c==null?null:pair(c);
            if(same(current,p)&&!current.deleting){
                store(c,new Pair(current.secret,current.position,current.catches,current.encounters,current.automatic,current.deleting,alias));
                displayName=alias;
            }
        }
    }
    private static void background(Context c,Pair expected,boolean capture,JSONObject e){
        synchronized(NETWORK){
            try{
                Pair current=pair(c);Choice s=choice;
                if(!same(current,expected)||current.deleting||!authorized()||!ready()
                    ||s==null||(capture?(!s.catches||!current.catches):(!s.position||!current.position)))return;
                // Recheck local position scope even for captures queued before revocation.
                if(capture&&(!s.position||!current.position)){e.remove("lat");e.remove("lon");}
                if(send(current,e)){lastSentAt=System.currentTimeMillis();lastStatus="";if(!capture)autoMarker=true;}
                else status("Event rejected.","Evento recusado.");
            }catch(Exception failure){error(c,expected,failure);}
        }
    }

    /** The eid a catch reuses when it closes the encounter still on screen.
     * The pending encounter is consumed by every catch: a catch from the same
     * spawn (recent, coordinates within the encounter radius) reuses the eid
     * so the server promotes the encounter instead of storing two records;
     * any other catch gets a fresh eid. A catch without coordinates never
     * reuses the pending eid: without coordinates there is no proof it is
     * the same spawn, and reusing the eid would attach the encounter's
     * coordinates to an unrelated catch. The server also drops a late
     * encounter whose eid is already a catch, so the order of the two
     * queued sends cannot duplicate the record. */
    private static String catchEid(double encLat,double encLon){
        String eid=pendingEncounterEid;
        boolean link=!eid.isEmpty()&&System.currentTimeMillis()/1000-pendingEncounterAt<=PgsLiveShareCapture.ENCOUNTER_TTL_S
            &&!Double.isNaN(encLat)&&!Double.isNaN(encLon)
            &&!Double.isNaN(pendingEncounterLat)&&!Double.isNaN(pendingEncounterLon)
            &&PgsLiveShareCapture.distanceMeters(encLat,encLon,pendingEncounterLat,pendingEncounterLon)<=PgsLiveShareCapture.MAX_ENCOUNTER_DISTANCE_M;
        clearPendingEncounter();
        return link?eid:eid();
    }

    /** One encounter event, from the native encounter-position sample of the
     * encounter on screen. Only the verified spawn coordinates and the kind
     * are shared, only while the encounters and position scopes are consented
     * and virtual mode is active; species is never guessed. The same game
     * encounter is shared once per session. Early returns clear the pending
     * eid, so a stale eid is never attached to a later catch; only a repeated
     * event for the same encounter leaves it in place. */
    static void noteEncounterPosition(String detail){
        Context c=Control.application();Choice s=choice;
        if(c==null||s==null||!authorized()||!s.encounters||!ready()){clearPendingEncounter();return;}
        try{
            JSONObject o;
            try{o=new JSONObject(detail);}catch(Exception first){o=new JSONObject("{"+detail+"}");}
            double lat=o.optDouble("latitude",Double.NaN),lon=o.optDouble("longitude",Double.NaN);
            String gameId=o.optString("encounterId","");
            if(gameId.isEmpty()){clearPendingEncounter();return;}
            double[] vp=point();
            double[] verified=vp!=null?PgsLiveShareCapture.verifiedEncounterCoordinates(lat,lon,vp[0],vp[1]):null;
            if(verified==null){clearPendingEncounter();return;}
            String eid="";
            synchronized(STATE){
                // Same encounter seen again: its pending eid stays, so the catch
                // that follows still promotes this encounter instead of duplicating it.
                if(seenEncounterIds.contains(gameId))return;
                if(seenEncounterIds.size()>=128)seenEncounterIds.clear();
                seenEncounterIds.add(gameId);
                eid=eid();pendingEncounterEid=eid;pendingEncounterGameId=gameId;pendingEncounterAt=System.currentTimeMillis()/1000;
                pendingEncounterLat=verified[0];pendingEncounterLon=verified[1];
            }
            Pair p=pair(c);if(p==null||p.deleting||!p.encounters||!p.position){clearPendingEncounter();return;}
            Map<String,Object> fields=PgsLiveShareCapture.buildEncounter(s.encounters,s.position&&p.position,true,eid,pendingEncounterAt,
                verified[0],verified[1],Control.encounterClass(),pendingEncounterAt+PgsLiveShareCapture.ENCOUNTER_TTL_S);
            if(fields!=null&&authorized()&&ready()){JSONObject e=new JSONObject(fields);submit(()->backgroundEncounter(c,p,e));}
        }catch(Exception ignored){clearPendingEncounter();}
    }

    private static void backgroundEncounter(Context c,Pair expected,JSONObject e){
        synchronized(NETWORK){
            try{
                Pair current=pair(c);Choice s=choice;
                if(!same(current,expected)||current.deleting||!authorized()||!ready()
                    ||s==null||!s.encounters||!current.encounters||!s.position||!current.position)return;
                if(send(current,e)){lastSentAt=System.currentTimeMillis();lastStatus="";}
                else status("Event rejected.","Evento recusado.");
            }catch(Exception failure){error(c,expected,failure);}
        }
    }

    static void recordCatchJson(String raw,String encounterClass){
        Context c=Control.application();Choice s=choice;
        if(c==null||s==null||!authorized()||!s.catches||!ready())return;
        try{
            Pair p=pair(c);if(p==null||p.deleting||!p.catches)return;
            JSONObject o=new JSONObject(raw);JSONArray iv=o.getJSONArray("iv");
            double[] vp=point();
            double[] verified=s.position&&p.position&&vp!=null?PgsLiveShareCapture.verifiedEncounterCoordinates(
                o.optDouble("lat",Double.NaN),o.optDouble("lon",Double.NaN),vp[0],vp[1]):null;
            double encLat=verified==null?Double.NaN:verified[0],encLon=verified==null?Double.NaN:verified[1];
            Map<String,Object> fields=PgsLiveShareCapture.build(true,s.position&&p.position,true,catchEid(encLat,encLon),System.currentTimeMillis()/1000,
                o.getInt("dex"),o.optInt("form",0),o.optInt("costume",0),o.optBoolean("shiny",false),
                iv.getInt(0),iv.getInt(1),iv.getInt(2),o.getInt("cp"),o.optDouble("cpm",Double.NaN),
                o.optString("kind","other"),encounterClass,encLat,encLon);
            if(fields!=null&&authorized()&&ready()){JSONObject e=new JSONObject(fields);submit(()->background(c,p,true,e));}
        }catch(Exception ignored){}
    }

    static void tick(){
        Context c=Control.application();if(c==null)return;
        try{
            Choice s=loadChoice(c);
            if(s.enabled&&!s.noticed&&ready()&&Control.vgpMapVisible()){
                Activity a=Control.accountActivity();
                if(a!=null&&!a.isFinishing()&&!a.isDestroyed()&&noticePosted.compareAndSet(false,true))
                    a.runOnUiThread(()->notice(a,()->{},true));
            }
            boolean active=authorized()&&ready();
            if(!active||!s.position)clearMarkerMemory();
            Pair p=pair(c);
            if(!active&&!autoMarker)return;
            if(p!=null&&p.deleting)return;
            long now=SystemClock.elapsedRealtime();
            if(lastAuto!=0&&now-lastAuto<15000)return;
            if(!autoPending.compareAndSet(false,true))return;
            lastAuto=now;
            if(!submit(()->{
                Pair current=null;
                try{synchronized(NETWORK){
                    current=pair(c);
                    if(current==null&&authorized()&&ready())current=register(c);
                    Choice latest=choice;
                    if(current==null||current.deleting||latest==null)return;
                    double[] live=authorized()&&latest.position&&current.position?point():null;
                    if(live!=null)background(c,current,false,marker(live));
                    else if(autoMarker&&send(current,event("bye")))autoMarker=false;
                }}catch(Exception failure){error(c,current,failure);}
                finally{autoPending.set(false);}
            }))autoPending.set(false);
        }catch(Exception ignored){status("Private settings unavailable.","Configurações privadas indisponíveis.");}
    }

    private static boolean change(Activity a,boolean on,boolean accept){
        Context c=Control.application();if(c==null)return false;
        try{synchronized(STATE){
            Choice s=loadChoice(c);Pair p=pair(c);
            if(on&&(p!=null&&p.deleting||!s.position&&!s.catches))throw new IOException();
            if(on&&!accept&&!s.noticed)return false;
            saveChoice(c,new Choice(on,accept||s.noticed,s.position,s.catches,s.encounters,s.name));
            lastAuto=0;lastRegister=0;lastStatus="";if(!on)lastSentAt=0;
        }
        if(!on){
            submit(()->{synchronized(NETWORK){try{Pair p=pair(c);if(p!=null&&!p.deleting)send(p,event("bye"));autoMarker=false;}catch(Exception ignored){}}});
        }
        return true;
        }catch(Exception e){tell(a,tr("Unable to change sharing; check privacy settings.","Não foi possível alterar o compartilhamento; confira as configurações de privacidade."));return false;}
    }

    private static void notice(Activity a,Runnable refresh,boolean automatic){
        if(a.isFinishing()||a.isDestroyed()){noticePosted.set(false);return;}
        Choice s=choice;
        if(s==null||s.noticed||(automatic&&!s.enabled)){noticePosted.set(false);return;}
        AlertDialog d=new AlertDialog.Builder(MapTheme.wrap(a)).setTitle(I18n.t("Live map sharing"))
            .setMessage(disclosure())
            .setPositiveButton(I18n.t("Continue"),(x,w)->{change(a,true,true);refresh.run();})
            .setNegativeButton(I18n.t("Turn off"),(x,w)->{change(a,false,true);refresh.run();}).create();
        DialogLifecycle.bind(a,d,()->noticePosted.set(false));
        d.setOnShowListener(x->MapTheme.styleButtons(d));d.show();
    }
    private static String statusLine(Context c){
        Choice s=choice;
        if(s==null||!s.enabled){
            try{Pair p=pair(c);if(p!=null&&p.deleting)return tr("Off · deletion pending","Desligado · exclusão pendente");}catch(Exception ignored){}
            return I18n.t("Off");
        }
        if(!s.noticed)return tr("Starts after first-use notice.","Aguardando aviso inicial.");
        String result;
        try{
            Pair p=pair(c);
            if(p!=null&&p.deleting)return tr("Deletion pending.","Exclusão pendente.");
            if(!lastStatus.isEmpty())result=lastStatus;
            else if(!ready())result=tr("Paused: virtual mode is off.","Pausado: modo virtual desligado.");
            else if(p==null)result=tr("Connecting to PGS server…","Conectando ao servidor PGS…");
            else if(lastSentAt>0){
                long ago=Math.max(0,(System.currentTimeMillis()-lastSentAt)/1000);
                result=tr("Sharing · last update ","Compartilhando · última atualização há ")+(ago<60?ago+" s":ago/60+" min")+tr(" ago","");
            }else result=tr("Connected; waiting for an event.","Conectado; aguardando evento.");
            if(!displayName.isEmpty())result+="\n"+tr("Shown as ","Exibido como ")+displayName;
            if(!s.position||!s.catches||!s.encounters)result+="\n"+tr("Limited by previous privacy choices.","Limitado pelas escolhas de privacidade anteriores.");
            return result;
        }catch(Exception ignored){return tr("Private settings unavailable.","Configurações privadas indisponíveis.");}
    }

    static void show(Activity a){
        if(a==null||a.isFinishing()||a.isDestroyed())return;
        Context c=Control.application();if(c==null)return;
        final Choice initial;
        try{initial=loadChoice(c);pair(c);}catch(Exception e){tell(a,tr("Private settings unavailable.","Configurações privadas indisponíveis."));return;}
        Context ui=MapTheme.wrap(a);LinearLayout body=new LinearLayout(ui);body.setOrientation(LinearLayout.VERTICAL);
        int pad=MapTheme.dp(ui,16);body.setPadding(pad,pad,pad,pad);
        TextView about=new TextView(ui);about.setText(summary());body.addView(about);
        CheckBox share=new CheckBox(ui);share.setText(I18n.t("Share on the live map"));share.setChecked(initial.enabled);body.addView(share);
        TextView state=new TextView(ui);state.setText(statusLine(c));body.addView(state);
        EditText name=new EditText(ui);name.setHint(I18n.t("Nickname (optional)"));name.setSingleLine(true);name.setInputType(InputType.TYPE_CLASS_TEXT);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});name.setText(initial.name);body.addView(name);
        Button saveName=new Button(ui);saveName.setText(I18n.t("Save nickname"));body.addView(saveName);
        Button delete=new Button(ui);delete.setText(I18n.t("Delete my data"));body.addView(delete);
        TextView privacy=new TextView(ui);privacy.setText(disclosure());privacy.setTextSize(12);body.addView(privacy);
        // Preserve the previous privacy and history controls without a second settings menu.
        TextView details=new TextView(ui);details.setText(tr("Privacy and history ›","Privacidade e histórico ›"));details.setPadding(0,pad,0,pad);body.addView(details);
        details.setOnClickListener(v->showDetails(a,c));
        ScrollView scroll=new ScrollView(ui);scroll.addView(body);
        AlertDialog dialog=new AlertDialog.Builder(ui).setTitle(I18n.t("Live map sharing")).setView(scroll)
            .setPositiveButton(I18n.t("Close"),null).create();
        Runnable refresh=()->{share.setChecked(enabled());state.setText(statusLine(c));};
        Runnable[] periodic=new Runnable[1];
        periodic[0]=()->{if(dialog.isShowing()){refresh.run();state.postDelayed(periodic[0],1000);}};
        share.setOnClickListener(v->{
            if(!share.isChecked()){change(a,false,false);refresh.run();return;}
            Choice s=choice;
            if(s==null)return;
            if(!s.noticed){share.setChecked(false);if(noticePosted.compareAndSet(false,true))notice(a,refresh,false);}
            else{change(a,true,false);refresh.run();}
        });
        saveName.setOnClickListener(v->{
            String value=name.getText().toString().trim();
            if(!PgsLiveShareCapture.validAlias(value)){tell(a,tr("Invalid nickname.","Apelido inválido."));return;}
            try{synchronized(STATE){Choice s=loadChoice(c);saveChoice(c,new Choice(s.enabled,s.noticed,s.position,s.catches,s.encounters,value));}}
            catch(Exception e){tell(a,tr("Could not save nickname.","Não foi possível salvar o apelido."));return;}
            run(a,c,()->{Pair p=pair(c);if(p!=null&&!p.deleting){rename(p,value);return tr("Nickname saved.","Apelido salvo.");}return tr("Saved; applied when sharing starts.","Salvo; será usado quando o compartilhamento iniciar.");});
        });
        delete.setOnClickListener(v->{
            AlertDialog confirm=new AlertDialog.Builder(ui).setTitle(I18n.t("Delete my data"))
                .setMessage(tr("Stops sharing and requests deletion from the PGS server and, if linked, the old external server. Recovery backups may remain temporarily.",
                    "Desliga o compartilhamento e solicita a exclusão no servidor PGS e, se houver vínculo, no servidor externo antigo. Backups podem permanecer temporariamente."))
                .setNegativeButton(I18n.t("Cancel"),null)
                .setPositiveButton(I18n.t("Delete"),(d,w)->{
                    try{synchronized(STATE){
                        Choice s=loadChoice(c);saveChoice(c,new Choice(false,false,true,true,true,s.name));
                        Pair p=pair(c);if(p!=null)store(c,p.delete());
                        discardQueued();lastSentAt=0;autoMarker=false;clearMarkerMemory();
                    }}catch(Exception e){tell(a,tr("Local stop not saved; retry.","Parada local não salva; tente novamente."));return;}
                    refresh.run();
                    run(a,c,()->{
                        Pair p=pair(c);
                        if(p!=null){try{request("DELETE","/v1/me",p.secret,null,200);}catch(Status e){if(e.code!=401)throw e;}unknown(c,p);}
                        boolean old=!LiveShare.hasLegacyData()||LiveShare.deleteLegacyData();
                        if(!old)return tr("PGS data deleted; old server deletion not confirmed. Retry.","Dados PGS excluídos; exclusão no servidor antigo não confirmada. Tente novamente.");
                        return tr("Data deletion confirmed.","Exclusão de dados confirmada.");
                    });
                }).create();
            DialogLifecycle.bind(a,confirm,null);confirm.setOnShowListener(d->MapTheme.styleButtons(confirm));confirm.show();
        });
        DialogLifecycle.bind(a,dialog,null);dialog.setOnShowListener(d->{MapTheme.style(body);MapTheme.styleButtons(dialog);
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(MapTheme.surface()));periodic[0].run();});dialog.show();
    }

    private static void showDetails(Activity a,Context c){
        try{
            Pair p=pair(c);if(p==null||p.deleting){tell(a,tr("No active private registration.","Não há cadastro privado ativo."));return;}
            Context ui=MapTheme.wrap(a);LinearLayout body=new LinearLayout(ui);body.setOrientation(LinearLayout.VERTICAL);
            int pad=MapTheme.dp(ui,16);body.setPadding(pad,pad,pad,pad);
            Button history=new Button(ui);history.setText(tr("My private history","Meu histórico privado"));body.addView(history);
            Button position=new Button(ui);position.setText(tr("Revoke position / retry","Revogar posição / repetir"));body.addView(position);
            Button catches=new Button(ui);catches.setText(tr("Revoke catches / retry","Revogar capturas / repetir"));body.addView(catches);
            Button encounters=new Button(ui);encounters.setText(tr("Revoke encounters / retry","Revogar encontros / repetir"));body.addView(encounters);
            position.setOnClickListener(v->revoke(a,c,p,true));catches.setOnClickListener(v->revoke(a,c,p,false));
            encounters.setOnClickListener(v->revokeEncounters(a,c,p));
            history.setOnClickListener(v->run(a,c,()->{
                if(!same(pair(c),p))throw new IOException();
                JSONObject data=request("GET","/v1/me",p.secret,null,200);
                String serverAlias=data.optString("display_name",displayName);
                displayName=serverAlias;
                    JSONObject names=PokemonSpeciesDialog.readNames(a);
                    JSONArray records=data.optJSONArray("catches");
                    JSONObject activePos=data.optJSONObject("position");
                    int total=records==null?0:records.length(), hundos=0, shinies=0;
                    StringBuilder details=new StringBuilder();
                    if(!serverAlias.isEmpty())details.append(tr("Installation: ","Instalação: ")).append(serverAlias).append("\n");
                    if(activePos!=null){
                        details.append(String.format(Locale.US,tr("Active marker: %.5f, %.5f (%s)\n","Marcador ativo: %.5f, %.5f (%s)\n"),
                            activePos.optDouble("lat"),activePos.optDouble("lon"),activePos.optString("activity","idle")));
                    }
                    StringBuilder rows=new StringBuilder();
                    if(records!=null)for(int i=0;i<records.length();i++){
                        JSONObject item=records.optJSONObject(i);
                        if(item==null)continue;
                        int dex=item.optInt("dex");
                        boolean shiny=item.optBoolean("shiny",false);
                        if(shiny)shinies++;
                        JSONArray iv=item.optJSONArray("iv");
                        int attack=iv!=null&&iv.length()==3?iv.optInt(0,-1):-1;
                        int defense=iv!=null&&iv.length()==3?iv.optInt(1,-1):-1;
                        int stamina=iv!=null&&iv.length()==3?iv.optInt(2,-1):-1;
                        if(attack==15&&defense==15&&stamina==15)hundos++;
                        String spName=names==null?null:names.optString(String.valueOf(dex),null);
                        boolean hasLoc=item.has("lat")&&item.has("lon");
                        rows.append("\n").append(PgsLiveShareCapture.formatCatchLine(
                            dex,spName,shiny,attack,defense,stamina,item.optInt("cp"),item.optDouble("level",1.0),item.optString("kind","other"),hasLoc));
                    }
                    final String summary=String.format(Locale.US,tr("Recent catches: %d · 100%% IV: %d · Shiny: %d","Capturas recentes: %d · 100%% IV: %d · Shiny: %d"),total,hundos,shinies);
                    details.append(summary).append(rows);
                    JSONArray live=data.optJSONArray("encounters");
                    int totalEnc=live==null?0:live.length();
                    if(totalEnc>0){
                        StringBuilder encRows=new StringBuilder();
                        long nowSec=System.currentTimeMillis()/1000;
                        for(int i=0;i<live.length();i++){
                            JSONObject item=live.optJSONObject(i);
                            if(item==null)continue;
                            int dex=item.optInt("dex",-1);
                            String spName=dex>0&&names!=null?names.optString(String.valueOf(dex),null):null;
                            encRows.append("\n").append(PgsLiveShareCapture.formatEncounterLine(
                                dex,spName,item.optString("kind","other"),item.has("lat")&&item.has("lon"),
                                Math.max(0,item.optLong("expires_at",nowSec)-nowSec)));
                        }
                        details.append("\n").append(tr("Active encounters: ","Encontros ativos: ")).append(totalEnc).append(encRows);
                    }
                    final String display=details.toString();
                    a.runOnUiThread(()->{if(!a.isFinishing()&&!a.isDestroyed()){
                        Context dlgUi=MapTheme.wrap(a);
                        ScrollView histScroll=new ScrollView(dlgUi);
                        TextView histText=new TextView(dlgUi);
                        int hp=MapTheme.dp(dlgUi,16);histText.setPadding(hp,hp,hp,hp);histText.setText(display);
                        histScroll.addView(histText);
                        AlertDialog dialog=new AlertDialog.Builder(dlgUi).setTitle(tr("Private history","Histórico privado"))
                            .setView(histScroll).setPositiveButton(I18n.t("Close"),null).create();
                        DialogLifecycle.bind(a,dialog,null);
                        dialog.setOnShowListener(ev->{MapTheme.style(histScroll);MapTheme.styleButtons(dialog);});
                        dialog.show();
                    }});
                    return summary;
            }));
            TextView detail=new TextView(ui);detail.setText(tr("To authorize a revoked scope again, delete the registration and explicitly enable sharing again.",
                "Para autorizar novamente um escopo revogado, exclua o cadastro e ative o compartilhamento novamente."));body.addView(detail);
            AlertDialog d=new AlertDialog.Builder(ui).setTitle(tr("Privacy and history","Privacidade e histórico")).setView(body)
                .setPositiveButton(I18n.t("Close"),null).create();DialogLifecycle.bind(a,d,null);
            d.setOnShowListener(v->{MapTheme.style(body);MapTheme.styleButtons(d);});d.show();
        }catch(Exception e){tell(a,tr("Private settings unavailable.","Configurações privadas indisponíveis."));}
    }
    private static void revokeEncounters(Activity a,Context c,Pair expected){
        try{synchronized(STATE){
            Pair p=pair(c);if(!same(p,expected)||p.deleting)throw new IOException();
            Choice s=loadChoice(c);
            saveChoice(c,new Choice(s.enabled,s.noticed,s.position,s.catches,false,s.name));
            discardQueued();clearPendingEncounter();store(c,expected.stopEncounters());
        }}catch(Exception e){tell(a,tr("Local revocation not saved; retry.","Revogação local não salva; tente novamente."));return;}
        run(a,c,()->{
            request("DELETE","/v1/me/encounters",expected.secret,null,200);
            return tr("Encounters revoked on server.","Encontros revogados no servidor.");
        });
    }

    private static void revoke(Activity a,Context c,Pair expected,boolean position){
        try{synchronized(STATE){
            Pair p=pair(c);if(!same(p,expected)||p.deleting)throw new IOException();
            Choice s=loadChoice(c);boolean ps=s.position&&!position,cs=s.catches&&position;
            // Revoking position also revokes encounters: encounters carry
            // coordinates, so they must not stay shared after position is gone.
            boolean encounters=s.encounters&&!position;
            saveChoice(c,new Choice(s.enabled&&(ps||cs||encounters),s.noticed,ps,cs,encounters,s.name));
            discardQueued();clearMarkerMemory();store(c,position?p.stopPosition().stopEncounters():p.stopCatches());
        }}catch(Exception e){tell(a,tr("Local revocation not saved; retry.","Revogação local não salva; tente novamente."));return;}
        run(a,c,()->{
            request("DELETE",position?"/v1/me/position":"/v1/me/catches",expected.secret,null,200);
            if(position)autoMarker=false;
            return tr("Scope revoked on server.","Escopo revogado no servidor.");
        });
    }

    private interface Operation{String execute() throws Exception;}
    private static void run(Activity a,Context c,Operation op){
        if(!busy.compareAndSet(false,true)){tell(a,tr("A request is running; retry.","Há uma solicitação em andamento; tente novamente."));return;}
        new Thread(()->{
            String result;
            try{synchronized(NETWORK){result=op.execute();}}
            catch(Exception e){result=tr("Operation not confirmed; retry.","Operação não confirmada; tente novamente.");}
            finally{busy.set(false);}
            lastStatus=result;final String message=result;
            a.runOnUiThread(()->{if(!a.isFinishing()&&!a.isDestroyed())tell(a,message);});
        },"live-share-manual").start();
    }
    private static void tell(Activity a,String s){Toast.makeText(a,s,Toast.LENGTH_LONG).show();}
    private static final class Status extends IOException{final int code;Status(int code){this.code=code;}}
    private static JSONObject request(String method,String path,String secret,JSONObject body,int expected) throws Exception{
        HttpsURLConnection conn=(HttpsURLConnection)new URL(ORIGIN+path).openConnection();
        try{
            conn.setInstanceFollowRedirects(false);conn.setUseCaches(false);
            conn.setConnectTimeout(8000);conn.setReadTimeout(10000);conn.setRequestMethod(method);
            if(secret!=null)conn.setRequestProperty("Authorization","Bearer "+secret);
            if(body!=null){byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);conn.setRequestProperty("Content-Type","application/json");
                conn.setDoOutput(true);conn.setFixedLengthStreamingMode(bytes.length);try(OutputStream out=conn.getOutputStream()){out.write(bytes);}}
            int code=conn.getResponseCode();if(code!=expected)throw new Status(code);
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream data=new ByteArrayOutputStream()){
                byte[] chunk=new byte[1024];int count;while((count=in.read(chunk))!=-1){if(data.size()+count>131072)throw new IOException();data.write(chunk,0,count);}
                return new JSONObject(data.toString("UTF-8"));
            }
        }finally{conn.disconnect();}
    }
}
