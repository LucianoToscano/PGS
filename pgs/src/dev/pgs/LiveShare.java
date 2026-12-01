package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.ColorDrawable;
import android.os.SystemClock;
import android.text.InputType;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Live map sharing (on by default; the player can turn it off): while it is on AND PGS's location
 * override is on, the
 * spoofed position (about every 15 s) and each catch go to the temporary external Live server at live.faustusfoundry.com. With the override off nothing is sent, because the position would then be the
 * player's real one. Nothing is sent until a one-time notice on the map has said that
 * sharing is on and where to turn it off; a player who turned it off stays off. No account, trainer name or device
 * identifier is sent: the server issues a random
 * install id and secret, kept in an app-private preferences file and left out of settings backups (a
 * restored backup must never switch sharing on without the consent screen).
 */
final class LiveShare {
    private LiveShare() {}

    static final String SERVER = "https://live.faustusfoundry.com";
    private static final String PREFS = "pgs-live-v1";
    private static final int QUEUE_MAX = 200, BATCH_MAX = 100;
    private static final long IDLE_POS_MS = 60_000;      // an unchanged position is re-sent this often
    private static final double MOVED_M = 5, TELEPORT_M = 1_000;

    private static final Object LOCK = new Object();
    private static final Object NETWORK = new Object();
    private static final ArrayDeque<JSONObject> queue = new ArrayDeque<>();
    private static final SecureRandom random = new SecureRandom();
    private static volatile boolean started, enabled;
    // The one-time notice: sharing starts only once it has been shown ("noticed" pref).
    private static volatile boolean noticed, noticePosted;
    private static volatile String status = "Off", serverMessage = null, displayName = "";
    private static volatile int intervalS = 15;
    private static volatile boolean stoppedByServer;
    private static volatile long lastSentAt, nextSendAt, backoffUntil, backoffMs;
    private static volatile long lastRegisterAttempt;
    private static boolean sharing;                       // loop thread only
    private static double lastLat = Double.NaN, lastLon = Double.NaN;
    private static long lastPosAt;

    private static SharedPreferences prefs() {
        Context app = Control.application();
        return app == null ? null : app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Selecting the new destination is durable and exclusive. Old credentials remain only for explicit deletion. */
    static boolean ownSelected() {
        SharedPreferences p = prefs();
        return p != null && p.getBoolean("ownServerSelected", false);
    }

    static boolean selectOwnServer() {
        synchronized (NETWORK) {
            synchronized (LOCK) {
                SharedPreferences p = prefs();
                if (p == null || !p.edit().putBoolean("ownServerSelected", true)
                        .putBoolean("enabled", false).putBoolean("noticed", true).commit()) return false;
                enabled = false; noticed = true; queue.clear();
                status = "Off";
                return true;
            }
        }
    }

    /** Called every motion step; starts the sender thread once, after the stored choice is read. */
    static void tick() {
        if (ownSelected()) { LiveShareDialog.tick(); return; }
        if (!started) {
            SharedPreferences p = prefs();
            if (p == null) return;
            synchronized (LOCK) { if (started) return; started = true; }
            enabled = p.getBoolean("enabled", true) && !ownSelected();  // preserve the existing choice; never restart after migration
            // Someone who switched it on through the consent screen has already seen what is shared.
            noticed = p.getBoolean("noticed", false);
            displayName = p.getString("displayName", "");
            Thread loop = new Thread(LiveShare::loop, "pgs-live");
            loop.setDaemon(true);
            loop.start();
        }
        if (enabled && !noticed && !noticePosted && Control.liveShareReady() && Control.vgpMapVisible()) {  // on the map, not the loading screen
            Activity activity = Control.accountActivity();
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
            noticePosted = true;
            activity.runOnUiThread(() -> showNotice(activity));
        }
    }

    /**
     * The one-time notice on the map: a non-blocking message that sharing is on and where to turn it off
     * (the settings page lists exactly what is sent). Sharing starts only after the player continues.
     */
    private static void showNotice(Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) { noticePosted = false; return; }
        if (!enabled || noticed || !Control.liveShareReady()) { noticePosted = false; return; }
        AlertDialog notice = new AlertDialog.Builder(MapTheme.wrap(activity))
            .setTitle(I18n.t("Live map sharing"))
            .setMessage(I18n.t(CONSENT))
            .setPositiveButton(I18n.t("Continue"), (d,w) -> answerNotice(true))
            .setNegativeButton(I18n.t("Turn off"), (d,w) -> answerNotice(false)).create();
        DialogLifecycle.bind(activity, notice, () -> { if (!noticed) noticePosted = false; });
        notice.setOnShowListener(d -> MapTheme.styleButtons(notice));
        notice.show();
    }

