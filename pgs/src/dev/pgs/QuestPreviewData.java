package dev.pgs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure model behind the research-card preview (PGS #525 / issue #124).
 *
 * <p>Native reads the game's own quest list and publishes one frame:
 * {@code {"v":2,"session":string,"at":number,"rows":[...],"truncated":bool}} where every row is a whole JSON object produced by
 * {@code quest_preview_policy.h}. This class turns that frame into the labels a research card shows,
 * and holds the manual Limbo selection. It has no Android or {@code org.json} import so the policy can
 * be exercised on a plain JVM; the caller parses the frame into rows first.
 *
 * <p>Rules enforced here, not left to the UI:
 * <ul>
 *   <li>a card is only revealed when the row says the species was read for that quest instance
 *       ({@code state == 1} and {@code 1 <= species <= 1025}); every other row keeps the game's
 *       question mark (an ambiguous or unreadable list is never shown as "no reward");</li>
 *   <li>form, gender, shiny, IVs and CP are separate and only printed when the value is present and in
 *       range. Nothing is derived from the task template;</li>
 *   <li>rows are keyed by the quest's own id, so two identical tasks are two labels, and a quest with
 *       several encounter rewards carries one row per reward slot;</li>
 *   <li>the preview holds data only for the account and session it came from: {@link #reset()} must be
 *       called on an account switch, logout, host close or preference reload, and every frame is
 *       stamped with the account it belongs to.</li>
 * </ul>
 */
public final class QuestPreviewData {
    /** Highest base-species sprite the app bundles ({@code pgs/feed-icons/pokemon}). */
    public static final int MAX_SPECIES = 1025;
    public static final int MAX_ROWS = 96;
    public static final int MAX_FRAME = 16384;
    public static final int MAX_LABELS = 160;
    /**
     * Freshness of a published frame: one native scan interval (3 s) plus its transport hop. The frame
     * carries its own publish clock, so a reader can tell a delayed callback from a fresh one.
     */
    public static final long FRESH_MS = 6000;
    /** Entries in the frame's quest and accumulated-encounter groups, matching the native bounds. */
    public static final int MAX_QUEST_ROWS = 64, MAX_LIMBO_ROWS = 32;

    public static final int STATE_NO_ENCOUNTER = 0, STATE_SPECIES = 1, STATE_UNKNOWN = 2;

    /** One parsed frame row. Values are copied as sent; nothing is guessed. */
    public static final class Row {
        public final String key, task, name, limboId;
        public final boolean limbo, ready, fieldResearch, truncated;
        public final int slot, species, form, gender, shiny, cp;
        public final int[] ivs;  // null unless all three were present and in range

        Row(String key, String task, String name, String limboId, boolean limbo, boolean ready,
            boolean fieldResearch, boolean truncated, int slot, int species, int form, int gender,
            int shiny, int cp, int[] ivs) {
            this.key = key; this.task = task; this.name = name; this.limboId = limboId;
            this.limbo = limbo; this.ready = ready; this.fieldResearch = fieldResearch;
            this.truncated = truncated; this.slot = slot; this.species = species; this.form = form;
            this.gender = gender; this.shiny = shiny; this.cp = cp; this.ivs = ivs;
        }
    }

    /**
     * The parsed frame a caller hands in. {@code account} is the account the frame was read under;
     * {@code at} is {@code SystemClock.elapsedRealtime()} of the publish.
     */
    public static final class Frame {
        public final List<Row> rows;
        public final boolean truncated;
        public final String account;
        public final long at;
        public Frame(List<Row> rows, boolean truncated, String account, long at) {
            this.rows = rows == null ? Collections.<Row>emptyList() : rows;
            this.truncated = truncated;
            this.account = account == null ? "" : account;
            this.at = at;
        }
    }

    private static final class Entry {
        final Row row;
        final long order;  // publish order, so a repeated frame keeps its labels in the same place
        Entry(Row row, long order) { this.row = row; this.order = order; }
    }

    private final Object lock = new Object();
    private final Map<String, Entry> labels = new HashMap<>();   // quest key + slot -> reveal
    private final Map<String, Entry> limbo = new HashMap<>();    // limbo quest id -> entry
    private final List<String> limboOrder = new ArrayList<>();   // as the game listed them
    private final Map<String, Long> questOrder = new HashMap<>();  // quest key -> position in the frame
    private final List<String> selection = new ArrayList<>();    // manual, by id, cleared on reset
    private String account = "", catalogTask = "";
    private long at, order, revision;
    /** A frame whose rows were cut short: the reader must not treat absent quests as "no reward". */
    private boolean truncated;
    /**
     * False until a frame arrived for the current session. An empty preview is "waiting for data", not
     * "your research has no rewards".
     */
    private boolean haveFrame;

    public void setCatalogTask(String taskTemplate) {
        synchronized (lock) { catalogTask = taskTemplate == null ? "" : taskTemplate; }
    }
    public String catalogTask() { synchronized (lock) { return catalogTask; } }
    public boolean waiting() { synchronized (lock) { return !haveFrame; } }
    public boolean truncated() { synchronized (lock) { return truncated; } }
    public String account() { synchronized (lock) { return account; } }
    public long publishedAt() { synchronized (lock) { return at; } }
    public long revision() { synchronized (lock) { return revision; } }
    /** True while the newest frame is still inside {@link #FRESH_MS} of {@code now}. */
    public boolean fresh(long now) { synchronized (lock) { return haveFrame && at != 0 && now >= at && now - at <= FRESH_MS; } }

    /**
     * Drops every label, entry, selection and the account stamp. Called on account switch, logout,
     * host close, dialog close and preference reload: nothing from one account can be shown to another.
     */
    public void reset() {
        synchronized (lock) {
            labels.clear();
            limbo.clear();
            limboOrder.clear();
            questOrder.clear();
            selection.clear();
            account = "";
            at = 0;
            truncated = false;
            haveFrame = false;
            ++revision;
        }
    }

    /**
     * True when a frame belongs to the account currently on screen. An account switch is explicit:
     * {@link #reset()} runs first (logout, swap, host stop) and the new account's first frame is then
     * accepted. A stray frame from the previous account can therefore never overwrite the new one.
     */
    public static boolean sameAccount(String a, String b) {
        return a != null && b != null && !a.isEmpty() && a.equals(b);
    }

    /**
     * Applies one frame. Returns true when something visible changed (so the UI redraws once, not on
     * every identical scan). A frame from another account, one older than the frame already applied, or
     * one whose rows do not fit is dropped without touching what is shown.
     */
    public boolean apply(Frame frame) {
        if (frame == null) return false;
        synchronized (lock) {
            // No identity yet (or none published): the frame is the first of this session.
            if (!account.isEmpty() && !frame.account.isEmpty() && !sameAccount(frame.account, account)) return false;
            if (frame.at < at || frame.account.isEmpty() || frame.at <= 0) return false;  // delayed callback from an older scan
            final boolean changed = !haveFrame || !(frame.truncated == truncated) || rowsChanged(frame);
            labels.clear();
            limbo.clear();
            limboOrder.clear();
            questOrder.clear();
            long placed = 0;
            for (Row row : frame.rows) {
                if (row == null) continue;
                if (row.limbo) {
                    if (!row.limboId.isEmpty() && limbo.size() < MAX_LIMBO_ROWS && limbo.put(row.limboId, new Entry(row, placed)) == null)
                        limboOrder.add(row.limboId);
                } else {
                    final String key = questKey(row.key, row.slot);
                    if (labels.size() < MAX_LABELS) labels.put(key, new Entry(row, placed));
                    if (!questOrder.containsKey(row.key)) questOrder.put(row.key, placed);
                }
                ++placed;
            }
            // A selection that the game no longer lists is dropped, so a stale id is never acted on.
            selection.retainAll(limbo.keySet());
            account = frame.account.isEmpty() ? account : frame.account;
            at = frame.at;
            truncated = frame.truncated;
            haveFrame = true;
            order = placed;
            if (changed) ++revision;
            return changed;
        }
    }

    private boolean rowsChanged(Frame frame) {
        final int expected = countQuest(frame) + countLimbo(frame);
        if (expected != labels.size() + limbo.size() || frame.truncated != truncated) return true;
        long placed = 0;
        for (Row row : frame.rows) {
            if (row == null) continue;
            Entry prior = row.limbo ? limbo.get(row.limboId) : labels.get(questKey(row.key,row.slot));
            if (row.limbo && row.limboId.isEmpty()) { ++placed; continue; }
            if (prior == null || prior.order != placed || !sameRow(prior.row,row)) return true;
            ++placed;
        }
        return false;
    }
    private static boolean sameRow(Row a,Row b) {
        return a.key.equals(b.key) && a.task.equals(b.task) && a.name.equals(b.name) && a.limboId.equals(b.limboId)
            && a.limbo==b.limbo && a.ready==b.ready && a.fieldResearch==b.fieldResearch && a.truncated==b.truncated
            && a.slot==b.slot && a.species==b.species && a.form==b.form && a.gender==b.gender
            && a.shiny==b.shiny && a.cp==b.cp && java.util.Arrays.equals(a.ivs,b.ivs);
    }
    private static int countQuest(Frame f) {
        int n = 0;
        for (Row r : f.rows) if (r != null && !r.limbo) ++n;
        return n;
    }
    private static int countLimbo(Frame f) {
        int n = 0;
        for (Row r : f.rows) if (r != null && r.limbo && !r.limboId.isEmpty()) ++n;
        return n;
    }
    static String questKey(String key, int slot) { return (key == null ? "" : key) + "#" + slot; }

    /** The reveal for one quest reward slot, or null when the card keeps the game's question mark. */
    public Row reveal(String questKey, int slot) {
        synchronized (lock) {
            Entry e = labels.get(questKey(questKey, slot));
            if (e == null || !revealed(e.row)) return null;
            return e.row;
        }
    }
    /** The first revealed slot of a quest, for the card's single icon area. */
    public Row reveal(String questKey) {
        synchronized (lock) {
            if (questKey == null) return null;
            for (int slot = 0; slot <= 16; ++slot) {
                Row r = reveal(questKey, slot);
                if (r != null) return r;
            }
            return null;
        }
    }

    /** A row is revealed only when the native side read that instance's species. */
    public static boolean revealed(Row row) {
        return row != null && !row.limbo && row.species >= 1 && row.species <= MAX_SPECIES && row.name != null
            && (row.slot >= 1 || row.slot == 0);
    }

    /** Rows for one quest, revealed or not (the dialog's list; the card only uses {@link #revealed}). */
    public List<Row> rowsFor(String questKey) {
        synchronized (lock) {
            List<Row> out = new ArrayList<>();
            if (questKey == null) return out;
            for (int slot = 0; slot <= 16; ++slot) {
                Entry e = labels.get(questKey(questKey, slot));
                if (e != null) out.add(e.row);
            }
            return out;
        }
    }

    /**
     * Every quest the last frame listed, in the order the game listed them: revealed ones and those that
     * keep the question mark. The dialog shows both, so an unknown card is still visible as a card.
     */
    public List<String> questKeys() {
        synchronized (lock) {
            List<String> out = new ArrayList<>(questOrder.keySet());
            Collections.sort(out, new java.util.Comparator<String>() {
                public int compare(String a, String b) {
                    long la = questOrder.get(a) == null ? Long.MAX_VALUE : questOrder.get(a);
                    long lb = questOrder.get(b) == null ? Long.MAX_VALUE : questOrder.get(b);
                    return la < lb ? -1 : la > lb ? 1 : a.compareTo(b);
                }
            });
            return out;
        }
    }

    /** The first stored row for this quest, revealed or not; null when the frame has none. */
    public Row firstRow(String questKey) {
        synchronized (lock) {
            for (int slot = 0; slot <= 16; ++slot) {
                Entry e = labels.get(questKey(questKey, slot));
                if (e != null) return e.row;
            }
            return null;
        }
    }

    /**
     * Why the last native scan produced what it produced. Pure counters: no quest id, species or task
     * text ever reaches this, so it can be shown without exposing anything about the account.
     */
    public static final class Diagnostics {
        public final int scans, failed, quests, field, encounter, named, unknown, rows, limbo;
        public final String reason;

        public Diagnostics(int scans, int failed, int quests, int field, int encounter, int named, int unknown,
                           int rows, int limbo, String reason) {
            this.scans = Math.max(0, scans);
            this.failed = Math.max(0, failed);
            this.quests = Math.max(0, quests);
            this.field = Math.max(0, field);
            this.encounter = Math.max(0, encounter);
            this.named = Math.max(0, named);
            this.unknown = Math.max(0, unknown);
            this.rows = Math.max(0, rows);
            this.limbo = Math.max(0, limbo);
            this.reason = reason == null ? "" : reason;
        }

        /** A single line the settings panel can show; empty when nothing was scanned yet. */
        public String text() {
            if (scans <= 0) return "";
            StringBuilder out = new StringBuilder();
            out.append(scans).append(" scans · ").append(quests).append(" quests · ")
               .append(field).append(" field · ").append(encounter).append(" rewards · ")
               .append(named).append(" identified · ").append(unknown).append(" unknown · ")
               .append(rows).append(" rows · ").append(limbo).append(" limbo");
            if (failed > 0) out.append(" · ").append(failed).append(" failed");
            if (!reason.isEmpty()) out.append(" · ").append(reason);
            return out.toString();
        }
    }

    /** The name to print for a revealed row or an accumulated entry: the game's, else the dex number. */
    public static String displayName(Row row) {
        if (row == null || row.species < 1) return "";
        return row.name == null || row.name.isEmpty() ? "#" + row.species : row.name;
    }

    /** The accumulated ("limbo") encounters, in the order the game listed them. */
    public List<Row> accumulated() {
        synchronized (lock) {
            List<Row> out = new ArrayList<>();
            for (String id : limboOrder) {
                Entry e = limbo.get(id);
                if (e != null) out.add(e.row);
            }
            return out;
        }
    }

    /** Manual tick of one accumulated encounter, by its own id; false when the game no longer lists it. */
    public boolean select(String limboId, boolean on) {
        synchronized (lock) {
            if (limboId == null || !limbo.containsKey(limboId)) return false;
            if (on) {
                if (!selection.contains(limboId)) selection.add(limboId);
            } else {
                selection.remove(limboId);
            }
            return true;
        }
    }
    public boolean selected(String limboId) { synchronized (lock) { return selection.contains(limboId); } }
    public List<String> selection() { synchronized (lock) { return new ArrayList<>(selection); } }
    public boolean fieldResearch(String limboId) {
        synchronized (lock) {
            Entry e = limbo.get(limboId);
            return e != null && e.row.fieldResearch;
        }
    }

    /**
     * The card label: the game's own name when it answered, else {@code #dex}; then only the extra
     * values that are actually present. Gender uses the game's 1/2/3 mapping and shiny is only shown
     * when the value is exactly 1 (0 means "confirmed not shiny", which is not a claim worth printing).
     */
    public static String label(Row row) {
        if (!revealed(row)) return "";
        StringBuilder out = new StringBuilder(displayName(row));
        if (row.gender == 1) out.append(" \u2642");
        else if (row.gender == 2) out.append(" \u2640");
        else if (row.gender == 3) out.append(" \u26b2");
        if (row.shiny == 1) out.append(" \u2726");
        if (row.ivs != null && row.ivs.length == 3) {
            int total = row.ivs[0] + row.ivs[1] + row.ivs[2];
            out.append("  ").append((total * 200 + 45) / 90).append('%')
               .append(' ').append(row.ivs[0]).append('/').append(row.ivs[1]).append('/').append(row.ivs[2]);
        }
        if (row.cp > 0) out.append("  CP ").append(row.cp);
        return out.toString();
    }

    // ---- frame parsing (expects an already parsed JSON object; no org.json here) -------------------
    /**
     * Reads one row from the values a JSON parser returned. {@code read} is the caller's accessor so
     * this file stays free of {@code org.json}; it must return the raw value or null when absent.
     */
    public interface Values {
        Object get(String name);
    }

    public static Row row(Values values, boolean frameTruncated) {
        if (values == null) return null;
        String kind = text(values.get("k"));
        boolean limbo = "limbo".equals(kind);
        if (!limbo && !"quest".equals(kind)) return null;
        if (limbo) {
            String id = text(values.get("id")); if (id.length() > 160) return null;
            int species = number(values.get("species"), -1);
            if (species < 0 || species > MAX_SPECIES) species = 0;
            return new Row("", "", bounded(text(values.get("n")), 96), id, true, false,
                bool(values.get("field")), frameTruncated, 0, species, 0, 0, -1, -1, null);
        }
        String key = text(values.get("id")); if (key.length() > 192) return null;
        if (key.isEmpty()) return null;  // a card needs its instance identity to be placed correctly
        int slot = number(values.get("slot"), -1);
        if (slot < 0 || slot > 16) return null;
        int state = number(values.get("state"), STATE_UNKNOWN);
        int species = number(values.get("species"), 0);
        if (state != STATE_SPECIES || species < 1 || species > MAX_SPECIES) species = 0;
        int form = number(values.get("form"), 0);
        int gender = number(values.get("gender"), 0);
        if (gender < 0 || gender > 3) gender = 0;
        int shiny = number(values.get("shiny"), -1);
        if (shiny != 0 && shiny != 1) shiny = -1;
        int cp = number(values.get("cp"), -1);
        if (cp <= 0 || cp > 20000) cp = -1;
        int[] ivs = ivs(values.get("ivs"));
        if (species == 0) { form = 0; gender = 0; shiny = -1; cp = -1; ivs = null; }  // no partial reveal
        return new Row(key, bounded(text(values.get("d")), 200), bounded(text(values.get("n")), 96), "",
            false, bool(values.get("ready")), true, frameTruncated, slot, species, form, gender, shiny, cp, ivs);
    }

    static int[] ivs(Object value) {
        if (!(value instanceof List)) return null;
        List<?> list = (List<?>) value;
        if (list.size() != 3) return null;
        int[] out = new int[3];
        for (int i = 0; i < 3; ++i) {
            if (!(list.get(i) instanceof Number)) return null;
            int v = ((Number) list.get(i)).intValue();
            if (v < 0 || v > 15) return null;
            out[i] = v;
        }
        return out;
    }
    static String text(Object value) { return value instanceof String ? (String) value : ""; }
    static String bounded(String value, int max) { return value.length() <= max ? value : value.substring(0, max); }
    static boolean bool(Object value) { return value instanceof Boolean && (Boolean) value; }
    static int number(Object value, int fallback) { return value instanceof Number ? ((Number) value).intValue() : fallback; }

    /**
     * Frame bounds shared with the native writer: more rows, a longer payload or a row for an unknown
     * kind is refused whole rather than half applied.
     */
    // Compare an opaque producer session and its boot-relative scan time, not the arrival clock.
    public static boolean acceptsFrame(String expected, String source, long produced, long previous, long now) {
        return expected != null && !expected.isEmpty() && expected.equals(source)
            && produced > previous && produced > 0 && produced <= now && now-produced <= FRESH_MS;
    }
    public static boolean fitsFrame(int bytes, int questRows, int limboRows) {
        return bytes >= 0 && bytes <= MAX_FRAME && questRows >= 0 && questRows <= MAX_QUEST_ROWS
            && limboRows >= 0 && limboRows <= MAX_LIMBO_ROWS && questRows + limboRows <= MAX_ROWS;
    }
}
