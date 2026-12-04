package dev.pgs;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.io.IOException;
import java.util.TimeZone;

/**
 * Session stats: what the signed-in account gained in the last hour and the last 24 hours. The native side
 * reports the game's lifetime counters about once a minute (see session_stats.cpp); this keeps a rolling
 * history per account in its own preferences file, outside the settings backup. The counters are the
 * account's own, so they include play on other devices between readings.
 */
public final class SessionStats {
    private SessionStats() {}
    private static final Object LOCK = new Object();
    private static final long SAVE_MS = 5 * 60_000L;
    private static final SessionStatsHistory history = new SessionStatsHistory();
    private static SharedPreferences store, monthStore;
    private static final CalendarMonthWindow.Accumulator month = new CalendarMonthWindow.Accumulator();
    private static boolean monthDirty, writableMonth;
    private static String account = "";
    private static long savedAt;
    private static boolean dirty, writableHistory;

    private static String key() {
        String id = AccountProfiles.currentId();
        return id == null || id.isEmpty() || "unknown".equals(id) ? "" : id;
    }
    static void prepare(Context context) {
        if (context == null) return;
        synchronized (LOCK) {
            if (store != null) return;
            try { store = context.getApplicationContext().getSharedPreferences("pgs-session-stats", Context.MODE_PRIVATE); }
            catch (RuntimeException unavailable) { return; }
            try { monthStore = context.getApplicationContext().getSharedPreferences("session-stats-calendar-month", Context.MODE_PRIVATE); }
            catch (RuntimeException unavailable) { monthStore = null; }
            // Do not select or load a namespace until the game identity is verified.
        }
    }
    // Under LOCK. A failed outgoing save must not leak or discard history on a profile change.
    private static boolean follow(long now) {
        if (store == null || !AccountProfiles.statisticsAllowed()) return false;
        String current = key();
        if (current.isEmpty()) return false;
        if (current.equals(account)) return true;
        if (!persist(now, true)) return false;
        String stored = "";
        writableHistory = true;
        try { stored = store.getString(current, ""); }
        catch (RuntimeException incompatibleOrUnavailable) {
            // Keep an existing incompatible value untouched; this session can use memory only.
            writableHistory = false;
        }
        history.load(stored, now);
        String monthly = "";
        writableMonth = monthStore != null;
        if (writableMonth) {
            try { monthly = monthStore.getString(current, ""); }
            catch (RuntimeException incompatibleOrUnavailable) { writableMonth = false; }
        }
        month.load(monthly, now, TimeZone.getDefault());
        monthDirty = false;
        account = current;
        dirty = false; savedAt = now;
        return AccountProfiles.statisticsAllowed() && current.equals(key());
    }
    /** A native "session-stats" event: the counters read just now. */
    static void publish(String detail) {
        if (detail == null || detail.length() > 4096) return;
        double[] values = new double[SessionStatsHistory.READ_COUNT];
        try {
            JSONObject o = new JSONObject(detail);
            if (!o.has("xp")) return;
            values[SessionStatsHistory.XP] = o.getDouble("xp");
            values[SessionStatsHistory.CAUGHT] = o.getDouble("caught");
            values[SessionStatsHistory.SEEN] = o.getDouble("seen");
            values[SessionStatsHistory.STOPS] = o.getDouble("stops");
            values[SessionStatsHistory.KM] = o.getDouble("km");
            values[SessionStatsHistory.HATCHED] = o.getDouble("hatched");
            values[SessionStatsHistory.READ_BALANCE] = o.optDouble("dust", -1);
        } catch (Exception malformed) { return; }
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            if (!follow(now)) return;
            if (!history.record(now, values)) return;
            dirty = writableHistory;
            if (month.record(now, TimeZone.getDefault(), values)) monthDirty = writableMonth;
            if (now < savedAt || now - savedAt >= SAVE_MS) persist(now, false);
        }
    }
    /** The change over the last {@code windowMs} for the signed-in account, or null before the first reading. */
    static SessionStatsHistory.Change change(long windowMs) {
        synchronized (LOCK) {
            return follow(System.currentTimeMillis()) ? history.change(windowMs) : null;
        }
    }
    /** Month-to-date values for the verified account, with the actual endpoint coverage. */
    static SessionStatsHistory.Change monthChange() {
        synchronized (LOCK) {
            long now = System.currentTimeMillis();
            if (!follow(now)) return null;
            TimeZone zone = TimeZone.getDefault();
            double[] values = month.changes(now, zone);
            return values == null ? null : new SessionStatsHistory.Change(values,
                month.coveredMs(now, zone), month.updatedAt(), month.dustObserved());
        }
    }
    // Normal sampling uses asynchronous apply. Keep dirty until a durable account-transition save
    // succeeds; apply alone cannot report a disk write failure.
    private static boolean persist(long now, boolean durable) {
        boolean saved = true;
        // Try both stores independently. A failed monthly write must not prevent
        // the original rolling history from reaching disk, or vice versa.
        if (monthDirty) {
            if (monthStore == null || !writableMonth || account.isEmpty()) {
                saved = false;
            } else {
                try {
                    SharedPreferences.Editor monthly = monthStore.edit().putString(account, month.save());
                    if (durable) {
                        if (monthly.commit()) monthDirty = false;
                        else saved = false;
                    } else monthly.apply();
                } catch (RuntimeException unavailable) {
                    saved = false;
                }
            }
        }
        if (dirty) {
            if (store == null || !writableHistory || account.isEmpty()) {
                saved = false;
            } else {
                try {
                    SharedPreferences.Editor editor = store.edit().putString(account, history.save());
                    if (durable) {
                        if (editor.commit()) dirty = false;
                        else saved = false;
                    } else editor.apply();
                } catch (RuntimeException unavailable) {
                    saved = false;
                }
            }
        }
        // A partial failure must be retried, without allowing a profile switch
        // until all dirty writable stores have completed their durable saves.
        if (saved) savedAt = now;
        return saved;
    }
    static void flush() {
        synchronized (LOCK) { persist(System.currentTimeMillis(), false); }
    }
    /** Account switching runs this on the existing account I/O worker before restarting. */
    static void flushAccountWrites() throws IOException {
        synchronized (LOCK) {
            if (!persist(System.currentTimeMillis(), true))
                throw new IOException("Statistics save did not finish");
        }
    }
}
