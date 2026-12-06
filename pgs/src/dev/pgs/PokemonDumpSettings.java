package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/** Explicit, account-bound, read-only one-shot export; never persists an armed command. */
final class PokemonDumpSettings {
    private PokemonDumpSettings(){}
    private static final Object LOCK=new Object();
    private static final long TIMEOUT=60000;
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final ExecutorService IO=Executors.newSingleThreadExecutor();
    private static long nextToken=System.currentTimeMillis();
    private static Job job;
    private static final class Job {
        final Context app; final String account; final long token;
        final PokemonDump.ChunkReader reader;
        long last; boolean saving; JSONObject names; boolean namesLoaded;
        Job(Context app,String account,long token){
            this.app=app;this.account=account;this.token=token;reader=new PokemonDump.ChunkReader(token);last=SystemClock.elapsedRealtime();
        }
    }

    static String label(){return I18n.t("Save")+" "+I18n.t("Pokémon")+" (JSON / CSV)";}
    static void show(Activity activity){
        if(!Control.pokemonExportAllowed()){toast(activity,I18n.t("Waiting for the game"));return;}
        new AlertDialog.Builder(activity).setTitle(label())
            .setMessage(I18n.format("Save to \"%1$s\"", "PGS / Pokémon (.zip)")+"\n\npokemon-dump.json\npokemon-pvpoke.csv")
            .setNegativeButton(I18n.t("Cancel"),null)
            .setPositiveButton(I18n.t("Save"),(d,w)->request(activity)).show();
    }
    private static void request(Context context){
        if(!Control.pokemonExportAllowed()){toast(context,I18n.t("Waiting for the game"));return;}
        String account=Control.accountId();if(account==null||account.isEmpty())return;
        synchronized(LOCK){
            if(job!=null){toast(context,I18n.t("Waiting for inventory"));return;}
            if(nextToken==Long.MAX_VALUE){toast(context,I18n.t("Error"));return;}
            job=new Job(context.getApplicationContext(),account,++nextToken);
        }
        toast(context,I18n.t("Waiting for inventory"));
    }
    private static boolean allowed(Job j){
        return Control.pokemonExportAllowed()&&j.account.equals(Control.accountId());
    }
    static void reset(){synchronized(LOCK){job=null;}}
    static String config(){
        Job j; synchronized(LOCK){j=job;}
        if(j==null)return "";
        boolean permitted=allowed(j);
        synchronized(LOCK){
            if(job!=j)return "";
            if(!permitted){job=null;return "";}
            if(SystemClock.elapsedRealtime()-j.last>=TIMEOUT){
                job=null;toast(j.app,I18n.t("Error: no answer from the game"));return "";
            }
            return j.saving?"":"D|"+j.token;
        }
    }
    /** Raw payload is private; Control routes it here before any logging or LiveShare dispatch. */
    static void publish(String detail){
        Job j; synchronized(LOCK){j=job;}
        if(j==null||!allowed(j))return;
        try{
            if(detail==null||detail.length()>192*1024)return;
            JSONObject event=new JSONObject(detail);
            if(event.optLong("token",-1)!=j.token)return;
            synchronized(LOCK){
                if(job!=j||j.saving)return;
                if("error".equals(event.optString("phase"))){
                    job=null;toast(j.app,I18n.format("Export failed: %1$s",I18n.t("Invalid file or storage unavailable")));return;
                }
            }
            if(!j.namesLoaded){j.names=PokemonSpeciesDialog.readNames(j.app);j.namesLoaded=true;}
            List<PokemonDump.Entry> complete;
            synchronized(LOCK){
                if(job!=j||j.saving)return;
                complete=j.reader.accept(detail,j.names);
                j.last=SystemClock.elapsedRealtime();
                if(complete==null)return;
                j.saving=true;
            }
            IO.execute(()->save(j,complete));
        }catch(Exception invalid){
            synchronized(LOCK){if(job!=j)return;job=null;}
            toast(j.app,I18n.format("Export failed: %1$s",I18n.t("Invalid file or storage unavailable")));
        }
    }
    private static void save(Job j,List<PokemonDump.Entry> rows){
        Uri uri=null;File temporary=null;boolean published=false;
        ContentResolver resolver=j.app.getContentResolver();
        final String name="pokemon-"+UUID.randomUUID()+".zip";
        try{
            if(!allowed(j))return;
            String location;
            if(Build.VERSION.SDK_INT>=29){
                String path=Environment.DIRECTORY_DOWNLOADS+"/PGS/";
                ContentValues values=new ContentValues();values.put(MediaStore.MediaColumns.DISPLAY_NAME,name);
                values.put(MediaStore.MediaColumns.MIME_TYPE,"application/zip");
                values.put(MediaStore.MediaColumns.RELATIVE_PATH,path);
                values.put(MediaStore.MediaColumns.IS_PENDING,1);
                uri=resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
                if(uri==null)throw new IOException("create");
                try(OutputStream out=resolver.openOutputStream(uri,"w")){
                    if(out==null)throw new IOException("open");
                    PokemonDumpArchive.write(out,rows);
                }
                // Make the complete pair visible only after a final account/authorization check.
                synchronized(LOCK){
                    if(job!=j||!allowed(j))return;
                    ContentValues ready=new ContentValues();ready.put(MediaStore.MediaColumns.IS_PENDING,0);
                    if(resolver.update(uri,ready,null,null)!=1)throw new IOException("publish");
                    published=true;job=null;
                }
                location=path+name;
            }else{
                File dir=j.app.getExternalFilesDir("pokemon-exports");
                if(dir==null)dir=new File(j.app.getFilesDir(),"pokemon-exports");
                if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("directory");
                File target=new File(dir,name);temporary=new File(dir,name+".pending");
                try(FileOutputStream out=new FileOutputStream(temporary)){
                    PokemonDumpArchive.write(out,rows);
                }
                synchronized(LOCK){
                    if(job!=j||!allowed(j))return;
                    if(target.exists()||!temporary.renameTo(target))throw new IOException("publish");
                    published=true;job=null;
                }
                location=target.getAbsolutePath();
            }
            int omitted=PokemonDump.csvOmitted(rows);
            toast(j.app,I18n.format("Saved to %1$s",location)+"\nJSON: "+rows.size()+"\nCSV: "+(rows.size()-omitted)+" / "+rows.size());
        }catch(Exception failure){
            synchronized(LOCK){if(job==j){job=null;toast(j.app,I18n.format("Export failed: %1$s",I18n.t("Invalid file or storage unavailable")));}}
        }finally{
            if(!published&&uri!=null)try{resolver.delete(uri,null,null);}catch(RuntimeException ignored){}
            if(!published&&temporary!=null)temporary.delete();
            synchronized(LOCK){if(job==j)job=null;}
        }
    }
    private static void toast(Context context,String message){
        Context app=context.getApplicationContext();
        MAIN.post(()->Toast.makeText(app,message,Toast.LENGTH_LONG).show());
    }
}
