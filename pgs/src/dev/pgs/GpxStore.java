package dev.pgs;

import android.content.Context;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * App-private storage for imported GPX routes, one canonical GPX file per route under the app's
 * internal files directory. Call these methods off the UI thread.
 *
 * <p>Files are named by a freshly generated UUID, so a route's on-disk name is never derived from
 * user text and cannot traverse out of the store. Saves are atomic (write to a temp file, then
 * rename), the store is bounded to {@value #MAX_FILES} routes, and a save whose name collides with
 * an existing route (case-insensitively) is rejected rather than overwriting it. Listing and loading
 * preserve the stored name and point order exactly.
 */
public final class GpxStore {
    /** Largest number of routes the store will hold. */
    public static final int MAX_FILES = 100;
    private static final Pattern ID = Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    private static final Object LOCK=new Object();
    private final File directory;

    public GpxStore(Context context) {
        directory = AccountProfiles.file(context.getApplicationContext(), "pgs-gpx-routes-v1");
    }

    /** Optional user-entered organization data; separate from the GPX point file. */
    public static final class Metadata {
        public static final int TEXT_LIMIT=80;
        public final String city,country,event,purpose,source,validThrough;
        public Metadata(String city,String country,String event,String purpose,String source,String validThrough){
            this.city=text(city);this.country=text(country);this.event=text(event);this.purpose=text(purpose);this.source=text(source);
            this.validThrough=text(validThrough);
            if(!this.validThrough.isEmpty()){
                if(!this.validThrough.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))throw new IllegalArgumentException("Use YYYY-MM-DD for the validity date.");
                java.text.ParsePosition pos=new java.text.ParsePosition(0);
                if(dateFormat().parse(this.validThrough,pos)==null||pos.getIndex()!=10)
                    throw new IllegalArgumentException("Invalid validity date.");
            }
        }
        public static Metadata empty(){return new Metadata("","","","","","");}
        private static String text(String value){
            if(value==null)return "";
            String cleaned=value.trim();
            if(cleaned.length()>TEXT_LIMIT)throw new IllegalArgumentException("Route metadata is too long.");
            for(int i=0;i<cleaned.length();i++)if(Character.isISOControl(cleaned.charAt(i)))throw new IllegalArgumentException("Use a single line for route metadata.");
            return cleaned;
        }
        private static java.text.SimpleDateFormat dateFormat(){
            java.text.SimpleDateFormat format=new java.text.SimpleDateFormat("yyyy-MM-dd",Locale.ROOT);
            format.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));format.setLenient(false);
            return format;
        }
        /** User-entered validity, inclusive through the specified UTC calendar day; never server state. */
        public boolean expired(long now){return !validThrough.isEmpty()&&validThrough.compareTo(dateFormat().format(new java.util.Date(now)))<0;}
        public String searchable(){return city+" "+country+" "+event+" "+purpose+" "+source+" "+validThrough;}
        private java.util.Properties properties(){
            java.util.Properties p=new java.util.Properties();p.setProperty("version","1");p.setProperty("city",city);p.setProperty("country",country);
            p.setProperty("event",event);p.setProperty("purpose",purpose);p.setProperty("source",source);p.setProperty("validThrough",validThrough);return p;
        }
    }

    /** A stored route's identity and a small summary, without its point data. */
    public static final class Entry {
        public final String id, name;
        public final int count;
        public final double firstLatitude,firstLongitude;
        public final long modifiedAtMs;
        /** null means a damaged/unavailable sidecar; empty fields mean no metadata was entered. */
        public final Metadata metadata;
        Entry(String id,GpxRoute route,long modifiedAtMs,Metadata metadata){
            this.metadata=metadata;
            this.id=id;this.name=route.name;this.count=route.size();
            this.firstLatitude=route.firstLatitude();this.firstLongitude=route.firstLongitude();
            this.modifiedAtMs=Math.max(0,modifiedAtMs);
        }
    }

    /** Stored routes sorted by name (case-insensitive, then id). Unreadable files are skipped. */
    public List<Entry> list() throws IOException { synchronized(LOCK) {
        List<Entry> entries = new ArrayList<>();
        for (File file : files()) {
            String id = idOf(file);
            try {
                GpxRoute route = readStored(resolve(id), id);
                entries.add(entry(id,route,file));
            } catch (IOException ignored) {
                // A single damaged or foreign file must not break the whole listing.
            }
        }
        entries.sort(Comparator.comparing((Entry e) -> e.name.toLowerCase(Locale.ROOT)).thenComparing(e -> e.id));
        return Collections.unmodifiableList(entries);
    } }

    /** Save a route under a new id, rejecting a name that already exists or a full store. */
    public Entry save(GpxRoute route) throws IOException { synchronized(LOCK) {
        if (route == null) throw new IOException("No route to save.");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Could not create the route store.");
        File[] existing = files();
        if (existing.length >= MAX_FILES) throw new IOException("The route store is full (" + MAX_FILES + " routes). Delete one before saving another.");
        for (Entry entry : list())
            if (entry.name.equalsIgnoreCase(route.name)) throw new IOException("A route named “" + route.name + "” already exists. Choose another name.");
        String id;
        File target;
        do { id = UUID.randomUUID().toString(); target = new File(directory, id + ".gpx"); } while (target.exists()||new File(directory,id+".meta").exists());
        File temp = File.createTempFile("gpx", ".tmp", directory);
        try {
            try (FileOutputStream out = new FileOutputStream(temp)) {
                GpxCodec.write(out, route);
                out.getFD().sync();
            }
            if (!temp.renameTo(target)) throw new IOException("Could not save the route to device storage.");
            temp = null;
        } finally {
            if (temp != null) temp.delete();
        }
        return entry(id,route,target);
    } }

    /** Load a stored route by id, preserving its name and point order. */
    public GpxRoute load(String id) throws IOException { synchronized(LOCK) {
        File file = resolve(id);
        if (!file.isFile()) throw new FileNotFoundException("No stored route with that id.");
        return readStored(file, id);
    } }

    private static GpxRoute readStored(File file, String id) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            List<GpxRoute> routes = GpxCodec.read(in, id);
            if (routes.size() != 1) throw new IOException("The stored route is empty or damaged.");
            return routes.get(0);
        }
    }

    /** Rename in place, retaining identity and every point; reject collisions before an atomic replacement. */
    public Entry rename(String id,String name)throws IOException {synchronized(LOCK){
        File target=resolve(id);
        GpxRoute old=readStored(target,id),renamed=new GpxRoute(name,old.points());
        if(old.name.equals(renamed.name))return entry(id,old,target);
        for(Entry e:list())if(!e.id.equals(id)&&e.name.equalsIgnoreCase(renamed.name))
            throw new IOException("A route with this name already exists.");
        File temp=File.createTempFile("gpx",".tmp",directory);
        try{
            try(FileOutputStream out=new FileOutputStream(temp)){GpxCodec.write(out,renamed);out.getFD().sync();}
            java.nio.file.Files.move(temp.toPath(),target.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }finally{if(temp.exists())temp.delete();}
        return entry(id,renamed,target);
    }}
    private static final int MAX_METADATA_BYTES=8192;
    private Entry entry(String id,GpxRoute route,File file){
        Metadata metadata;
        try{metadata=readMetadata(id);}catch(IOException|IllegalArgumentException invalid){metadata=null;}
        return new Entry(id,route,file.lastModified(),metadata);
    }
    private Metadata readMetadata(String id)throws IOException{
        File meta=resolve(id,".meta");
        if(!meta.exists())return Metadata.empty();
        if(!meta.isFile()||meta.length()>MAX_METADATA_BYTES)throw new IOException("Route metadata unavailable.");
        java.util.Properties p=new java.util.Properties();
        try(InputStream in=new FileInputStream(meta)){
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
            byte[] buffer=new byte[1024];
            for(int n;(n=in.read(buffer))!=-1;){
                if(n>MAX_METADATA_BYTES-out.size())throw new IOException("Route metadata too large.");
                out.write(buffer,0,n);
            }
            p.load(new java.io.ByteArrayInputStream(out.toByteArray()));
        }
        if(!"1".equals(p.getProperty("version"))||!p.stringPropertyNames().equals(new java.util.HashSet<>(java.util.Arrays.asList("version","city","country","event","purpose","source","validThrough"))))
            throw new IOException("Unsupported route metadata.");
        return new Metadata(p.getProperty("city"),p.getProperty("country"),p.getProperty("event"),p.getProperty("purpose"),p.getProperty("source"),p.getProperty("validThrough"));
    }

    /** Atomic, independent update. Never rewrites the GPX file or changes point order. */
    public Entry saveMetadata(String id,Metadata metadata)throws IOException{synchronized(LOCK){
        if(metadata==null)throw new IllegalArgumentException("Missing metadata.");
        File route=resolve(id);
        GpxRoute original=readStored(route,id);
        File target=resolve(id,".meta"),temp=File.createTempFile("route-meta",".tmp",directory);
        try{
            try(FileOutputStream out=new FileOutputStream(temp)){metadata.properties().store(out,null);out.getFD().sync();}
            if(temp.length()>MAX_METADATA_BYTES)throw new IOException("Route metadata too large.");
            java.nio.file.Files.move(temp.toPath(),target.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }finally{if(temp.exists())temp.delete();}
        Metadata saved=readMetadata(id);
        if(!saved.properties().equals(metadata.properties()))throw new IOException("Route metadata verification failed.");
        return new Entry(id,original,route.lastModified(),saved);
    }}

    /** Delete a stored route by id; a missing route is treated as already deleted. */
    public void delete(String id) throws IOException { synchronized(LOCK) {
        File file = resolve(id),meta=resolve(id,".meta");
        if (file.exists() && !file.delete()) throw new IOException("Could not delete the route.");
        if(meta.exists()&&!meta.delete())throw new IOException("Route deleted, but its metadata could not be removed.");
    } }

    private File[] files() {
        File[] found = directory.listFiles((dir, name) -> name.endsWith(".gpx") && ID.matcher(name.substring(0, name.length() - 4)).matches());
        return found == null ? new File[0] : found;
    }

    private static String idOf(File file) {
        String name = file.getName();
        return name.substring(0, name.length() - 4);
    }

    private File resolve(String id) throws IOException {return resolve(id,".gpx");}
    private File resolve(String id,String suffix) throws IOException {
        if (id == null || !ID.matcher(id).matches()) throw new IOException("Invalid route id.");
        File file = new File(directory, id + suffix);
        // Defence in depth: the resolved path must stay inside the store even if the id ever slipped through.
        if (java.nio.file.Files.isSymbolicLink(file.toPath()) ||
            !file.getCanonicalPath().startsWith(directory.getCanonicalPath() + File.separator))
            throw new IOException("Invalid route id.");
        return file;
    }
}
