package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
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
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.HttpsURLConnection;

/** Opt-in private LiveShare. No external fallback, physical location, automatic registration or persistent event queue. */
final class LiveShareDialog {
    private static final String ORIGIN = "https://pgs-liveshare.lucianotoscano.workers.dev";
    private static final Object STATE = new Object(), NETWORK = new Object();
    private static final AtomicBoolean busy = new AtomicBoolean(), autoPending = new AtomicBoolean();
    private static final ThreadPoolExecutor sends = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
        new ArrayBlockingQueue<Runnable>(32), r -> { Thread t = new Thread(r, "live-share-events"); t.setDaemon(true); return t; });
    static { sends.allowCoreThreadTimeOut(true); }
    private static Pair cached;
    private static boolean loaded;
    private static volatile String lastStatus = "";
    private static volatile long lastAuto;
    private static volatile boolean autoMarker;
    private static volatile double lastMarkerLat = Double.NaN, lastMarkerLon = Double.NaN;

    private LiveShareDialog() {}

    private static String tr(String en, String pt) { return "pt-BR".equals(I18n.language()) ? pt : I18n.t(en); }
    private static String appVersion() { String v = BuildVersion.NAME; return v.length() > 32 ? v.substring(0, 32) : v; }

    private static final class Pair {
        final String secret, alias;
        final boolean position, catches, automatic, deleting;
        Pair(String secret, boolean position, boolean catches, boolean automatic, boolean deleting) {
            this(secret, position, catches, automatic, deleting, "");
        }
        Pair(String secret, boolean position, boolean catches, boolean automatic, boolean deleting, String alias) {
            this.secret=secret; this.position=position&&!deleting; this.catches=catches&&!deleting;
            this.automatic=automatic&&this.position; this.deleting=deleting;
            this.alias=deleting||alias==null?"":alias.trim();
        }
        Pair stopPosition() { return new Pair(secret,false,catches,false,deleting,alias); }
        Pair stopCatches() { return new Pair(secret,position,false,automatic,deleting,alias); }
        Pair auto(boolean on) { return new Pair(secret,position,catches,on,deleting,alias); }
        Pair withAlias(String next) { return new Pair(secret,position,catches,automatic,deleting,next); }
        Pair delete() { return new Pair(secret,false,false,false,true,""); }
        JSONObject json() throws Exception {
            return new JSONObject().put("secret",secret).put("position",position).put("catches",catches)
                .put("automatic",automatic).put("deleting",deleting).put("alias",alias);
        }
    }

    private static AtomicFile credential(Context context) {
        return new AtomicFile(new File(context.getNoBackupFilesDir(), "live-share-installation"));
    }

    private static Pair pair(Context context) throws Exception {
        synchronized (STATE) {
            if (loaded) return cached;
            try {
                String raw = new String(credential(context).readFully(), StandardCharsets.UTF_8);
                if (raw.matches("[a-f0-9]{64}")) cached=new Pair(raw,true,false,false,false);
                else {
                    JSONObject o=new JSONObject(raw);
                    String secret=o.getString("secret");
                    if(!secret.matches("[a-f0-9]{64}"))throw new IOException();
                    cached=new Pair(secret,o.getBoolean("position"),o.getBoolean("catches"),
                        o.optBoolean("automatic",false),o.optBoolean("deleting",false),o.optString("alias",""));
                }
            } catch(FileNotFoundException missing) { cached=null; }
            loaded=true;
            return cached;
        }
    }

    private static void store(Context context, Pair value) throws Exception {
        synchronized (STATE) {
            AtomicFile file=credential(context);
            if(value==null) { file.delete(); cached=null; loaded=true; return; }
            if(!value.secret.matches("[a-f0-9]{64}"))throw new IOException();
            FileOutputStream out=file.startWrite();
            try { out.write(value.json().toString().getBytes(StandardCharsets.UTF_8)); file.finishWrite(out); }
            catch(Exception e) { file.failWrite(out); throw e; }
            cached=value; loaded=true;
        }
    }

    private static boolean same(Pair a, Pair b) { return a!=null&&b!=null&&a.secret.equals(b.secret); }

    private static void clearMarkerMemory() {
        lastMarkerLat = Double.NaN;
        lastMarkerLon = Double.NaN;
    }

    // Stop queued/local transmissions before sending a remote revocation. Keep the credential on network failure.
    private static void stopLocally(Context context, Pair expected, String action) throws Exception {
        synchronized (STATE) {
            Pair current=pair(context);
            if (!same(current,expected)) throw new IOException();
            Pair stopped;
            switch(action) {
                case "position": stopped=current.stopPosition();break;
                case "catches": stopped=current.stopCatches();break;
                case "automatic": stopped=current.auto(false);break;
                case "delete": stopped=current.delete();break;
                default: throw new IOException();
            }
            cached=stopped; loaded=true;
            sends.getQueue().clear();
            autoPending.set(false);
            if(!stopped.automatic) { autoMarker=false; lastAuto=0; }
            if(!stopped.position||stopped.deleting) clearMarkerMemory();
            store(context,stopped);
        }
    }

    private static void enableAutomatic(Context context,Pair expected) throws Exception {
        synchronized(STATE){
            Pair current=pair(context);
            if(!same(current,expected)||!current.position||current.deleting)throw new IOException();
            store(context,current.auto(true));lastAuto=0;
        }
    }

    private static void updateAliasLocally(Context context, Pair expected, String alias) throws Exception {
        synchronized (STATE) {
            Pair current = pair(context);
            if (!same(current, expected) || current.deleting) throw new IOException();
            store(context, current.withAlias(alias));
        }
    }

    private static boolean ready() { return LiveShare.ownSelected() && Control.liveShareReady() && Control.engine.enabled; }
    private static double[] point() {
        if(!ready()) return null;
        final double lat,lon;
        synchronized(Control.engine){lat=Control.engine.latitude;lon=Control.engine.longitude;}
        return ready()&&LiveShare.validCoordinates(lat,lon)?new double[]{lat,lon}:null;
    }
    private static String eid(){return UUID.randomUUID().toString().replace("-","").substring(0,16);}
    private static JSONObject event(String type) throws Exception {
        return new JSONObject().put("type",type).put("eid",eid()).put("ts",System.currentTimeMillis()/1000);
    }
    private static String currentActivity(double[] p) {
        double prevLat = lastMarkerLat, prevLon = lastMarkerLon;
        boolean jumped = Double.isFinite(prevLat) && Double.isFinite(prevLon)
            && PgsLiveShareCapture.distanceMeters(prevLat, prevLon, p[0], p[1]) >= PgsLiveShareCapture.TELEPORT_JUMP_M;
        boolean otherAuto = AutoMax.running() || OneShotAutomation.incenseRunning();
        return PgsLiveShareCapture.activityOf(AutoRaid.running(), AutoRocket.running(), StampRally.running(),
            ShundoSniper.active(), Control.routeRunning(), otherAuto, jumped, Control.engine.walking);
    }
    private static JSONObject marker(double[] p) throws Exception {
        return event("pos").put("lat",PgsLiveShareCapture.round6(p[0])).put("lon",PgsLiveShareCapture.round6(p[1]))
            .put("activity",currentActivity(p));
    }
    private static boolean send(Pair p,JSONObject event) throws Exception {
        boolean accepted = request("POST","/v1/events",p.secret,null,new JSONObject().put("v",1)
            .put("sent_at",System.currentTimeMillis()/1000).put("app_version",appVersion())
            .put("events",new JSONArray().put(event)),202).optInt("accepted")==1;
        if (accepted && "pos".equals(event.optString("type"))) {
            lastMarkerLat = event.optDouble("lat", Double.NaN);
            lastMarkerLon = event.optDouble("lon", Double.NaN);
        }
        return accepted;
    }

    private static void status(String en,String pt){ lastStatus=tr(en,pt); }
    private static void unknown(Context c,Pair expected) throws Exception {
        synchronized(STATE){if(same(pair(c),expected)) { store(c,null); sends.getQueue().clear(); autoMarker=false; clearMarkerMemory(); }}
    }
    private static boolean submit(Runnable task){
        try{sends.execute(task);return true;}catch(RejectedExecutionException full){status("Queue full; event not sent.","Fila cheia; evento não enviado.");return false;}
    }
    private static void background(Context c,Pair expected,boolean capture,JSONObject e){
        synchronized(NETWORK){
            try{
                Pair current=pair(c);
                if(!same(current,expected)||current.deleting||!ready()||(capture?!current.catches:!current.position||!current.automatic))return;
                if(send(current,e)){status("Event accepted.","Evento aceito."); if(!capture)autoMarker=true;}
                else status("Event rejected.","Evento recusado.");
            }catch(Status s){try{if(s.code==401)unknown(c,expected);}catch(Exception ignored){} status("Server rejected the request.","Servidor recusou a solicitação.");}
            catch(Exception e1){status("No receipt; event not retried.","Sem recibo; evento não será reenviado.");}
        }
    }

    /** Native catch record: only consented private fields; encounter coordinates require position scope and verified MapPokemon proximity. */
    static void recordCatchJson(String raw,String encounterClass){
        Context c=Control.application();
        double[] vp=point();
        if(c==null||vp==null)return;
        try{
            Pair p=pair(c);
            if(p==null||p.deleting||!p.catches)return;
            JSONObject o=new JSONObject(raw);JSONArray iv=o.getJSONArray("iv");
            double[] verified=p.position?PgsLiveShareCapture.verifiedEncounterCoordinates(
                o.optDouble("lat",Double.NaN),o.optDouble("lon",Double.NaN),vp[0],vp[1]):null;
            double encLat=verified!=null?verified[0]:Double.NaN;
            double encLon=verified!=null?verified[1]:Double.NaN;
            Map<String,Object> fields=PgsLiveShareCapture.build(true,p.position,true,eid(),System.currentTimeMillis()/1000,
                o.getInt("dex"),o.optInt("form",0),o.optInt("costume",0),o.optBoolean("shiny",false),
                iv.getInt(0),iv.getInt(1),iv.getInt(2),o.getInt("cp"),o.optDouble("cpm",Double.NaN),
                o.optString("kind","other"),encounterClass,encLat,encLon);
            if(fields==null||!ready())return;
            JSONObject e=new JSONObject(fields);
            submit(()->background(c,p,true,e));
        }catch(Exception ignored){}
    }

    /** Automatic position is an additional opt-in; nothing is scheduled before a consented pairing. */
    static void tick(){
        Context c=Control.application();
        if(c==null||!LiveShare.ownSelected())return;
        try{
            Pair p=pair(c);
            if(p==null||p.deleting||!p.position||!p.automatic)return;
            long now=SystemClock.elapsedRealtime();
            if(now-lastAuto<15000&&lastAuto!=0)return;
            double[] current=point();
            if(current==null&&!autoMarker)return;
            if(!autoPending.compareAndSet(false,true))return;
            lastAuto=now;
            if(!submit(()->{
                try{
                    synchronized(NETWORK){
                        Pair latest=pair(c);
                        if(!same(latest,p)||latest.deleting||!latest.position||!latest.automatic)return;
                        double[] live=point();
                        if(live!=null)background(c,p,false,marker(live));
                        else if(autoMarker&&send(latest,event("bye"))){autoMarker=false;clearMarkerMemory();}
                    }
                }catch(Status s){try{if(s.code==401)unknown(c,p);}catch(Exception ignored){}}
                catch(Exception ignored){status("No receipt; marker expires automatically.","Sem recibo; o marcador expira automaticamente.");}
                finally{autoPending.set(false);}
            }))autoPending.set(false);
        }catch(Exception ignored){}
    }

    static void show(Activity activity){
        if(activity==null||activity.isFinishing()||activity.isDestroyed())return;
        if(busy.get()){tell(activity,tr("A request is running.","Há uma solicitação em andamento."));return;}
        final Pair p;
        try{p=pair(activity);}catch(Exception e){tell(activity,tr("Unable to read private pairing.","Falha ao ler o vínculo privado."));return;}
        Context ui=MapTheme.wrap(activity);
        LinearLayout body=new LinearLayout(ui);body.setOrientation(LinearLayout.VERTICAL);
        int pad=MapTheme.dp(ui,16);body.setPadding(pad,pad,pad,pad);
        ScrollView scroll=new ScrollView(ui);scroll.addView(body);
        AlertDialog.Builder form=new AlertDialog.Builder(ui).setTitle("LiveShare PGS").setView(scroll)
            .setNegativeButton(I18n.t("Close"),null);
        if(p==null){
            line(body,tr("The private server uses an individual invitation. Pairing stops external sharing even if the invitation fails. Old external data can still be deleted in its own screen.",
                "O servidor próprio usa convite individual. Vincular desliga o compartilhamento externo mesmo se o convite falhar. Os dados antigos ainda podem ser excluídos na tela do servidor externo."));
            line(body,tr("Only virtual game data is sent. No physical location or game credentials. Position expires after 120 s and catch history after 7 days. Deleted data may remain in restricted recovery backups for 7–30 days, depending on the Cloudflare plan.",
                "Somente dados virtuais do jogo. Sem GPS físico ou credenciais do jogo. Posição expira em 120 s e histórico em 7 dias. Dados excluídos podem permanecer em backups restritos de recuperação por 7–30 dias, conforme o plano Cloudflare."));
            CheckBox position=check(body,tr("Allow virtual position (manual by default)","Autorizar posição virtual (manual por padrão)"),false);
            CheckBox catches=check(body,tr("Automatically send confirmed catches while virtual mode is active (spawn coordinates included only if position is allowed and verified)","Enviar capturas confirmadas automaticamente no modo virtual (coordenadas do encontro apenas se posição estiver autorizada e verificada)"),false);
            EditText invite=new EditText(ui);invite.setSingleLine(true);invite.setSaveEnabled(false);
            invite.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
            invite.setHint(tr("Individual invitation","Convite individual"));body.addView(invite);
            form.setPositiveButton(tr("Pair","Vincular"),(d,w)->{
                String code=invite.getText().toString().trim();invite.setText("");
                boolean ps=position.isChecked(),cs=catches.isChecked();
                if(!code.matches("[a-f0-9]{64}")||(!ps&&!cs)){tell(activity,tr("Valid invitation and consent required.","Convite válido e consentimento obrigatório."));return;}
                run(activity,null,()->{
                    if(pair(activity)!=null||!LiveShare.selectOwnServer())throw new IOException();
                    JSONObject consent=new JSONObject().put("version",1).put("position",ps).put("catches",cs);
                    JSONObject regBody=new JSONObject().put("app_version",appVersion())
                        .put("build",PgAssets.rooted()?"root":"nonroot").put("consent",consent);
                    JSONObject result=request("POST","/v1/register",null,code,regBody,201);
                    Pair linked=new Pair(result.getString("secret"),ps,cs,false,false,result.optString("display_name",""));
                    try{store(activity,linked);}catch(Exception failure){try{request("DELETE","/v1/me",linked.secret,null,null,200);}catch(Exception ignored){}throw failure;}
                    return tr("Paired with the private server.","Vinculado ao servidor próprio.");
                });
            });
        }else{
            line(body,tr("Private server selected. External sharing cannot restart automatically.","Servidor próprio selecionado. O compartilhamento externo não será reativado automaticamente."));
            String identity = p.alias.isEmpty() ? "" : ("\n" + tr("Shown as: ", "Exibido como: ") + p.alias);
            line(body,tr("Position: ","Posição: ")+(p.position?tr("allowed","autorizada"):tr("off","desativada"))+"\n"+
                tr("Catches: ","Capturas: ")+(p.catches?tr("allowed","autorizadas"):tr("off","desativadas"))+
                "\n"+tr("Automatic position: ","Posição automática: ")+(p.automatic?tr("on","ligada"):tr("off","desligada"))+
                identity+(lastStatus.isEmpty()?"":"\n"+lastStatus));
            if(!p.deleting){
                final double[] selected=point();
                if(p.position&&selected!=null){
                    String act=currentActivity(selected);
                    line(body,String.format(Locale.US,tr("Selected virtual point: %.6f, %.6f (%s)","Ponto virtual selecionado: %.6f, %.6f (%s)"),selected[0],selected[1],act));
                    button(body,tr("Send this point","Enviar este ponto"),()->run(activity,p,()->{
                        Pair current=pair(activity);
                        if(!same(current,p)||!current.position||!ready())return tr("Sending canceled.","Envio cancelado.");
                        return send(current,marker(selected))?tr("Point accepted.","Ponto aceito."):tr("Point refused.","Ponto recusado.");
                    }));
                }
                if(p.position)button(body,p.automatic?tr("Stop automatic position","Parar posição automática"):tr("Enable automatic position (every 15 s)","Ativar posição automática (a cada 15 s)"),()->{
                    if(p.automatic){
                        try{stopLocally(activity,p,"automatic");}catch(Exception e){tell(activity,tr("Local stop not saved; retry.","Parada local não salva; tente novamente."));return;}
                        run(activity,p,()->{send(p,event("bye"));clearMarkerMemory();return tr("Automatic position stopped.","Posição automática desligada.");});
                    }else{
                        run(activity,p,()->{enableAutomatic(activity,p);return tr("Automatic position enabled.","Posição automática ativada.");});
                    }
                });
                EditText nickInput=new EditText(ui);nickInput.setSingleLine(true);nickInput.setSaveEnabled(false);
                nickInput.setInputType(InputType.TYPE_CLASS_TEXT);
                nickInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
                nickInput.setHint(tr("Optional nickname (letters, digits, space, _ . -)","Apelido opcional (letras, números, espaço, _ . -)"));
                nickInput.setText(p.alias);body.addView(nickInput);
                button(body,tr("Save nickname","Salvar apelido"),()->{
                    String typed=nickInput.getText().toString().trim();
                    if(!PgsLiveShareCapture.validAlias(typed)){
                        tell(activity,tr("Invalid nickname ( avoid @ or special symbols, max 24 chars ).","Apelido inválido (evite @ ou símbolos especiais, máx. 24 caracteres)."));
                        return;
                    }
                    run(activity,p,()->{
                        JSONObject payload=new JSONObject().put("name",typed.isEmpty()?JSONObject.NULL:typed);
                        JSONObject reply=request("PATCH","/v1/me",p.secret,null,payload,200);
                        String shown=reply.optString("display_name",typed);
                        updateAliasLocally(activity,p,shown);
                        return tr("Nickname updated: ","Apelido atualizado: ")+shown;
                    });
                });
                button(body,tr("Revoke position / retry","Revogar posição / repetir"),()->revoke(activity,p,true));
                button(body,tr("Revoke catches / retry","Revogar capturas / repetir"),()->revoke(activity,p,false));
                button(body,tr("My private history","Meu histórico privado"),()->run(activity,p,()->{
                    JSONObject data=request("GET","/v1/me",p.secret,null,null,200);
                    String serverAlias=data.optString("display_name",p.alias);
                    if(!serverAlias.equals(p.alias)){try{updateAliasLocally(activity,p,serverAlias);}catch(Exception ignored){}}
                    JSONObject names=PokemonSpeciesDialog.readNames(activity);
                    JSONArray history=data.optJSONArray("catches");
                    JSONObject activePos=data.optJSONObject("position");
                    int total=history==null?0:history.length(), hundos=0, shinies=0;
                    StringBuilder details=new StringBuilder();
                    if(!serverAlias.isEmpty())details.append(tr("Installation: ","Instalação: ")).append(serverAlias).append("\n");
                    if(activePos!=null){
                        details.append(String.format(Locale.US,tr("Active marker: %.5f, %.5f (%s)\n","Marcador ativo: %.5f, %.5f (%s)\n"),
                            activePos.optDouble("lat"),activePos.optDouble("lon"),activePos.optString("activity","idle")));
                    }
                    StringBuilder rows=new StringBuilder();
                    if(history!=null)for(int i=0;i<history.length();i++){
                        JSONObject item=history.optJSONObject(i);
                        if(item==null)continue;
                        int dex=item.optInt("dex");
                        boolean shiny=item.optBoolean("shiny",false);
                        if(shiny)shinies++;
                        JSONArray iv=item.optJSONArray("iv");
                        int a=iv!=null&&iv.length()==3?iv.optInt(0,-1):-1;
                        int d=iv!=null&&iv.length()==3?iv.optInt(1,-1):-1;
                        int s=iv!=null&&iv.length()==3?iv.optInt(2,-1):-1;
                        if(a==15&&d==15&&s==15)hundos++;
                        String spName=names==null?null:names.optString(String.valueOf(dex),null);
                        boolean hasLoc=item.has("lat")&&item.has("lon");
                        rows.append("\n").append(PgsLiveShareCapture.formatCatchLine(
                            dex,spName,shiny,a,d,s,item.optInt("cp"),item.optDouble("level",1.0),item.optString("kind","other"),hasLoc));
                    }
                    final String summary=String.format(Locale.US,tr("Recent catches: %d · 100%% IV: %d · Shiny: %d","Capturas recentes: %d · 100%% IV: %d · Shiny: %d"),total,hundos,shinies);
                    details.append(summary).append(rows);
                    final String display=details.toString();
                    activity.runOnUiThread(()->{if(!activity.isFinishing()&&!activity.isDestroyed()){
                        Context dlgUi=MapTheme.wrap(activity);
                        ScrollView histScroll=new ScrollView(dlgUi);
                        TextView histText=new TextView(dlgUi);
                        int hp=MapTheme.dp(dlgUi,16);histText.setPadding(hp,hp,hp,hp);histText.setText(display);
                        histScroll.addView(histText);
                        AlertDialog dialog=new AlertDialog.Builder(dlgUi).setTitle(tr("Private history","Histórico privado"))
                            .setView(histScroll).setPositiveButton(I18n.t("Close"),null).create();
                        DialogLifecycle.bind(activity,dialog,null);
                        dialog.setOnShowListener(ev->{MapTheme.style(histScroll);MapTheme.styleButtons(dialog);});
                        dialog.show();
                    }});
                    return summary;
                }));
            }
            button(body,tr("Delete my data / retry","Excluir meus dados / repetir"),()->{
                AlertDialog confirm=new AlertDialog.Builder(ui).setTitle(tr("Delete private installation?","Excluir instalação privada?"))
                    .setMessage(tr("Stops all sending now and requests deletion of active server data. Recovery backups may persist temporarily.","Interrompe todos os envios agora e solicita a exclusão dos dados ativos. Backups de recuperação podem permanecer temporariamente."))
                    .setNegativeButton(I18n.t("Cancel"),null).setPositiveButton(I18n.t("Delete"),(d,w)->{
                        try{stopLocally(activity,p,"delete");}catch(Exception e){tell(activity,tr("Local stop not saved; retry.","Parada local não salva; tente novamente."));return;}
                        run(activity,p,()->{request("DELETE","/v1/me",p.secret,null,null,200);unknown(activity,p);return tr("Installation deleted.","Instalação excluída.");});
                    }).create();DialogLifecycle.bind(activity,confirm,null);confirm.show();
            });
            line(body,tr("Reopen this screen after changes. To grant a revoked scope again, delete the pairing and use a new invitation.","Reabra esta tela após alterações. Para autorizar novamente um escopo revogado, exclua o vínculo e use outro convite."));
        }
        AlertDialog dialog=form.create();DialogLifecycle.bind(activity,dialog,null);
        dialog.setOnShowListener(d->{MapTheme.style(body);MapTheme.styleButtons(dialog);});dialog.show();
    }

    private static void revoke(Activity a,Pair p,boolean position){
        // Check the current state rather than an older displayed snapshot so the other scope cannot be restored.
        try{stopLocally(a,p,position?"position":"catches");}
        catch(Exception e){tell(a,tr("Local revocation not saved; retry.","Revogação local não salva; tente novamente."));return;}
        run(a,p,()->{request("DELETE",position?"/v1/me/position":"/v1/me/catches",p.secret,null,null,200);return tr("Scope revoked on server.","Escopo revogado no servidor.");});
    }

    private static void line(LinearLayout body,String s){TextView t=new TextView(body.getContext());t.setText(s);body.addView(t);}
    private static CheckBox check(LinearLayout body,String s,boolean checked){CheckBox b=new CheckBox(body.getContext());b.setText(s);b.setChecked(checked);body.addView(b);return b;}
    private static void button(LinearLayout body,String s,Runnable action){Button b=new Button(body.getContext());b.setText(s);b.setOnClickListener(v->action.run());body.addView(b);}

    private interface Operation { String execute() throws Exception; }
    private static void run(Activity activity,Pair paired,Operation operation){
        if(!busy.compareAndSet(false,true)){tell(activity,tr("A request is running.","Há uma solicitação em andamento."));return;}
        new Thread(()->{
            String result;
            try{synchronized(NETWORK){result=operation.execute();}}
            catch(Status error){
                if(error.code==401&&paired!=null){try{unknown(activity,paired);}catch(Exception ignored){}result=tr("Pairing expired. Use a new invitation.","Vínculo expirado. Use um novo convite.");}
                else if(error.code==403)result=tr("Invitation invalid, used or expired.","Convite inválido, usado ou expirado.");
                else if(error.code==429)result=tr("Temporary limit; retry later.","Limite temporário; tente mais tarde.");
                else result=tr("Server unavailable (HTTP ","Servidor indisponível (HTTP ")+error.code+").";
            }catch(Exception error){result=tr("Operation not confirmed; check the connection and retry.","Operação não confirmada; verifique a conexão e tente novamente.");}
            finally{busy.set(false);}
            lastStatus=result;final String message=result;
            activity.runOnUiThread(()->{if(!activity.isFinishing()&&!activity.isDestroyed())tell(activity,message);});
        },"live-share-manual").start();
    }

    private static void tell(Activity a,String s){Toast.makeText(a,s,Toast.LENGTH_LONG).show();}
    private static final class Status extends IOException {final int code;Status(int code){this.code=code;}}
    private static JSONObject request(String method,String path,String secret,String invite,JSONObject body,int expected) throws Exception {
        HttpsURLConnection conn=(HttpsURLConnection)new URL(ORIGIN+path).openConnection();
        try{
            conn.setInstanceFollowRedirects(false);conn.setUseCaches(false);
            conn.setConnectTimeout(8000);conn.setReadTimeout(10000);conn.setRequestMethod(method);
            if(secret!=null)conn.setRequestProperty("Authorization","Bearer "+secret);
            if(invite!=null)conn.setRequestProperty("X-PGS-Invite",invite);
            if(body!=null){byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);
                conn.setRequestProperty("Content-Type","application/json");conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(bytes.length);try(OutputStream out=conn.getOutputStream()){out.write(bytes);}}
            int code=conn.getResponseCode();if(code!=expected)throw new Status(code);
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream data=new ByteArrayOutputStream()){
                byte[] chunk=new byte[1024];int count;
                while((count=in.read(chunk))!=-1){if(data.size()+count>131072)throw new IOException();data.write(chunk,0,count);}
                return new JSONObject(data.toString("UTF-8"));
            }
        }finally{conn.disconnect();}
    }
}
