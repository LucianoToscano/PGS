package dev.pgs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Native-first Android artwork resolver. Only a verified owner-thread adapter may
 * publish an immutable pixel snapshot; no Unity objects or pointers cross here.
 * Until that adapter is proven, callers use the existing packaged or generic fallback.
 * PGS-owned artwork stays local and is never overridden by game art.
 */
final class PgsAssetManager {
    private static final int MAX_DEX = 1025;
    private static final int CACHE_BYTES = 6 * 1024 * 1024;
    // Charge negative and small entries at least 4 KiB so both bytes and entry count are bounded.
    private static final int MIN_ENTRY_BYTES = 4096;
    // Freeze each entry's weight at insertion: a caller recycling a bitmap
    // must not make LruCache's later subtraction use a different allocation size.
    private static final class CacheEntry {
        final Bitmap bitmap;
        final int bytes;
        CacheEntry(Bitmap bitmap) {
            this.bitmap = bitmap;
            this.bytes = bitmap == null ? MIN_ENTRY_BYTES :
                Math.max(MIN_ENTRY_BYTES, bitmap.getAllocationByteCount());
        }
    }
    private static final CacheEntry MISSING = new CacheEntry(null);
    private static final LruCache<String, CacheEntry> CACHE = new LruCache<String, CacheEntry>(CACHE_BYTES) {
        @Override protected int sizeOf(String key, CacheEntry value) { return value.bytes; }
    };

    // The bridge opens a session; the native worker checks metadata and ownership
    // before touching a game resource. Unavailable artwork always falls back.
    enum GameArt {
        ITEM, SPECIES_BASE, SPECIES_VARIANT, EGG, INCUBATOR, MEDAL, TYPE,
        BUDDY, REWARD, TEAM, GYM, MAP_OBJECT, RAID, EFFECT_FRAME, MODEL_THUMBNAIL
    }
    static final class NativeSession {
        private NativeSession() {}
    }
    private static NativeSession nativeSession;
    private static long nativeRevision;
    private static final String NATIVE_PREFIX = "native:";
    private static final int MAX_NATIVE_EDGE = 512;
    private static final int MAX_NATIVE_BYTES = 1024 * 1024;
    private static final int NATIVE_HEADER = 28, MAX_NATIVE_NAME = 96;
    static final long ART_REFRESH_NS = 1_000_000_000L;

    // The transport daemon is the only JNI mailbox client. UI lookups merely
    // offer bounded identity keys and immediately use the existing fallback.
    private static final int MAX_PENDING = 96;
    private static final long RETRY_NS = 60_000_000_000L;
    private static final LinkedHashMap<String,ArtRequest> pending = new LinkedHashMap<>();
    private static final LinkedHashMap<String,Long> retry = new LinkedHashMap<>();
    private static boolean bridgeEnabled;
    private static long bridgeEpoch, startedEpoch;
    private static ArtRequest inFlight;
    private static long flightDeadline;
    private static final class ArtRequest {
        final GameArt art; final String identity, key, name;
        final int kind, id, flags;
        ArtRequest(GameArt art,String identity,int kind,int id,int flags,String name){
            this.art=art;this.identity=identity;this.key=nativeKey(art,identity);
            this.kind=kind;this.id=id;this.flags=flags;this.name=name;
        }
    }

    private PgsAssetManager() {}

