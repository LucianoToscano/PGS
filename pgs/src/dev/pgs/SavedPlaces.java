package dev.pgs;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Favorites: a small app-private destination library. Call persistence methods off the UI thread. */
public final class SavedPlaces {
    public static final int LIMIT = 50;
    public static final int NAME_LIMIT = 40;
    private static final int JSON_LIMIT = 64 * 1024;
    static final Object LOCK = new Object();
    private final Context context;
    private final String scope;

    public static final class Entry {
        public final String id, name;
        public final double latitude, longitude;
        public final long createdAtMs;
        public Entry(String name, double latitude, double longitude) {
            this(UUID.randomUUID().toString(), name, latitude, longitude, System.currentTimeMillis());
        }
        private Entry(String id, String name, double latitude, double longitude, long createdAtMs) {
            if (id == null || id.length() == 0 || id.length() > 64) throw new IllegalArgumentException("Invalid favorite ID");
            if (name == null || name.trim().isEmpty() || name.codePoints().allMatch(cp -> Character.isWhitespace(cp) || Character.isSpaceChar(cp) || Character.getType(cp)==Character.FORMAT)) throw new IllegalArgumentException("Enter a name for this place.");
            name = name.trim();
            if (name.length() > NAME_LIMIT) throw new IllegalArgumentException("Names can contain at most 40 characters.");
            for (int i = 0; i < name.length(); i++) if (Character.isISOControl(name.charAt(i))) throw new IllegalArgumentException("Use a name without line breaks or control characters.");
            if (!Double.isFinite(latitude) || !Double.isFinite(longitude) || latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180)
                throw new IllegalArgumentException("Coordinates are outside the valid range.");
            this.id = id; this.name = name; this.latitude = latitude; this.longitude = longitude; this.createdAtMs=Math.max(0,createdAtMs);
        }
    }
    public static final class Snapshot {
        public final List<Entry> entries;
        public final boolean damaged;
        Snapshot(List<Entry> entries, boolean damaged) { this.entries = Collections.unmodifiableList(entries); this.damaged = damaged; }
    }

    public SavedPlaces(Context context) { this(context,false); }
    /** Separate local event bookmarks; never overwrite or migrate the user's favorites. */
    SavedPlaces(Context context,boolean eventBookmarks) {
        this.context = context.getApplicationContext();
        scope = eventBookmarks ? "pgs-local-events-v1" : "pgs-saved-places-v1";
    }

