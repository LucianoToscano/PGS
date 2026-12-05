package dev.pgs;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.security.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import java.util.TreeSet;
import java.util.Map;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.json.JSONObject;
import org.json.JSONException;

/** Verify exports through the document URI; its backing folder is provider-owned. */
public final class LogExport {
    public static void save(Context context,Uri uri,File file) throws IOException {
        save(context,uri,file,false);
    }
    static byte[] settingsJson(Properties preferences,double speedKmh) throws IOException {
        return settingsJson(preferences,speedKmh,new JSONObject());
    }
    private static byte[] settingsJson(Properties preferences,double speedKmh,JSONObject groups) throws IOException {
        try {
            JSONObject settings=new JSONObject();
            for(String key:new TreeSet<>(preferences.stringPropertyNames()))settings.put(key,preferences.getProperty(key));
            JSONObject root=new JSONObject();
            root.put("format","PGS diagnostic settings");root.put("version",1);
            root.put("capturedAtEpochMs",System.currentTimeMillis());
            root.put("speedKmh",speedKmh);root.put("settings",settings);
            root.put("preferences",groups);
            return root.toString().getBytes(StandardCharsets.UTF_8);
        } catch(JSONException error) { throw new IOException("Cannot capture settings",error); }
    }
    private static JSONObject preferenceGroups(Context context)throws IOException {
        String[] scopes={"pgs-map","pgs-overlays","pgs-livefeed","pgs-pogofeed"};
        String[][] keys={{"Stops","Gyms","Raids"},
            {"cooldown.fx","cooldown.fy","vgp.fx","vgp.fy","transfer.fx","transfer.fy","gym-feed.fx","gym-feed.fy","local-time.fx","local-time.fy"},
            {"category","radius","minIv","myShinies","filters_v1"},
            {"feedMode","radiusKm","refreshIntervalIndex","filters_v1"}};
        try {
            JSONObject groups=new JSONObject();
            for(int i=0;i<scopes.length;i++) {
                Map<String,?> all=AccountProfiles.preferences(context,scopes[i]).getAll();
                JSONObject group=new JSONObject();
                for(String key:keys[i])if(all.containsKey(key))group.put(key,all.get(key));
                groups.put(scopes[i],group);
            }
            JSONObject events=new JSONObject();
            events.put("halloween_2026.box_collector",dev.pgs.events.EventSettings.boxCollectorRequested(context));
            events.put("go_wild_november_2026.vgp_plus_safari",dev.pgs.events.EventSettings.wildVgpSafari(context));
            events.put("go_wild_november_2026.auto_ball_safari",dev.pgs.events.EventSettings.wildAutoBallSafari(context));
            groups.put("pgs-events-v1",events);
            JSONObject art=new JSONObject();
            // Bounded status codes only; no coordinates, account, or image data.
            art.put("lastObserved",PgsAssetManager.explorerDiagnostic());
            groups.put("pgs-explorer-artwork",art);
            return groups;
        } catch(JSONException error) { throw new IOException("Cannot capture preferences",error); }
    }
    /** Validate the user's original selection; never silently substitute a different run. */
    static File pending(File picked,File current){
        if(picked==null||current==null)return null;
        try {
            File selected=picked.getCanonicalFile(), folder=current.getCanonicalFile().getParentFile();
            if(folder==null||!selected.equals(picked.getAbsoluteFile())||!folder.equals(selected.getParentFile())
                ||!selected.getName().endsWith(".txt")||!selected.isFile())return null;
            return selected;
        } catch(IOException | SecurityException ignored) { return null; }
    }
    static void bundle(InputStream log,String logName,byte[] settings,OutputStream destination) throws IOException {
        // The caller owns the provider stream; close the compressor without closing that stream.
        try(ZipOutputStream zip=new ZipOutputStream(new FilterOutputStream(destination) {
            @Override public void close()throws IOException{flush();}
        })) {
            zip.putNextEntry(new ZipEntry(logName));
            byte[] buffer=new byte[8192];int n;
            while((n=log.read(buffer))!=-1)zip.write(buffer,0,n);
            zip.closeEntry();zip.putNextEntry(new ZipEntry("settings.json"));
            zip.write(settings);zip.closeEntry();zip.finish();zip.flush();
        }
    }
    @FunctionalInterface interface ExportWriter { void write(OutputStream out) throws IOException; }
    @FunctionalInterface interface OutputFactory { OutputStream open() throws IOException; }
    @FunctionalInterface interface InputFactory { InputStream open() throws IOException; }

    private static MessageDigest sha256() throws IOException {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch(NoSuchAlgorithmException error) { throw new IOException(error); }
    }