    private static void answerNotice(boolean keep) {
        noticed = true;
        SharedPreferences p = prefs();
        if (p != null) p.edit().putBoolean("noticed", true).apply();
        setEnabled(keep);
        Control.event("live-map", enabled ? "notice shown: sharing on" : "notice answered: sharing turned off");
    }

    static boolean enabled() { return enabled; }
    static boolean needsMapNotice() { return started && enabled && !noticed; }

    // --- Catch records ------------------------------------------------------------------------------

    // CP multiplier per level 1..55 (whole levels); half levels are sqrt((a^2+b^2)/2) of their neighbours.
    private static final double[] CPM = {0.094, 0.16639787, 0.21573247, 0.25572005, 0.29024988, 0.3210876, 0.34921268,
        0.37523559, 0.39956728, 0.42250001, 0.44310755, 0.46279839, 0.48168495, 0.49985844, 0.51739395, 0.53435433,
        0.55079269, 0.56675452, 0.58227891, 0.59740001, 0.61215729, 0.62656713, 0.64065295, 0.65443563, 0.667934,
        0.68116492, 0.69414365, 0.70688421, 0.71939909, 0.7317, 0.73776948, 0.74378943, 0.74976104, 0.75568551,
        0.76156384, 0.76739717, 0.7731865, 0.77893275, 0.78463697, 0.79030001, 0.79530001, 0.8003, 0.8053,
        0.81029999, 0.81529999, 0.82029999, 0.82529999, 0.83029999, 0.83529999, 0.84029999, 0.84529999, 0.85029999,
        0.85529999, 0.86029999, 0.86529999};

    /** The level (1..55 in half steps) whose CP multiplier is closest to {@code cpm}. */
    static double levelOf(double cpm) {
        double best = 1, gap = Double.MAX_VALUE;
        for (int i = 0; i < CPM.length; i++) {
            double whole = Math.abs(CPM[i] - cpm);
            if (whole < gap) { gap = whole; best = i + 1; }
            if (i + 1 < CPM.length) {
                double half = Math.sqrt((CPM[i] * CPM[i] + CPM[i + 1] * CPM[i + 1]) / 2);
                if (Math.abs(half - cpm) < gap) { gap = Math.abs(half - cpm); best = i + 1.5; }
            }
        }
        return best;
    }

    private static final String[] KINDS = {"wild", "raid", "rocket", "research", "max", "incense", "lure", "gbl", "egg", "photobomb", "other"};

    /** Kind for a hand-thrown catch, from the encounter class the native side reported for it. */
    static String kindOfClass(String cls) {
        String c = cls == null ? "" : cls.toLowerCase(Locale.US);
        if (c.contains("raid")) return "raid";
        if (c.contains("incident")) return "rocket";
        if (c.contains("quest")) return "research";
        if (c.contains("station") || c.contains("bread")) return "max";
        if (c.contains("incense") || c.contains("dailyencounter")) return "incense";
        if (c.contains("troydisk") || c.contains("lure")) return "lure";
        if (c.contains("photobomb")) return "photobomb";
        if (c.contains("wild")) return "wild";
        return "other";
    }

    // The encounter class at the last ball throw: a catch record can arrive after the encounter screen
    // closed (storage lists the catch late), when Control's current class is already cleared.
    private static volatile String throwClass = "";
    private static volatile long throwAt;
    static void noteThrow(String encounterClass) {
        if (encounterClass == null || encounterClass.isEmpty()) return;
        throwClass = encounterClass; throwAt = SystemClock.elapsedRealtime();
    }
    private static String catchClass() {
        String now = Control.encounterClass();
        if (now != null && !now.isEmpty()) return now;
        return SystemClock.elapsedRealtime() - throwAt < 30_000 ? throwClass : "";
    }