    private static ArtRequest requestFor(GameArt art,String identity){
        if(nativeKey(art,identity)==null)return null;
        try{
            int kind,id=0,flags=0;String name="";
            switch(art){
                case ITEM:kind=1;id=Integer.parseInt(identity);if(id>100000)return null;break;
                case SPECIES_BASE:kind=2;id=Integer.parseInt(identity);break;
                case TYPE:{
                    String[] p=identity.split("-",-1);if(p.length!=2)return null;
                    kind=3;id=Integer.parseInt(p[0]);flags=Integer.parseInt(p[1]);
                    if(id<1||id>18||flags<0||flags>3||!identity.equals(id+"-"+flags))return null;break;
                }
                case EGG:case INCUBATOR:
                    kind=art==GameArt.EGG?4:5;id=Integer.parseInt(identity);
                    if(id<1||id>100||!identity.equals(Integer.toString(id)))return null;break;
                case BUDDY:
                    if(identity.equals("best"))kind=7;
                    else if(identity.startsWith("emotion-")){kind=6;id=Integer.parseInt(identity.substring(8));if(id<0||id>100||!identity.equals("emotion-"+id))return null;}
                    else if(identity.startsWith("souvenir-")){kind=8;id=Integer.parseInt(identity.substring(9));if(id<1||id>100000||!identity.equals("souvenir-"+id))return null;}
                    else return null;break;
                case GYM:
                    if(!identity.startsWith("badge-"))return null;
                    kind=9;id=Integer.parseInt(identity.substring(6));if(id<0||id>4||!identity.equals("badge-"+id))return null;break;
                case REWARD:kind=10;name=identity;if(name.length()>96)return null;break;
                case MEDAL:{
                    int split=identity.indexOf('-');if(split<1)return null;
                    kind=11;id=Integer.parseInt(identity.substring(0,split));name=identity.substring(split+1);
                    if(id<0||id>4||name.isEmpty()||name.length()>96||!identity.equals(id+"-"+name))return null;break;
                }
                case EFFECT_FRAME:kind=12;id=Integer.parseInt(identity);
                    if(id<1||id>100000||!identity.equals(Integer.toString(id)))return null;break;
                case RAID:
                    if(!identity.startsWith("egg-"))return null;
                    kind=13;id=Integer.parseInt(identity.substring(4));
                    if(id<1||id>100000||!identity.equals("egg-"+id))return null;break;
                // No guessed identities for form, team, map or 3D thumbnails.
                default:return null;
            }
            return new ArtRequest(art,identity,kind,id,flags,name);
        }catch(RuntimeException invalid){return null;}
    }

    private static void offer(GameArt art,String identity){
        if(!bridgeEnabled||nativeSession==null)return;
        ArtRequest req=requestFor(art,identity);if(req==null)return;
        long now=System.nanoTime();Long until=retry.get(req.key);
        if(until!=null&&now-until<0)return;
        if(pending.containsKey(req.key)||(inFlight!=null&&inFlight.key.equals(req.key)))return;
        if(pending.size()<MAX_PENDING)pending.put(req.key,req);
    }
    private static void cooldown(ArtRequest req,long duration){
        retry.remove(req.key);retry.put(req.key,System.nanoTime()+duration);
        while(retry.size()>256)retry.remove(retry.keySet().iterator().next());
    }

