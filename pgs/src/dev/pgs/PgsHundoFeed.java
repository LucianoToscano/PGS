package dev.pgs;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

final class PgsHundoFeed {
    private static final String URL = "https://pgs-hundo-feed.lucianotoscano.workers.dev/hundos.json";
    static final long POLL_MS = 60_000L;
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private static Snapshot cached;
    private static long receivedAt;

    static final class Encounter {
        final String id;
        final int dex, cp, level;
        final double lat, lon;
        final long expiresAt;
        final boolean spot;

        Encounter(String id, int dex, double lat, double lon, long expiresAt, int cp, int level, boolean spot) {
            this.id = id;
            this.dex = dex;
            this.lat = lat;
            this.lon = lon;
            this.expiresAt = expiresAt;
            this.cp = cp;
            this.level = level;
            this.spot = spot;
        }
    }

    static final class Snapshot {
        final long fetchedAt;
        final List<Encounter> encounters;

        Snapshot(long fetchedAt, List<Encounter> encounters) {
            this.fetchedAt = fetchedAt;
            this.encounters = Collections.unmodifiableList(encounters);
        }
    }

    private PgsHundoFeed() {}

    // Called on background threads. A single recent snapshot serves the list and the Sniper.
    static synchronized Snapshot read() throws Exception {
        long now = android.os.SystemClock.elapsedRealtime();
        if (cached != null && now - receivedAt < POLL_MS - 5_000L) return cached;
        HttpURLConnection http = (HttpURLConnection) new URL(URL).openConnection();
        http.setInstanceFollowRedirects(false);
        http.setConnectTimeout(15_000);
        http.setReadTimeout(20_000);
        http.setRequestProperty("Accept", "application/json");
        http.setRequestProperty("User-Agent", "PGS-HundoFeed");
        try {
            if (http.getResponseCode() != 200) throw new IOException("HTTP " + http.getResponseCode());
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream in = http.getInputStream()) {
                byte[] buffer = new byte[16384];
                for (int n; (n = in.read(buffer)) != -1;) {
                    if (bytes.size() + n > MAX_BYTES) throw new IOException("Hundo feed too large");
                    bytes.write(buffer, 0, n);
                }
            }
            cached = parse(new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8)), System.currentTimeMillis());
            receivedAt = android.os.SystemClock.elapsedRealtime();
            return cached;
        } finally {
            http.disconnect();
        }
    }

    static Snapshot parse(JSONObject root, long now) throws IOException {
        JSONArray hundos = root.optJSONArray("hundos");
        if (root.optInt("v") != 1 || hundos == null || !"exact".equals(root.optString("coordinate_precision", "exact"))) {
            throw new IOException("Unsupported Hundo feed");
        }
        List<Encounter> encounters = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        append(hundos, false, now, encounters, ids);
        append(root.optJSONArray("spots"), true, now, encounters, ids);
        return new Snapshot(root.optLong("fetched_ms"), encounters);
    }

    private static void append(JSONArray rows, boolean spot, long now, List<Encounter> encounters, Set<String> ids) {
        if (rows == null) return;
        for (int index = 0; index < rows.length(); index++) {
            JSONArray row = rows.optJSONArray(index);
            if (row == null || row.length() < 6) continue;
            String id = row.optString(0, "");
            int dex = row.optInt(1);
            double lat = row.optDouble(3), lon = row.optDouble(4);
            long expiresAt = row.optLong(5);
            if (id.isEmpty() || dex <= 0 || expiresAt <= now || !CooldownState.valid(lat, lon)
                || !ids.add((spot ? "spot:" : "pokemon:") + id)) continue;
            encounters.add(new Encounter(id, dex, lat, lon, expiresAt, row.optInt(6), row.optInt(7), spot));
        }
    }
}