    /** The native "catch-record" event: {dex, form, costume, shiny, iv:[a,d,s], cp, cpm, kind}. */
    static void recordCatchJson(String json) {
        if (ownSelected()) { LiveShareDialog.recordCatchJson(json, catchClass()); return; }
        if (!enabled || !noticed || stoppedByServer) return;
        try {
            JSONObject o = new JSONObject(json);
            JSONArray iv = o.getJSONArray("iv");
            String kind = o.optString("kind", "other");
            // Hand throws ("encounter", or "max" from the ball's Max flag) are named from the encounter's class,
            // which also tells a reward encounter apart: research rewards are QuestMapPokemon, and the game
            // flags some of them (Dynamax rewards) as Max encounters.
            if ("encounter".equals(kind) || "max".equals(kind)) {
                String fromClass = kindOfClass(catchClass());
                if ("encounter".equals(kind) || "research".equals(fromClass)) kind = fromClass;
            }
            // Reward encounters (research, Go Battle League, collection rewards) can be caught anywhere, so
            // the place they were caught says nothing about where the Pokemon is: they are not shared.
            if ("research".equals(kind) || "gbl".equals(kind)) {
                // Reward encounters are deliberately not shared.
                return;
            }
            boolean known = false;
            for (String k : KINDS) if (k.equals(kind)) known = true;
            recordCatch(o.getInt("dex"), o.optInt("form", 0), o.optInt("costume", 0), o.optBoolean("shiny", false),
                iv.getInt(0), iv.getInt(1), iv.getInt(2), o.getInt("cp"), levelOf(o.optDouble("cpm", 0)), known ? kind : "other",
                o.optDouble("lat", Double.NaN), o.optDouble("lon", Double.NaN));
        } catch (Exception ignored) {}
    }

    /**
     * A confirmed catch, from the native catch record. Queued only while sharing. {@code lat}/{@code lon} are
     * where the Pokemon was (its map spawn); without them, or if they are implausibly far from the player
     * (over 5 km), the player's spoofed position is used.
     */
    static void recordCatch(int dex, int form, int costume, boolean shiny, int atk, int def, int sta, int cp, double level, String kind,
                            double lat, double lon) {
        if (!enabled || !noticed || stoppedByServer || !spoofing()) return;
        if (dex < 1 || dex > 1025 || atk < 0 || atk > 15 || def < 0 || def > 15 || sta < 0 || sta > 15) return;
        try {
            JSONObject e = event("catch");
            double playerLat = Control.engine.latitude, playerLon = Control.engine.longitude;
            if (!validCoordinates(playerLat, playerLon) || !spoofing()) return;
            boolean own = Double.isFinite(lat) && Double.isFinite(lon) && Math.abs(lat) <= 90 && Math.abs(lon) <= 180
                && !(lat == 0 && lon == 0) && meters(lat, lon, playerLat, playerLon) <= 5_000;
            e.put("lat", round6(own ? lat : playerLat)).put("lon", round6(own ? lon : playerLon));
            e.put("dex", dex).put("form", Math.max(0, form)).put("costume", Math.max(0, costume)).put("shiny", shiny);
            e.put("iv", new JSONArray().put(atk).put(def).put(sta));
            e.put("cp", Math.max(10, Math.min(10000, cp)));
            e.put("level", Math.max(1.0, Math.min(55.0, Math.round(level * 2) / 2.0)));
            e.put("kind", kind == null ? "other" : kind);
            enqueue(e);
            // Do not copy catch payloads into the run log.
        } catch (Exception ignored) {}
    }

    // --- Sender loop --------------------------------------------------------------------------------

    /** Location override on, game in front and connected: the position is the spoofed one. */
    private static boolean spoofing() { return Control.liveShareReady() && Control.engine.enabled; }

    private static void loop() {
        while (true) {
            try {
                step();
                Thread.sleep(1000);
            } catch (InterruptedException stop) {
                return;
            } catch (Throwable error) {
                status = "Error: " + error.getClass().getSimpleName();
                try { Thread.sleep(5000); } catch (InterruptedException stop) { return; }
            }
        }
    }