    /** Called from the production transport worker, never from a view. */
    static synchronized void startNativeBridge(){
        if(bridgeEnabled)return;
        bridgeEnabled=true;resetNativeBridge();
    }
    static synchronized void resetNativeBridge(){
        if(!bridgeEnabled)return;
        pending.clear();retry.clear();inFlight=null;flightDeadline=0;
        if(++bridgeEpoch<=0)bridgeEpoch=1;
        beginNativeSession();
    }
    static void stopNativeBridge(){
        final long previous;
        synchronized(PgsAssetManager.class){
            previous=startedEpoch;startedEpoch=0;bridgeEnabled=false;
            pending.clear();retry.clear();inFlight=null;flightDeadline=0;
            endNativeSession(nativeSession);
        }
        if(previous!=0)try{nativeArtworkReset(previous);}catch(RuntimeException|LinkageError ignored){}
    }
    static void pumpNativeBridge(){
        long epoch,previous;NativeSession session;ArtRequest flight;
        synchronized(PgsAssetManager.class){
            if(!bridgeEnabled)return;
            epoch=bridgeEpoch;previous=startedEpoch;session=nativeSession;flight=inFlight;
        }
        try{
            if(previous!=epoch){
                if(previous!=0)nativeArtworkReset(previous);
                if(!nativeArtworkStart(epoch)){stopNativeBridge();return;}
                synchronized(PgsAssetManager.class){
                    if(bridgeEpoch!=epoch||!bridgeEnabled){nativeArtworkReset(epoch);return;}
                    startedEpoch=epoch;
                }
            }
            if(flight!=null){
                byte[] packet=nativeArtworkPoll(epoch);
                synchronized(PgsAssetManager.class){
                    if(bridgeEpoch!=epoch||!bridgeEnabled||inFlight!=flight)return;
                    if(packet==null){
                        if(System.nanoTime()-flightDeadline<0)return;
                        // Lost/unavailable worker: discard the old mailbox epoch.
                        cooldown(flight,RETRY_NS);inFlight=null;flightDeadline=0;
                        if(++bridgeEpoch<=0)bridgeEpoch=1;
                        return;
                    }
                    inFlight=null;flightDeadline=0;
                }
                boolean ok=acceptPacket(session,flight,packet);
                synchronized(PgsAssetManager.class){
                    if(bridgeEpoch==epoch&&bridgeEnabled)cooldown(flight,ok?2_000_000_000L:RETRY_NS);
                }
                return;
            }
            ArtRequest req;
            synchronized(PgsAssetManager.class){
                if(bridgeEpoch!=epoch||!bridgeEnabled||pending.isEmpty())return;
                req=pending.values().iterator().next();pending.remove(req.key);
                if(CACHE.get(req.key)!=null)return;
                Long until=retry.get(req.key);
                if(until!=null&&System.nanoTime()-until<0)return;
                inFlight=req;flightDeadline=System.nanoTime()+5_000_000_000L;
            }
            boolean accepted=nativeArtworkSubmit(epoch,req.kind,req.id,req.flags,req.name);
            synchronized(PgsAssetManager.class){
                if(bridgeEpoch!=epoch||!bridgeEnabled)return;
                if(!accepted&&inFlight==req){inFlight=null;flightDeadline=0;cooldown(req,RETRY_NS);}
            }
        }catch(RuntimeException|LinkageError|OutOfMemoryError unavailable){
            // Optional visual provider, not a gameplay transport failure.
            stopNativeBridge();
        }
    }
    private static boolean acceptPacket(NativeSession session,ArtRequest req,byte[] packet){
        if(packet.length<NATIVE_HEADER||packet.length>MAX_NATIVE_BYTES+NATIVE_HEADER+MAX_NATIVE_NAME)return false;
        ByteBuffer b=ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN);
        if(b.getInt()!=0x32524150||b.getInt()!=req.kind||b.getInt()!=req.id||b.getInt()!=req.flags)return false;
        int w=b.getInt(),h=b.getInt(),nameSize=b.getInt();
        if(nameSize<0||nameSize>MAX_NATIVE_NAME||nameSize!=req.name.length()||b.remaining()<nameSize)return false;
        for(int i=0;i<nameSize;i++)if((b.get()&255)!=req.name.charAt(i))return false;
        if(w<1||h<1||w>MAX_NATIVE_EDGE||h>MAX_NATIVE_EDGE||b.remaining()!=w*h*4)return false;
        byte[] rgba=new byte[b.remaining()];b.get(rgba);
        return publishNativePixels(session,req.art,req.identity,w,h,true,rgba);
    }
    private static native boolean nativeArtworkStart(long epoch);
    private static native boolean nativeArtworkSubmit(long epoch,int kind,int id,int flags,String name);
    private static native byte[] nativeArtworkPoll(long epoch);
    private static native void nativeArtworkReset(long epoch);

    /** The trusted adapter owns the token and must end it on version/session change. */
    static synchronized NativeSession beginNativeSession() {
        clearNative();
        nativeSession = new NativeSession();
        nativeRevision++;
        return nativeSession;
    }

    static synchronized void endNativeSession(NativeSession session) {
        if (session == null || session != nativeSession) return;
        nativeSession = null;
        clearNative();
        nativeRevision++;
    }

    private static void clearNative() {
        for (String key : CACHE.snapshot().keySet())
            if (key.startsWith(NATIVE_PREFIX)) CACHE.remove(key);
    }

    static synchronized long nativeRevision() { return nativeRevision; }

    private static String nativeKey(GameArt kind, String identity) {
        if (kind == null || identity == null || identity.length() > 128 ||
            !identity.matches("[A-Za-z0-9_-]+")) return null;
        if (kind == GameArt.ITEM || kind == GameArt.SPECIES_BASE) {
            try {
                int id = Integer.parseInt(identity);
                if (id <= 0 || !Integer.toString(id).equals(identity) ||
                    (kind == GameArt.SPECIES_BASE && id > MAX_DEX)) return null;
            } catch (NumberFormatException invalid) { return null; }
        }
        return NATIVE_PREFIX + kind.name() + ":" + identity;
    }

    /**
     * Accept only exact identities and bounded, immutable ARGB pixel snapshots.
     * The adapter must never recycle a published bitmap or reuse the token for
     * another game version/session. Nothing is persisted or sent over the network.
     */
    static synchronized boolean publishNativeArt(NativeSession session, GameArt kind,
                                                 String identity, Bitmap bitmap) {
        String key = nativeKey(kind, identity);
        if (session == null || session != nativeSession || key == null || bitmap == null ||
            bitmap.isRecycled() || bitmap.isMutable() || bitmap.getConfig() != Bitmap.Config.ARGB_8888 ||
            bitmap.getWidth() < 1 || bitmap.getHeight() < 1 ||
            bitmap.getWidth() > MAX_NATIVE_EDGE || bitmap.getHeight() > MAX_NATIVE_EDGE ||
            bitmap.getAllocationByteCount() > MAX_NATIVE_BYTES) return false;
        CacheEntry previous = CACHE.get(key);
        if (previous == null || previous.bitmap != bitmap) {
            CACHE.put(key, new CacheEntry(bitmap));
            nativeRevision++;
        }
        return true;
    }

    /**
     * Boundary for the owner-thread native adapter. Accepts only a cropped,
     * unrotated RGBA8888 snapshot with straight alpha (no atlas or Unity pointer).
     * The caller must validate the sprite/texture identity and readability on
     * the game owner thread; conversion runs outside the cache lock.
     */
    static boolean publishNativePixels(NativeSession session, GameArt kind, String identity,
                                       int width, int height, boolean bottomUp, byte[] rgba) {
        synchronized (PgsAssetManager.class) {
            if (session == null || session != nativeSession || nativeKey(kind, identity) == null) return false;
        }
        int[] argb = rgbaToArgb(width, height, bottomUp, rgba);
        if (argb == null) return false;
        try {
            Bitmap bitmap = Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888);
            // A reset during conversion invalidates this publication.
            return publishNativeArt(session, kind, identity, bitmap);
        } catch (RuntimeException | OutOfMemoryError unavailable) { return false; }
    }

    static int[] rgbaToArgb(int width, int height, boolean bottomUp, byte[] rgba) {
        if (width < 1 || height < 1 || width > MAX_NATIVE_EDGE || height > MAX_NATIVE_EDGE ||
            rgba == null || rgba.length != width * height * 4 || rgba.length > MAX_NATIVE_BYTES) return null;
        int[] out;
        try { out = new int[width * height]; } catch (OutOfMemoryError unavailable) { return null; }
        for (int y=0; y<height; y++) {
            int sourceY = bottomUp ? height-1-y : y;
            for (int x=0; x<width; x++) {
                int p=(sourceY*width+x)*4;
                int alpha=rgba[p+3]&255;
                out[y*width+x] = alpha==0 ? 0 : (alpha<<24)|((rgba[p]&255)<<16)|((rgba[p+1]&255)<<8)|(rgba[p+2]&255);
            }
        }
        return out;
    }

    /** Never blocks on Unity, downloads, reflection or a game RPC. */
    static synchronized Bitmap nativeArt(GameArt kind, String identity) {
        if (nativeSession == null) return null;
        String key = nativeKey(kind, identity);
        if (key == null) return null;
        CacheEntry entry = CACHE.get(key);
        Bitmap bitmap = entry == null ? null : entry.bitmap;
        // A recycled entry must be removed, otherwise the mailbox worker sees a cache
        // hit and never retries the exact native identity.
        if (bitmap != null && bitmap.isRecycled()) {
            CACHE.remove(key);
            bitmap = null;
        }
        if(bitmap==null){offer(kind,identity);return null;}
        return bitmap;
    }

    private static Bitmap prefer(Bitmap nativeBitmap, Context context, String fallback, int sample) {
        return nativeBitmap != null ? nativeBitmap : decode(context, fallback, sample);
    }

    static String berryPath(int id) {
        switch (id) {
            case 701: case 703: case 705: case 706:
                return "pgs/map-icons/berry-" + id + ".png";
            // The packaged artwork predates the current Silver Pinap item ID.
            case 708: return "pgs/map-icons/berry-707.png";
            default: return null;
        }
    }

    static Bitmap berry(Context context, int id) {
        return berryPath(id) == null ? null : item(context, id);
    }

    /** Only exact item IDs with verified fallback artwork; never guess from a label. */
    static Bitmap item(Context context, int id) {
        if (id <= 0) return null;
        String fallback = id == 1401 ? "pgs/map-icons/auto-raid.png" : berryPath(id);
        return prefer(nativeArt(GameArt.ITEM, Integer.toString(id)), context, fallback, 1);
    }

    static Bitmap species(Context context, int dexId) {
        if (dexId < 1 || dexId > MAX_DEX) return null;
        // Base-species artwork only. Do not use this to assert form, gender or shiny.
        return prefer(nativeArt(GameArt.SPECIES_BASE, Integer.toString(dexId)), context,
            "pgs/feed-icons/pokemon/" + dexId + ".png", 1);
    }

    // Typed entry points use actual game identity, not a translated label.
    static Bitmap type(int id,boolean bordered,boolean noBackground){
        return nativeArt(GameArt.TYPE,id+"-"+((bordered?1:0)|(noBackground?2:0)));
    }
    static Bitmap egg(int km,boolean incubated){return nativeArt(incubated?GameArt.INCUBATOR:GameArt.EGG,Integer.toString(km));}
    static Bitmap buddyEmotion(int id){return nativeArt(GameArt.BUDDY,"emotion-"+id);}
    static Bitmap bestBuddy(){return nativeArt(GameArt.BUDDY,"best");}
    static Bitmap souvenir(int id){return nativeArt(GameArt.BUDDY,"souvenir-"+id);}
    static Bitmap gymBadge(int rank){return nativeArt(GameArt.GYM,"badge-"+rank);}
    static Bitmap medal(String key,int rank){return key==null?null:nativeArt(GameArt.MEDAL,rank+"-"+key);}
    static Bitmap questIcon(String key){return nativeArt(GameArt.REWARD,key);}
    static Bitmap effectBanner(int move){return nativeArt(GameArt.EFFECT_FRAME,Integer.toString(move));}
    /** Raw RaidLevel from the verified local game snapshot, never a feed star count. */
    static Bitmap raidEgg(int raidLevel){return raidLevel<=0?null:nativeArt(GameArt.RAID,"egg-"+raidLevel);}

    /** Even if no artwork ever arrives, visible controls can retry after queue pressure/cooldown. */
    static boolean refreshDue(long previousRevision,long currentRevision,long nextRefresh,long now){
        return previousRevision!=currentRevision||now-nextRefresh>=0;
    }

    /** Only existing game-art identities, never arbitrary PGS/custom filenames. */
    static Bitmap gameMapIcon(Context context, String name) {
        if (name == null) return null;
        GameArt kind;
        switch (name) {
            case "stop.png": kind = GameArt.MAP_OBJECT; break;
            case "gym.png": kind = GameArt.GYM; break;
            case "team-blue.png": case "team-red.png": case "team-yellow.png":
                kind = GameArt.TEAM; break;
            case "raid-normal.png": case "raid-rare.png": case "raid-legendary.png":
            case "raid-primal.png": case "raid-ultra.png": case "raid-shadow.png":
            case "raid-active.png": case "raid-mega-active.png": case "raid-primal-active.png":
            case "raid-shadow-active.png": kind = GameArt.RAID; break;
            default: return mapIcon(context, name);
        }
        return prefer(nativeArt(kind, name.substring(0, name.length()-4)), context,
            "pgs/map-icons/" + name, 1);
    }

    /** PGS-owned/personalized art and explicitly retained packaged art. */
    static Bitmap mapIcon(Context context, String name) {
        return mapIcon(context, name, 1);
    }

    static Bitmap mapIcon(Context context, String name, int sample) {
        if (name == null || !name.matches("[A-Za-z0-9_-]+\\.png")) return null;
        return decode(context, "pgs/map-icons/" + name, sample);
    }

    private static synchronized Bitmap decode(Context context, String path, int sample) {
        if (context == null || path == null || sample < 1 || sample > 16) return null;
        // The process may initialize its Root payload after an earlier APK asset lookup.
        final String source = PgAssets.rooted() ? "root:" : "apk:";
        final String key = source + sample + ":" + path;
        CacheEntry cached = CACHE.get(key);
        if (cached == MISSING) return null;
        if (cached != null) {
            if (!cached.bitmap.isRecycled()) return cached.bitmap;
            CACHE.remove(key);
        }
        Bitmap bitmap = null;
        try (InputStream in = PgAssets.open(context, path)) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            options.inSampleSize = sample;
            bitmap = BitmapFactory.decodeStream(in, null, options);
        } catch (OutOfMemoryError unavailable) {
            // Transient memory pressure is not proof that the file is missing.
            // Do not poison the negative cache; the next request may succeed.
            return null;
        } catch (Exception ignored) {
            // An unavailable resource must not change any menu or gameplay action.
        }
        if (bitmap == null || bitmap.isRecycled()) {
            CACHE.put(key, MISSING);
            return null;
        }
        // An oversized individual image would evict the entire 6 MiB LRU before
        // immediately being evicted itself. Render it uncached with the existing
        // requested sampling, preserving all the small sprites already loaded.
        if (bitmap.getAllocationByteCount() <= CACHE_BYTES) CACHE.put(key, new CacheEntry(bitmap));
        return bitmap;
    }
}
