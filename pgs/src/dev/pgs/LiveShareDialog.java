package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.util.AtomicFile;
import android.widget.EditText;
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
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.HttpsURLConnection;

/** A single explicitly selected virtual marker. No polling, background location reader or retry queue. */
final class LiveShareDialog {
    private static final String ORIGIN = "https://pgs-liveshare.lucianotoscano.workers.dev";
    private static final AtomicBoolean busy = new AtomicBoolean();

    private LiveShareDialog() {}

    private static AtomicFile credential(Context context) {
        return new AtomicFile(new File(context.getNoBackupFilesDir(), "live-share-installation"));
    }

    private static String readSecret(AtomicFile file) throws IOException {
        try {
            String value = new String(file.readFully(), StandardCharsets.US_ASCII);
            if (!value.matches("[a-f0-9]{64}")) throw new IOException();
            return value;
        } catch (FileNotFoundException missing) {
            return null;
        }
    }

    private static void saveSecret(AtomicFile file, String value) throws IOException {
        if (!value.matches("[a-f0-9]{64}")) throw new IOException();
        FileOutputStream output = file.startWrite();
        try {
            output.write(value.getBytes(StandardCharsets.US_ASCII));
            file.finishWrite(output);
        } catch (IOException error) {
            file.failWrite(output);
            throw error;
        }
    }

    static void show(Activity activity) {
        if (busy.get()) {
            tell(activity,"Há uma solicitação em andamento.");
            return;
        }
        AtomicFile file = credential(activity);
        final String secret;
        try { secret = readSecret(file); }
        catch (IOException error) { tell(activity,"Falha ao ler a credencial local."); return; }
        AlertDialog.Builder form = new AlertDialog.Builder(activity).setTitle("LiveShare PGS")
            .setNegativeButton("Fechar",null);
        if (secret == null) {
            EditText invite = new EditText(activity);
            invite.setSingleLine(true);
            invite.setSaveEnabled(false);
            invite.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            invite.setHint("Convite de homologação");
            form.setMessage("Vincular cria uma instalação privada no servidor PGS. Cada envio de posição virtual exige sua confirmação. Capturas ficam desativadas.")
                .setView(invite).setPositiveButton("Vincular",(d,w) -> {
                    String code = invite.getText().toString().trim();
                    invite.setText("");
                    if (!code.matches("[a-f0-9]{64}")) { tell(activity,"Convite inválido."); return; }
                    run(activity,() -> {
                        JSONObject consent = new JSONObject().put("version",1).put("position",true).put("catches",false);
                        JSONObject response = request("POST","/v1/register",null,code,new JSONObject().put("consent",consent),201);
                        saveSecret(file,response.getString("secret"));
                        return "Instalação vinculada. Abra o LiveShare para escolher um ponto.";
                    });
                });
        } else {
            final double lat, lon;
            synchronized (Control.engine) {
                lat = Control.engine.latitude;
                lon = Control.engine.longitude;
            }
            boolean available = Control.active() && Double.isFinite(lat) && Double.isFinite(lon)
                && Math.abs(lat)<=90 && Math.abs(lon)<=180 && (lat!=0 || lon!=0);
            String message = available ? String.format(Locale.US,
                "Posição virtual selecionada: %.6f, %.6f. Enviar mostra este ponto ao operador PGS por até 120 segundos.",lat,lon)
                : "Ative a posição virtual para selecionar um ponto.";
            form.setMessage(message + "\n\nO envio é manual. Capturas ficam desativadas.");
            if (available) form.setPositiveButton("Enviar este ponto",(d,w) -> run(activity,() -> {
                if (!Control.active()) return "Posição virtual desativada. Envio cancelado.";
                JSONObject event = new JSONObject().put("type","pos").put("activity","other")
                    .put("eid",UUID.randomUUID().toString().replace("-","").substring(0,16))
                    .put("ts",System.currentTimeMillis()/1000).put("lat",lat).put("lon",lon);
                JSONObject receipt = request("POST","/v1/events",secret,null,
                    new JSONObject().put("v",1).put("events",new JSONArray().put(event)),202);
                return receipt.optInt("accepted")==1 ? "Ponto aceito pelo servidor PGS." : "O servidor recusou o ponto.";
            },file));
            form.setNeutralButton("Excluir meus dados",(d,w) -> {
                AlertDialog confirm = new AlertDialog.Builder(activity).setTitle("Excluir instalação e dados?")
                    .setMessage("A exclusão remove o vínculo e os dados ativos desta instalação no servidor.")
                    .setNegativeButton("Cancelar",null).setPositiveButton("Excluir",(dialog,which) -> run(activity,() -> {
                        request("DELETE","/v1/me",secret,null,null,200);
                        file.delete();
                        return "Instalação excluída.";
                    },file)).create();
                DialogLifecycle.bind(activity,confirm,null); confirm.show();
            });
        }
        AlertDialog dialog = form.create();
        DialogLifecycle.bind(activity,dialog,null);
        dialog.show();
    }

    private interface Operation { String execute() throws Exception; }
    private static void run(Activity activity, Operation operation) { run(activity,operation,null); }
    private static void run(Activity activity, Operation operation, AtomicFile paired) {
        if (!busy.compareAndSet(false,true)) { tell(activity,"Há uma solicitação em andamento."); return; }
        new Thread(() -> {
            String result;
            try { result = operation.execute(); }
            catch (Status error) {
                if (error.code==401 && paired!=null) {
                    paired.delete();
                    result = "Vínculo expirado. Use um novo convite.";
                } else if (error.code==403) result = "Convite inválido, usado ou expirado.";
                else if (error.code==429) result = "Limite temporário. Tente mais tarde.";
                else result = "Servidor indisponível (HTTP " + error.code + ").";
            } catch (Exception error) { result = "A operação não foi confirmada. Verifique a conexão e o servidor."; }
            finally { busy.set(false); }
            final String message = result;
            activity.runOnUiThread(() -> { if (!activity.isFinishing() && !activity.isDestroyed()) tell(activity,message); });
        },"live-share-manual").start();
    }
    private static void tell(Activity activity,String message) {
        Toast.makeText(activity,message,Toast.LENGTH_LONG).show();
    }
    private static final class Status extends IOException {
        final int code;
        Status(int code) { this.code = code; }
    }
    private static JSONObject request(String method,String path,String secret,String invite,JSONObject body,int expected) throws Exception {
        HttpsURLConnection conn = (HttpsURLConnection)new URL(ORIGIN+path).openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            conn.setRequestMethod(method);
            if (secret!=null) conn.setRequestProperty("Authorization","Bearer "+secret);
            if (invite!=null) conn.setRequestProperty("X-PGS-Invite",invite);
            if (body!=null) {
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                conn.setRequestProperty("Content-Type","application/json");
                conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out=conn.getOutputStream()) { out.write(bytes); }
            }
            int code = conn.getResponseCode();
            if (code!=expected) throw new Status(code);
            try (InputStream in=conn.getInputStream(); ByteArrayOutputStream data=new ByteArrayOutputStream()) {
                byte[] chunk=new byte[1024]; int count;
                while ((count=in.read(chunk))!=-1) {
                    if (data.size()+count>8192) throw new IOException();
                    data.write(chunk,0,count);
                }
                return new JSONObject(data.toString("UTF-8"));
            }
        } finally { conn.disconnect(); }
    }
}