    private static void step() throws Exception {
        long now = SystemClock.elapsedRealtime();
        boolean on = enabled && noticed && !stoppedByServer;
        boolean spoof = on && spoofing();
        if (sharing && !spoof) {                        // sharing or spoofing stopped: remove the marker now
            sharing = false;
            synchronized (LOCK) { queue.clear(); }
            if (credentials() != null) { enqueue(event("bye")); nextSendAt = 0; }
        }
        if (on && spoof && !sharing) { sharing = true; lastPosAt = 0; nextSendAt = 0; }
        if (sharing) {
            double lat = Control.engine.latitude, lon = Control.engine.longitude;
            if (validCoordinates(lat, lon) && spoofing()) {
                double moved = Double.isNaN(lastLat) ? Double.MAX_VALUE : meters(lastLat, lastLon, lat, lon);
                if (lastPosAt == 0 || (moved >= MOVED_M && now - lastPosAt >= intervalS * 1000L) || now - lastPosAt >= IDLE_POS_MS) {
                    JSONObject e = event("pos").put("lat", round6(lat)).put("lon", round6(lon))
                        .put("activity", activity(moved >= TELEPORT_M && moved != Double.MAX_VALUE));
                    enqueue(e);
                    lastLat = lat; lastLon = lon; lastPosAt = now;
                }
            }
        }
        boolean empty;
        synchronized (LOCK) { empty = queue.isEmpty(); }
        if (!on) {
            status = !enabled ? "Off" : !noticed ? "Starts on the map, after a one-time notice"
                : "Stopped by the server" + (serverMessage == null ? "" : ": " + serverMessage);
            // Gameplay data is discarded when sharing stops; only marker removal may remain.
            if (empty || stoppedByServer || credentials() == null) return;
        } else if (empty) {
            if (!sharing) status = "Paused: the location override is off";
            return;
        }
        if (now < backoffUntil || now < nextSendAt) return;
        synchronized (NETWORK) { send(now); }
    }

    private static String activity(boolean jumped) {
        if (AutoRaid.running()) return "auto-raid";
        if (AutoRocket.running()) return "rocket";
        if (StampRally.running()) return "tour";
        if (ShundoSniper.active()) return "snipe";
        if (Control.routeRunning()) return "route";
        if (AutoMax.running() || OneShotAutomation.incenseRunning()) return "other";
        if (jumped) return "teleport";
        return Control.engine.walking ? "walk" : "idle";
    }

    // --- HTTP ---------------------------------------------------------------------------------------

    private static String[] credentials() {
        SharedPreferences p = prefs();
        if (p == null) return null;
        String id = p.getString("id", null), secret = p.getString("secret", null);
        return id == null || secret == null ? null : new String[]{id, secret};
    }

    private static boolean register() throws Exception {
        if (!enabled || !noticed || stoppedByServer || !spoofing()) return false;
        long now = SystemClock.elapsedRealtime();
        if (lastRegisterAttempt != 0 && now - lastRegisterAttempt < 10 * 60_000L) return false;
        lastRegisterAttempt = now;
        JSONObject body = new JSONObject().put("app_version", appVersion()).put("build", PgAssets.rooted() ? "root" : "nonroot");
        Response r = request("POST", "/v1/register", null, body);
        if (r.code != 201 && r.code != 200) { status = "Could not register (HTTP " + r.code + ")"; return false; }
        JSONObject o = new JSONObject(r.body);
        String id = o.optString("id", ""), secret = o.optString("secret", "");
        if (id.isEmpty() || secret.isEmpty()) { status = "Could not register (bad reply)"; return false; }
        displayName = o.optString("display_name", "");
        clampInterval(o.optInt("interval_s", intervalS));
        SharedPreferences p = prefs();
        if (p != null) p.edit().putString("id", id).putString("secret", secret).putString("displayName", displayName).apply();
        Control.event("live-map", "registered");
        // A nickname chosen before (or kept across a reset) is applied to the new identity.
        String name = p == null ? "" : p.getString("name", "");
        if (!name.isEmpty() && enabled && noticed && spoofing()) rename(name);
        return true;
    }

