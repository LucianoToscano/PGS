package dev.pgs;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;

/** Single private LiveShare destination. Legacy credentials can only request deletion. */
final class LiveShare {
    private LiveShare() {}
    private static final String PREFS = "pgs-live-v1";
    private static volatile String throwClass = "";
    private static volatile long throwAt;

    private static SharedPreferences prefs() {
        Context app = Control.application();
        return app == null ? null : app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean previousEnabled() {
        SharedPreferences p = prefs();
        return p == null || p.getBoolean("enabled", true);
    }

    static String previousName() {
        SharedPreferences p = prefs();
        return p == null ? "" : p.getString("name", "");
    }

    static boolean hasLegacyData() {
        SharedPreferences p = prefs();
        return p != null && p.getString("secret", null) != null;
    }

    /** Never send a position, capture, nickname or registration to the retired server. */
    static boolean deleteLegacyData() {
        SharedPreferences p = prefs();
        if (p == null) return false;
        String secret = p.getString("secret", null);
        if (secret == null) return true;
        HttpsURLConnection connection = null;
        try {
            connection = (HttpsURLConnection) new URL("https://live.faustusfoundry.com/v1/me").openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(10000);
            connection.setRequestMethod("DELETE");
            connection.setRequestProperty("Authorization", "Bearer " + secret);
            connection.setRequestProperty("Accept", "application/json");
            int code = connection.getResponseCode();
            if (code != 200 && code != 204 && code != 401) return false;
            return p.edit().remove("id").remove("secret").remove("displayName").commit();
        } catch (Exception ignored) {
            return false;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static void tick() { LiveShareDialog.tick(); }
    static boolean enabled() { return LiveShareDialog.enabled(); }
    static boolean needsMapNotice() { return LiveShareDialog.needsMapNotice(); }

    static void noteThrow(String encounterClass) {
        if (encounterClass == null || encounterClass.isEmpty()) return;
        throwClass = encounterClass;
        throwAt = SystemClock.elapsedRealtime();
    }

    private static String catchClass() {
        String now = Control.encounterClass();
        if (now != null && !now.isEmpty()) return now;
        return SystemClock.elapsedRealtime() - throwAt < 30_000 ? throwClass : "";
    }

    static void recordCatchJson(String json) { LiveShareDialog.recordCatchJson(json, catchClass()); }

    static void noteEncounterPosition(String detail) { LiveShareDialog.noteEncounterPosition(detail); }

    static double levelOf(double cpm) { return PgsLiveShareCapture.levelOf(cpm); }
    static String kindOfClass(String cls) { return PgsLiveShareCapture.kindOfClass(cls); }
    static boolean validCoordinates(double lat, double lon) {
        return Double.isFinite(lat) && Double.isFinite(lon) && Math.abs(lat) <= 90
            && Math.abs(lon) <= 180 && !(lat == 0 && lon == 0);
    }

    static void show(android.app.Activity activity) { LiveShareDialog.show(activity); }
}
