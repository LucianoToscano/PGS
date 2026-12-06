package dev.pgs;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** User-selected, bounded backups. Never enumerates account or game storage. */
final class SettingsBackup {
    private static final int EXPORT=71, IMPORT=72, LIMIT=512*1024;
    private static final String[] SCOPES={"pgs-map","pgs-overlays","pgs-saved-places-v1","pgs-livefeed"};
    private static final String[][] KEYS={{"Stops","Gyms","Raids","Team GO Rocket","nearPoiCard","libraryCategoryMask","librarySort","classicMapStyle","lightweightVector"},{"cooldown.fx","cooldown.fy","vgp.fx","vgp.fy","transfer.fx","transfer.fy","gym-feed.fx","gym-feed.fy","local-time.fx","local-time.fy","nearby.fx","nearby.fy"},{"places"},{"category","radius","minIv","myShinies","filters_v1","filter_presets_v1","nearbyShow","nearbyMinIv","nearbyOverlay","nearbyOverlayAlpha","nearbyOverlayTap","nearbyOverlayW2","nearbyOverlayH2"}};
    private final Activity activity;
    private TextView status;
    private Button export,restore,back;
    private boolean busy;
    private android.app.AlertDialog dialog;
    SettingsBackup(Activity activity){this.activity=activity;}
    void show(){
        LinearLayout root=new LinearLayout(activity);root.setOrientation(LinearLayout.VERTICAL);
        int p=MapTheme.dp(activity,20);root.setPadding(p,p*3,p,p*2);
        TextView title=new TextView(activity);title.setText(I18n.t("Settings backup"));title.setTextSize(22);root.addView(title);
        TextView detail=new TextView(activity);detail.setText(I18n.t("Save a backup outside the app to keep settings through reinstalls. Includes favorites and their coordinates. Login tokens, current location, cooldown history and active routes are excluded.\n\nImport replaces the included settings and favorites. VGP stays off."));detail.append("\n\n"+I18n.t("Backups may contain private settings, favorite names and coordinates. Store them securely."));detail.setPadding(0,p,0,p);root.addView(detail);
        export=new Button(activity);export.setText(I18n.t("Export settings"));root.addView(export);
        restore=new Button(activity);restore.setText(I18n.t("Import settings"));root.addView(restore);
        status=new TextView(activity);status.setPadding(0,p,0,p);root.addView(status);
        back=new Button(activity);back.setText(I18n.t("Back to game"));back.setOnClickListener(v->{if(dialog!=null)dialog.dismiss();else activity.finish();});root.addView(back);
        export.setOnClickListener(v->pick(EXPORT));restore.setOnClickListener(v->pick(IMPORT));
        ScrollView scroll=new ScrollView(activity);scroll.addView(root);MapTheme.style(scroll);
        if(PgAssets.rooted()){
            detail.append(I18n.format("\n\nRoot uses a fixed file in the game's external files folder. Copy it elsewhere before uninstalling the game; to import, place your backup at this path:\n%1$s",rootedFile()));
            dialog=new android.app.AlertDialog.Builder(MapTheme.wrap(activity)).setView(scroll).create();
            dialog.setCancelable(false);dialog.show();
        }else activity.setContentView(scroll);
    }
    private File rootedFile(){File dir=activity.getExternalFilesDir(null);return dir==null?null:new File(dir,"PGS-settings.json");}
    private void pick(int code){
        if(PgAssets.rooted()){
            File file=rootedFile();
            if(file==null){status.setText(I18n.t("External storage is unavailable."));return;}
            new android.app.AlertDialog.Builder(MapTheme.wrap(activity))
                .setMessage(code==EXPORT?I18n.format("Replace the settings backup at %1$s?",file):I18n.format("Replace settings with the backup at %1$s? VGP will stay off.",file))
                .setNegativeButton(I18n.t("Cancel"),null).setPositiveButton(I18n.t("Continue"),(d,w)->result(code,Activity.RESULT_OK,new Intent().setData(Uri.fromFile(file)))).show();
            return;
        }
        Intent i=new Intent(code==EXPORT?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json");
        if(code==EXPORT)i.putExtra(Intent.EXTRA_TITLE,"PGS-settings.json");
        try{activity.startActivityForResult(i,code);}catch(android.content.ActivityNotFoundException e){status.setText(I18n.t("No file picker is available."));}
    }
    void result(int request,int result,Intent data){
        if((request!=EXPORT&&request!=IMPORT)||result!=Activity.RESULT_OK||data==null||data.getData()==null)return;
        if(busy)return;busy=true;
        Uri uri=data.getData();export.setEnabled(false);restore.setEnabled(false);back.setEnabled(false);status.setText(request==EXPORT?I18n.t("Saving backup..."):I18n.t("Restoring backup..."));
        new Thread(()->{
            String message;
            try{
                if(request==EXPORT){
                    byte[] bytes=snapshot(activity).toString(2).getBytes(StandardCharsets.UTF_8);
                    if(bytes.length>LIMIT)throw new IOException("Backup is too large");
                    if(PgAssets.rooted()){
                        File dest=rootedFile();
                        if(dest==null || !Uri.fromFile(dest).equals(uri))throw new IOException("External storage is unavailable.");
                        LogExport.writeAtomic(dest,out->out.write(bytes));
                    }else LogExport.writeVerifiedDocument(activity,uri,out->out.write(bytes));
                    message=I18n.t("Settings exported.");
                }else{
                    JSONObject document;
                    try(InputStream in=activity.getContentResolver().openInputStream(uri)){
                        if(in==null)throw new IOException("Cannot open backup");
                        document=new JSONObject(BackupInput.readJson(in,LIMIT));
                    }
                    restore(activity,document);message=I18n.t("Settings restored. Return to the game to use them. VGP is off.");
                }
            }catch(Exception e){
                // Storage providers and JSON parsers may expose private paths or imported values.
                message=I18n.format("Backup failed: %1$s",I18n.t("Invalid file or storage unavailable"));
                if(e instanceof RestoreFailure)message=I18n.t("Backup restore failed. Some settings may have changed. Check them before retrying.");
            }
            final String text=message;activity.runOnUiThread(()->{busy=false;if(activity.isFinishing()||activity.isDestroyed())return;status.setText(text);export.setEnabled(true);restore.setEnabled(true);back.setEnabled(true);});
        },"pgs-settings-backup").start();
    }
    boolean isBusy(){return busy;}
    private static synchronized JSONObject snapshot(Context context)throws Exception{
        JSONObject result=new JSONObject();result.put("format","PGS settings");result.put("version",1);result.put("speedKmh",Control.engine.speedKmh);
        JSONObject settings=new JSONObject();Properties p=Control.exportSettings();
        for(String key:SettingsBackupRules.SETTINGS)if(p.containsKey(key))settings.put(key,p.getProperty(key));result.put("settings",settings);
        JSONObject prefs=new JSONObject();for(int i=0;i<SCOPES.length;i++){
            Map<String,?> all=AccountProfiles.preferences(context,SCOPES[i]).getAll();JSONObject group=new JSONObject();
            for(String key:KEYS[i])if(all.containsKey(key))group.put(key,all.get(key));prefs.put(SCOPES[i],group);
        }result.put("preferences",prefs);SettingsBackupRules.validate(result);return result;
    }
    private static void writeGroup(Context c,String scope,JSONObject data,String[] keys)throws Exception{
        SharedPreferences.Editor edit=AccountProfiles.preferences(c,scope).edit();for(String key:keys)edit.remove(key);
        for(String key:keys)if(data.has(key)){
            Object value=data.get(key);
            if(value instanceof Boolean)edit.putBoolean(key,(Boolean)value);
            else if(value instanceof Number){if(scope.equals("pgs-overlays"))edit.putFloat(key,((Number)value).floatValue());else edit.putInt(key,((Number)value).intValue());}
            else edit.putString(key,(String)value);
        }if(!edit.commit())throw new IOException("Could not save settings");
    }
    private static final class RestoreFailure extends IOException {
        RestoreFailure(Exception cause){super("Backup restore failed",cause);}
    }
    private static synchronized void restore(Context context,JSONObject document)throws Exception{ synchronized(SavedPlaces.LOCK){
        SettingsBackupRules.validate(document);JSONObject previous=snapshot(context),prefs=document.getJSONObject("preferences");
        Properties props=new Properties();JSONObject settings=document.getJSONObject("settings");for(String key:SettingsBackupRules.SETTINGS)if(settings.has(key))props.setProperty(key,settings.getString(key));
        try{
            for(int i=0;i<SCOPES.length;i++)if(prefs.has(SCOPES[i]))writeGroup(context,SCOPES[i],prefs.getJSONObject(SCOPES[i]),KEYS[i]);
            Control.importSettings((android.app.Application)context.getApplicationContext(),props,document.getDouble("speedKmh"));
        }catch(Exception error){
            JSONObject old=previous.getJSONObject("preferences");for(int i=0;i<SCOPES.length;i++)try{writeGroup(context,SCOPES[i],old.getJSONObject(SCOPES[i]),KEYS[i]);}catch(Exception rollback){error.addSuppressed(rollback);}
            throw new RestoreFailure(error);
        }
    } }
}
