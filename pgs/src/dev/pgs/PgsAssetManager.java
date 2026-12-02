package dev.pgs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import java.io.InputStream;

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
    private static final Bitmap MISSING = Bitmap.createBitmap(1, 1, Bitmap.Config.ALPHA_8);
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(CACHE_BYTES) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return value == MISSING ? MIN_ENTRY_BYTES : Math.max(MIN_ENTRY_BYTES, value.getAllocationByteCount());
        }
    };

    // This is a cache ingress contract, NOT a native provider. No production caller
    // opens a session until native metadata, identity and lifetime are verified.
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

    private PgsAssetManager() {}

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
        Bitmap previous = CACHE.get(key);
        if (previous != bitmap) {
            CACHE.put(key, bitmap);
            nativeRevision++;
        }
        return true;
    }

    /**
     * Boundary for a future verified native adapter. Accepts only a cropped,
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
        Bitmap bitmap = CACHE.get(key);
        return bitmap == null || bitmap.isRecycled() ? null : bitmap;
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
        Bitmap cached = CACHE.get(key);
        if (cached != null) return cached == MISSING ? null : cached;
        Bitmap bitmap = null;
        try (InputStream in = PgAssets.open(context, path)) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            options.inSampleSize = sample;
            bitmap = BitmapFactory.decodeStream(in, null, options);
        } catch (Exception ignored) {
            // An unavailable resource must not change any menu or gameplay action.
        }
        CACHE.put(key, bitmap != null ? bitmap : MISSING);
        return bitmap;
    }
}