    private static void send(long now) throws Exception {
        String[] auth = credentials();
        if (auth == null) { if (!register()) return; auth = credentials(); if (auth == null) return; }
        JSONArray events = new JSONArray();
        synchronized (LOCK) { for (JSONObject e : queue) { if (events.length() >= BATCH_MAX) break; events.put(e); } }
        if (events.length() == 0) return;
        JSONObject body = new JSONObject().put("v", 1).put("sent_at", System.currentTimeMillis() / 1000).put("app_version", appVersion()).put("events", events);
        if (!enabled || !noticed || stoppedByServer || !spoofing()) {
            for (int i=0;i<events.length();i++) if (!"bye".equals(events.getJSONObject(i).optString("type"))) return;
        }
        Response r = request("POST", "/v1/events", auth[1], body);
        if (r.code == 401) {                              // identity deleted or unknown: start a new one
            clearCredentials();
            status = "Registering again";
            return;
        }
        if (r.code == 429 || r.code >= 500 || r.code < 0) {
            backoffMs = backoffMs == 0 ? 30_000 : Math.min(600_000, backoffMs * 2);
            backoffUntil = now + backoffMs;
            status = (r.code == 429 ? "Rate limited" : r.code < 0 ? "No connection" : "Server error " + r.code) + "; retrying in " + backoffMs / 1000 + " s";
            return;
        }
        backoffMs = 0;
        synchronized (LOCK) { for (int i = 0; i < events.length(); i++) queue.remove(events.getJSONObject(i)); }
        if (r.code != 202 && r.code != 200) { status = "Server refused the update (HTTP " + r.code + ")"; nextSendAt = now + intervalS * 1000L; return; }
        JSONObject o = new JSONObject(r.body);
        if (!o.optBoolean("accept", true)) {
            stoppedByServer = true;
            serverMessage = o.isNull("message") ? null : o.optString("message", null);
            Control.event("live-map", "server stopped sharing: " + serverMessage);
            synchronized (LOCK) { queue.clear(); }
            return;
        }
        clampInterval(o.optInt("interval_s", intervalS));
        lastSentAt = System.currentTimeMillis();
        nextSendAt = now + intervalS * 1000L;
        int rejected = o.optInt("rejected", 0);
        if (rejected > 0) Control.event("live-map", "batch of " + events.length() + ": accepted " + o.optInt("accepted", 0) + ", rejected " + rejected);
        if (enabled) status = sharing ? "Sharing" + (rejected > 0 ? " (" + rejected + " not accepted)" : "") : "Paused: the location override is off";
    }

    private static void rename(String name) throws Exception {
        String[] auth = credentials();
        if (auth == null) return;
        JSONObject body = new JSONObject().put("name", name.isEmpty() ? JSONObject.NULL : name);
        Response r = request("PATCH", "/v1/me", auth[1], body);
        if (r.code == 200) {
            displayName = new JSONObject(r.body).optString("display_name", displayName);
            SharedPreferences p = prefs();
            if (p != null) p.edit().putString("displayName", displayName).apply();
        } else throw new java.io.IOException("HTTP " + r.code);
    }

    private static final class Response { int code; String body = ""; }