    /** Close the destination before re-opening it; never report success on a mismatched or unreadable file. */
    static long writeVerified(OutputFactory output,InputFactory input,ExportWriter writer) throws IOException {
        MessageDigest written=sha256(), checked=sha256();
        OutputStream raw=output.open();
        if(raw==null) throw new IOException("Document provider returned no output stream");
        CountingOutputStream counted=new CountingOutputStream(new DigestOutputStream(raw,written));
        try(OutputStream out=counted) { writer.write(out); out.flush(); }
        long count=counted.count, verified=0;
        try(InputStream in=input.open()) {
            if(in==null) throw new IOException("Document provider returned no verification stream");
            byte[] buffer=new byte[8192]; int n;
            while((n=in.read(buffer))!=-1) {
                if(n==0 || n>count-verified) throw new IOException("Saved document verification failed");
                checked.update(buffer,0,n); verified+=n;
            }
        }
        if(count!=verified || !MessageDigest.isEqual(written.digest(),checked.digest()))
            throw new IOException("Saved document verification failed");
        return count;
    }

    /** The provider owns the URI; do not delete or rename it on failure. */
    static synchronized long writeVerifiedDocument(Context context,Uri uri,ExportWriter writer) throws IOException {
        if(uri==null) throw new IOException("No document selected");
        return writeVerified(()->context.getContentResolver().openOutputStream(uri,"wt"),
            ()->context.getContentResolver().openInputStream(uri),writer);
    }

    /** Stage and verify a unique sibling first. Never delete an existing destination or fall back to a non-atomic move. */
    static synchronized long writeAtomic(File dest,ExportWriter writer) throws IOException {
        if(dest==null) throw new IOException("No destination selected");
        File directory=dest.getAbsoluteFile().getParentFile();
        if(directory==null || !directory.isDirectory()) throw new IOException("Export folder is unavailable");
        File temp=File.createTempFile("export-",".tmp",directory);
        try {
            long count=writeVerified(()->new FileOutputStream(temp),()->new FileInputStream(temp),writer);
            Files.move(temp.toPath(),dest.getAbsoluteFile().toPath(),
                StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            return count;
        } finally {
            // On success the temp no longer exists. On failure only this operation's temp is removed.
            try { Files.deleteIfExists(temp.toPath()); } catch(IOException | SecurityException ignored) { }
        }
    }

    private static void writeLog(InputStream in,String name,byte[] settings,OutputStream out) throws IOException {
        if(settings!=null) bundle(in,name,settings,out);
        else {
            byte[] buffer=new byte[8192]; int n;
            while((n=in.read(buffer))!=-1) out.write(buffer,0,n);
        }
    }

    public static void save(Context context,Uri uri,File file,boolean includeSettings) throws IOException {
        if(uri==null || file==null) throw new IOException("No log or document selected");
        try {
            byte[] settings=includeSettings?settingsJson(Control.diagnosticSettings(),Control.engine.speedKmh,preferenceGroups(context)):null;
            Control.event("export-start",uri.toString());
            long count;
            // Do not open a provider destination until the source has been opened successfully.
            try(InputStream in=new FileInputStream(file)) {
                count=writeVerifiedDocument(context,uri,out->writeLog(in,file.getName(),settings,out));
            }
            Control.event("export-complete","verifiedBytes="+count+" uri="+uri);
        } catch(IOException error) { Control.event("export-error",error.toString()); throw error; }
    }

    /**
     * PGS Root saves a verified copy in the game's own app-visible files directory.
     * No new storage permission is required; an existing export survives a staging or verification failure.
     */
    public static File copyToExternal(Context context,File file) throws IOException {
        return copyToExternal(context,file,false);
    }
    public static File copyToExternal(Context context,File file,boolean includeSettings) throws IOException {
        if(file==null) throw new IOException("No log is available");
        File dir=context.getExternalFilesDir("pgs-logs");
        if(dir==null) dir=new File(context.getFilesDir(),"pgs-logs/exports");
        if(!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw new IOException("Cannot create export folder");
        String name=includeSettings?file.getName().replaceFirst("\\.txt$","")+".zip":file.getName();
        File dest=new File(dir,name);
        try {
            byte[] settings=includeSettings?settingsJson(Control.diagnosticSettings(),Control.engine.speedKmh,preferenceGroups(context)):null;
            Control.event("export-start",dest.getAbsolutePath());
            long count=writeAtomic(dest,out->{
                try(InputStream in=new FileInputStream(file)) { writeLog(in,file.getName(),settings,out); }
            });
            Control.event("export-complete","verifiedBytes="+count+" path="+dest.getAbsolutePath());
            return dest;
        } catch(IOException error) { Control.event("export-error",error.toString()); throw error; }
    }
    private static final class CountingOutputStream extends FilterOutputStream {
        long count;
        CountingOutputStream(OutputStream out){super(out);}
        @Override public void write(int value)throws IOException{out.write(value);count++;}
        @Override public void write(byte[] bytes,int offset,int length)throws IOException{out.write(bytes,offset,length);count+=length;}
    }
}
