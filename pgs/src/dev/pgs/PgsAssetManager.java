package dev.pgs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import java.io.InputStream;

/**
 * Shared Android-side artwork resolver for packaged fallback assets.
 * Unity Sprite requests stay on the game's owner thread; no native object or
 * gameplay data crosses into this cache. Missing art leaves the caller's fallback intact.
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

    private PgsAssetManager() {}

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
        return decode(context, berryPath(id), 1);
    }

    /** Only exact item IDs with verified fallback artwork; never guess from a label. */
    static Bitmap item(Context context, int id) {
        if (id == 1401) return mapIcon(context, "auto-raid.png"); // Verified free raid ticket, not premium or remote.
        return berry(context, id);
    }

    static Bitmap species(Context context, int dexId) {
        if (dexId < 1 || dexId > MAX_DEX) return null;
        // Base-species artwork only. Do not use this to assert form, gender or shiny.
        return decode(context, "pgs/feed-icons/pokemon/" + dexId + ".png", 1);
    }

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