    public Snapshot read() { synchronized (LOCK) {
        List<Entry> entries = new ArrayList<>();
        boolean damaged = false;
        try {
            String raw = AccountProfiles.preferences(context, scope).getString("places", "[]");
            if (raw == null || raw.length() > JSON_LIMIT) return new Snapshot(entries, true);
            JSONArray array = new JSONArray(raw);
            Set<String> names = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER), ids = new HashSet<>();
            if (array.length() > LIMIT) damaged = true;
            // Inspect at most50 records even when a corrupt document advertises a larger collection.
            for (int i = 0; i < Math.min(array.length(), LIMIT); i++) {
                try {
                    JSONObject object = array.getJSONObject(i);
                    Object id=object.get("id"), name=object.get("name");
                    if(!(id instanceof String)||!(name instanceof String))throw new IllegalArgumentException("Invalid favorite fields");
                    long createdAtMs=0;
                    if(object.has("createdAtMs")) {
                        Object time=object.get("createdAtMs");
                        if(!(time instanceof Number))throw new IllegalArgumentException("Invalid favorite date");
                        double stamp=((Number)time).doubleValue();
                        if(!Double.isFinite(stamp)||stamp<0||stamp>253402300799999L||stamp!=Math.rint(stamp))throw new IllegalArgumentException("Invalid favorite date");
                        createdAtMs=(long)stamp;
                    }
                    Entry entry = new Entry((String)id, (String)name, object.getDouble("latitude"), object.getDouble("longitude"), createdAtMs);
                    String normalized = nameKey(entry.name);
                    if (ids.contains(entry.id) || names.contains(normalized)) { damaged = true; continue; }
                    ids.add(entry.id); names.add(normalized); entries.add(entry);
                } catch (JSONException | IllegalArgumentException e) { damaged = true; }
            }
        } catch (JSONException | ClassCastException e) { damaged = true; }
        return new Snapshot(entries, damaged);
    } }

    public void add(Entry entry) throws IOException { synchronized (LOCK) {
        List<Entry> entries = new ArrayList<>(read().entries);
        if (entries.size() >= LIMIT) throw new IllegalArgumentException("You have 50 favorites. Delete one before adding another.");
        for (Entry existing : entries) if (existing.id.equals(entry.id)||nameKey(existing.name).equalsIgnoreCase(nameKey(entry.name))) throw new IllegalArgumentException("A place with this name already exists. Choose another name.");
        entries.add(entry);
        write(entries);
    } }

    public boolean remove(String id) throws IOException { synchronized (LOCK) {
        Snapshot snapshot=read();
        if(snapshot.damaged)throw new IOException("Favorites could not be read.");
        List<Entry> entries = new ArrayList<>(snapshot.entries);
        boolean removed = false;
        for (int i = entries.size() - 1; i >= 0; i--) if (entries.get(i).id.equals(id)) { entries.remove(i); removed = true; }
        if (removed) write(entries);
        return removed;
    } }

    /** Renames a place, keeping its position in the list; false when it no longer exists. */
    public boolean rename(String id, String name) throws IOException { synchronized (LOCK) {
        Snapshot snapshot=read();
        if(snapshot.damaged)throw new IOException("Favorites could not be read.");
        List<Entry> entries = new ArrayList<>(snapshot.entries);
        for (int i = 0; i < entries.size(); i++) {
            Entry old = entries.get(i);
            if (!old.id.equals(id)) continue;
            Entry renamed = new Entry(old.id, name, old.latitude, old.longitude, old.createdAtMs);
            for (Entry other : entries)
                if (!other.id.equals(id) && nameKey(other.name).equalsIgnoreCase(nameKey(renamed.name)))
                    throw new IllegalArgumentException("A place with this name already exists. Choose another name.");
            entries.set(i, renamed);
            write(entries);
            return true;
        }
        return false;
    } }

    static String nameKey(String name) {
        return java.text.Normalizer.normalize(name.trim(), java.text.Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    private void write(List<Entry> entries) throws IOException {
        JSONArray array = new JSONArray();
        try {
            for (Entry entry : entries) {
                JSONObject object = new JSONObject();
                object.put("id", entry.id); object.put("name", entry.name); object.put("latitude", entry.latitude); object.put("longitude", entry.longitude); object.put("createdAtMs",entry.createdAtMs);
                array.put(object);
            }
        } catch (JSONException e) { throw new IOException("Could not encode favorites.", e); }
        String encoded = array.toString();
        if (encoded.length() > JSON_LIMIT) throw new IOException("Favorites exceed the storage limit.");
        SharedPreferences preferences = AccountProfiles.preferences(context, scope);
        SharedPreferences.Editor editor = preferences.edit();
        // Preserve one bounded copy of a damaged document before replacing it with salvaged valid entries.
        if (read().damaged) {
            try {
                String raw = preferences.getString("places", "[]");
                if (raw == null || raw.length() > JSON_LIMIT) throw new IOException("Favorites could not be read.");
                String earlier=preferences.getString("recovered-from",null);
                if(earlier!=null&&!earlier.equals(raw))throw new IOException("Favorites could not be read.");
                editor.putString("recovered-from", raw);
            } catch (ClassCastException invalidType) { throw new IOException("Favorites could not be read.",invalidType); }
        }
        if (!editor.putString("places", encoded).commit()) throw new IOException("Could not save places to device storage. Please retry.");
    }
}
