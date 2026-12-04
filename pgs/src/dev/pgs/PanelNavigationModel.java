package dev.pgs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Candidate view-model: one canonical destination, many entry points, no gameplay actions. */
final class PanelNavigationModel {
    static final class Entry {
        final String key, category;
        final boolean shortcut, overlay;
        Entry(String key, String category, boolean shortcut, boolean overlay) {
            if (key == null || key.trim().isEmpty() || category == null || category.trim().isEmpty())
                throw new IllegalArgumentException("missing destination");
            this.key = key; this.category = category; this.shortcut = shortcut; this.overlay = overlay;
        }
    }
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    void register(Entry entry) {
        if (entry == null || entries.containsKey(entry.key))
            throw new IllegalArgumentException("duplicate destination");
        entries.put(entry.key, entry);
    }
    Entry resolve(String key) { return entries.get(key); }
    List<Entry> settings(String category) {
        ArrayList<Entry> out = new ArrayList<>();
        for (Entry e : entries.values()) if (e.category.equals(category)) out.add(e);
        return Collections.unmodifiableList(out);
    }
    List<Entry> shortcuts(List<String> order) {
        ArrayList<Entry> out = new ArrayList<>();
        if (order != null) for (String key : order) {
            Entry e = resolve(key);
            if (e != null && e.shortcut && !out.contains(e)) out.add(e);
        }
        return Collections.unmodifiableList(out);
    }
    List<Entry> compactOverlays() {
        ArrayList<Entry> out = new ArrayList<>();
        for (Entry e : entries.values()) if (e.overlay) out.add(e);
        return Collections.unmodifiableList(out);
    }
}