    private static Response request(String method, String path, String secret, JSONObject body) {
        Response out = new Response();
        // After migration only an explicit deletion of old data is permitted at the old origin.
        if (ownSelected() && !("DELETE".equals(method) && "/v1/me".equals(path))) {
            out.code = 403; return out;
        }
        HttpURLConnection http = null;
        try {
            http = (HttpURLConnection) new URL(SERVER + path).openConnection();
            http.setInstanceFollowRedirects(false);
            http.setConnectTimeout(15_000); http.setReadTimeout(20_000);
            http.setRequestMethod(method);  // Android's HttpURLConnection (OkHttp) accepts PATCH
            http.setRequestProperty("User-Agent", "PGS-Live");
            http.setRequestProperty("Accept", "application/json");
            if (secret != null) http.setRequestProperty("Authorization", "Bearer " + secret);
            if (body != null) {
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                http.setDoOutput(true);
                http.setRequestProperty("Content-Type", "application/json");
                http.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream os = http.getOutputStream()) { os.write(bytes); }
            }
            out.code = http.getResponseCode();
            InputStream in = out.code >= 400 ? http.getErrorStream() : http.getInputStream();
            if (in != null) try (InputStream stream = in) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192]; int n;
                while ((n = stream.read(buffer)) != -1) { if (bytes.size() + n > 64 * 1024) break; bytes.write(buffer, 0, n); }
                out.body = bytes.toString("UTF-8");
            }
        } catch (Exception e) {
            out.code = -1;
        } finally { if (http != null) http.disconnect(); }
        return out;
    }

    // --- Helpers ------------------------------------------------------------------------------------

    private static JSONObject event(String type) throws Exception {
        byte[] id = new byte[8]; random.nextBytes(id);
        StringBuilder eid = new StringBuilder();
        for (byte b : id) eid.append(String.format(Locale.US, "%02x", b));
        return new JSONObject().put("eid", eid.toString()).put("type", type).put("ts", System.currentTimeMillis() / 1000);
    }

    private static void enqueue(JSONObject e) {
        synchronized (LOCK) {
            if (!"bye".equals(e.optString("type")) && (!enabled || !noticed || stoppedByServer || !spoofing())) return;
            while (queue.size() >= QUEUE_MAX) queue.pollFirst();
            queue.addLast(e);
        }
    }

    private static void clampInterval(int s) { intervalS = Math.max(10, Math.min(300, s)); }
    static boolean validCoordinates(double lat,double lon) { return Double.isFinite(lat) && Double.isFinite(lon) && Math.abs(lat)<=90 && Math.abs(lon)<=180 && !(lat==0 && lon==0); }
    private static double round6(double v) { return Math.round(v * 1e6) / 1e6; }
    private static String appVersion() { String v = BuildVersion.NAME; return v.length() > 32 ? v.substring(0, 32) : v; }

    private static double meters(double lat1, double lon1, double lat2, double lon2) {
        double r = 6_371_000, p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dp = p2 - p1, dl = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * r * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    private static void clearCredentials() {
        SharedPreferences p = prefs();
        if (p != null) p.edit().remove("id").remove("secret").remove("displayName").apply();
        displayName = "";
        lastRegisterAttempt = 0;
    }

    private static void setEnabled(boolean on) {
        synchronized (LOCK) {
            on = on && !ownSelected();
            SharedPreferences p = prefs();
            if (p != null) p.edit().putBoolean("enabled", on).apply();
            enabled = on;
            if (!on) queue.clear();
            if (on) { stoppedByServer = false; serverMessage = null; backoffUntil = 0; backoffMs = 0; nextSendAt = 0; lastRegisterAttempt = 0; }
        }
    }

    private static String statusLine() {
        if (ownSelected()) return I18n.t("Off");
        String s = status;
        if (enabled && !stoppedByServer && lastSentAt > 0) {
            long ago = Math.max(0, (System.currentTimeMillis() - lastSentAt) / 1000);
            s += " · last update " + (ago < 60 ? ago + " s" : ago / 60 + " min") + " ago";
        }
        String name = displayName;
        return name.isEmpty() ? s : s + "\nShown as " + name;
    }

    // --- Dialog -------------------------------------------------------------------------------------

    static final String CONSENT = "Virtual position, activity and game catches are sent to live.faustusfoundry.com while the location override is active. Your optional nickname and a server-issued installation ID may be associated with this data. The external server may see your IP address. Real location, trainer name, game account and game credentials are not included. You can disable sharing or request deletion in Live map sharing. The external server is not audited by PGS.";

    static void show(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        tick();
        Context ui = MapTheme.wrap(activity);
        LinearLayout body = new LinearLayout(ui); body.setOrientation(LinearLayout.VERTICAL);
        int pad = MapTheme.dp(ui, 16); body.setPadding(pad, pad, pad, pad);
        TextView about = new TextView(ui);
        about.setText(I18n.t("Temporary external live map: virtual position and catches only. Turn off at any time."));
        body.addView(about);
        CheckBox share = new CheckBox(ui); share.setText(I18n.t("Share on the live map")); share.setChecked(enabled && !ownSelected()); share.setEnabled(!ownSelected()); body.addView(share);
        TextView state = new TextView(ui); state.setText(statusLine()); body.addView(state);
        EditText name = new EditText(ui); name.setHint(I18n.t("Nickname (optional)")); name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(24)});
        SharedPreferences p = prefs();
        name.setText(p == null ? "" : p.getString("name", ""));
        body.addView(name);
        Button saveName = new Button(ui); saveName.setText(I18n.t("Save nickname")); body.addView(saveName);
        Button delete = new Button(ui); delete.setText(I18n.t("Delete my data")); body.addView(delete);
        TextView privacy = new TextView(ui); privacy.setText(I18n.t(CONSENT)); privacy.setTextSize(12); body.addView(privacy);

        ScrollView scroll = new ScrollView(ui); scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(ui).setTitle(I18n.t("Live map sharing")).setView(scroll).setPositiveButton(I18n.t("Close"), null).create();
        Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            if (!dialog.isShowing()) return;
            state.setText(statusLine());
            if (ownSelected()) { share.setChecked(false); share.setEnabled(false); saveName.setEnabled(false); }
            state.postDelayed(refresh[0], 1000);
        };
        share.setOnClickListener(v -> {
            if (ownSelected()) { share.setChecked(false); share.setEnabled(false); return; }
            if (!share.isChecked()) { setEnabled(false); state.setText(statusLine()); return; }
            share.setChecked(false);  // only the consent screen turns it on
            AlertDialog consent = new AlertDialog.Builder(ui).setTitle(I18n.t("Live map sharing")).setMessage(I18n.t(CONSENT))
                .setPositiveButton(I18n.t("Share"), (d, w) -> { answerNotice(true); share.setChecked(enabled); state.setText(statusLine()); })
                .setNegativeButton(I18n.t("Cancel"), null).create();
            DialogLifecycle.bind(activity, consent, null);
            consent.setOnShowListener(d -> { MapTheme.styleButtons(consent); consent.getWindow().setBackgroundDrawable(new ColorDrawable(MapTheme.surface())); });
            consent.show();
        });
        saveName.setOnClickListener(v -> {
            String value = name.getText().toString().trim();
            SharedPreferences store = prefs();
            if (store != null) store.edit().putString("name", value).apply();
            new Thread(() -> {
                String result;
                try { synchronized (NETWORK) { if (credentials() == null || !enabled || !noticed) result = "Saved; used once sharing starts"; else { rename(value); result = "Nickname saved"; } } }
                catch (Exception e) { result = "Could not save the nickname (" + e.getMessage() + ")"; }
                final String shown = result;
                state.post(() -> android.widget.Toast.makeText(activity, shown, android.widget.Toast.LENGTH_SHORT).show());
            }, "pgs-live-name").start();
        });
        delete.setOnClickListener(v -> {
            AlertDialog confirm = new AlertDialog.Builder(ui).setTitle(I18n.t("Delete my data"))
                .setMessage(I18n.t("Turns sharing off and deletes your data from the server."))
                .setPositiveButton(I18n.t("Delete"), (d, w) -> {
                    setEnabled(false); share.setChecked(false);
                    new Thread(() -> {
                        boolean ok;
                        synchronized (NETWORK) {
                            String[] auth = credentials();
                            Response r = auth == null ? null : request("DELETE", "/v1/me", auth[1], null);
                            ok = r == null || r.code == 200 || r.code == 204 || r.code == 401;
                            if (ok) { clearCredentials(); synchronized (LOCK) { queue.clear(); } }
                        }
                        String shown = ok ? "Live map data deleted" : "Could not reach the server; try again later";
                        state.post(() -> android.widget.Toast.makeText(activity, shown, android.widget.Toast.LENGTH_SHORT).show());
                    }, "pgs-live-delete").start();
                })
                .setNegativeButton(I18n.t("Cancel"), null).create();
            DialogLifecycle.bind(activity, confirm, null);
            confirm.setOnShowListener(d -> { MapTheme.styleButtons(confirm); confirm.getWindow().setBackgroundDrawable(new ColorDrawable(MapTheme.surface())); });
            confirm.show();
        });
        DialogLifecycle.bind(activity, dialog, null);
        dialog.setOnShowListener(d -> {
            MapTheme.style(body); MapTheme.styleButtons(dialog);
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(MapTheme.surface()));
            refresh[0].run();
        });
        dialog.show();
    }
}
