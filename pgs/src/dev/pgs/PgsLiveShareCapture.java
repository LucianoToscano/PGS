package dev.pgs;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Builds a private catch-history event and validates pure-Java LiveShare protocol fields.
 * The caller supplies the observed encounter coordinates, never the handset or avatar coordinates.
 * No preferences, queue or network access.
 * Level and encounter classification adapted from the MIT-licensed upstream LiveShare.java.
 * Upstream copyright and permission notice are preserved in LICENSE and NOTICE.
 */
final class PgsLiveShareCapture {
    private PgsLiveShareCapture() {}

    static final double MAX_ENCOUNTER_DISTANCE_M = 5_000.0;
    static final double TELEPORT_JUMP_M = 1_000.0;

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

    /** Maps active virtual-mode automation and movement states to the 9 LiveShare protocol activity labels. */
    static String activityOf(boolean autoRaid, boolean autoRocket, boolean tour, boolean sniper,
            boolean route, boolean otherAutomation, boolean jumped, boolean walking) {
        if (sniper) return "snipe";
        if (autoRaid) return "auto-raid";
        if (autoRocket) return "rocket";
        if (tour) return "tour";
        if (route) return "route";
        if (otherAutomation) return "other";
        if (jumped) return "teleport";
        return walking ? "walk" : "idle";
    }

    static double round6(double value) {
        return Math.round(value * 1_000_000d) / 1_000_000d;
    }

    static boolean validLatLon(double lat, double lon) {
        return Double.isFinite(lat) && Double.isFinite(lon)
            && Math.abs(lat) <= 90 && Math.abs(lon) <= 180
            && !(round6(lat) == 0 && round6(lon) == 0);
    }

    static double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double r = 6_371_000.0;
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dp = p2 - p1, dl = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2)
            + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * r * Math.asin(Math.min(1.0, Math.sqrt(a)));
    }

    /**
     * Validates an observed MapPokemon spawn coordinate against the active virtual engine point.
     * Never substitutes the virtual avatar coordinate when the encounter location is absent or implausible.
     */
    static double[] verifiedEncounterCoordinates(double encounterLat, double encounterLon,
            double virtualLat, double virtualLon) {
        if (!validLatLon(encounterLat, encounterLon) || !validLatLon(virtualLat, virtualLon)) return null;
        if (distanceMeters(encounterLat, encounterLon, virtualLat, virtualLon) > MAX_ENCOUNTER_DISTANCE_M) return null;
        return new double[]{round6(encounterLat), round6(encounterLon)};
    }

    /** Validates an optional display nickname before sending PATCH /v1/me (empty string resets to server default). */
    static boolean validAlias(String alias) {
        if (alias == null) return false;
        String trimmed = alias.trim();
        return trimmed.isEmpty() || trimmed.matches("^[\\p{L}\\p{N} _.-]{1,24}$");
    }

    static double ivPercent(int attack, int defense, int stamina) {
        if (!validIv(attack) || !validIv(defense) || !validIv(stamina)) return -1.0;
        return Math.round(((attack + defense + stamina) * 1000.0) / 45.0) / 10.0;
    }

    static String formatCatchLine(int dex, String speciesName, boolean shiny, int attack, int defense,
            int stamina, int cp, double level, String kind, boolean located) {
        String label = (speciesName != null && !speciesName.trim().isEmpty())
            ? String.format(Locale.US, "#%03d %s", dex, speciesName.trim())
            : String.format(Locale.US, "#%03d", dex);
        double pct = ivPercent(attack, defense, stamina);
        String ivText = pct >= 0
            ? String.format(Locale.US, "%.1f%% (%d/%d/%d)", pct, attack, defense, stamina)
            : "?";
        String lvText = (Math.floor(level) == level)
            ? String.format(Locale.US, "%.0f", level)
            : String.format(Locale.US, "%.1f", level);
        String safeKind = (kind == null || kind.isEmpty()) ? "other" : kind;
        return label + (shiny ? " ★" : "") + " · IV " + ivText + " · CP " + cp
            + " · Lv " + lvText + " · " + safeKind + (located ? " · pin" : "");
    }

    static Map<String, Object> build(boolean catchesAllowed, boolean positionAllowed, boolean virtualMode,
            String eid, long timestampSeconds, int dex, int form, int costume, boolean shiny,
            int attack, int defense, int stamina, int cp, double multiplier, String kind,
            String encounterClass, double encounterLat, double encounterLon, String encounterId) {
        if (!catchesAllowed || !virtualMode || eid == null || !eid.matches("[a-f0-9]{16}")
                || timestampSeconds <= 0 || dex < 1 || dex > 1025 || form < 0 || form > 65535
                || costume < 0 || costume > 65535 || !validIv(attack) || !validIv(defense)
                || !validIv(stamina) || cp < 10 || cp > 10000 || !Double.isFinite(multiplier)
                || multiplier < CPM[0] - 0.000001 || multiplier > CPM[CPM.length - 1] + 0.000001) return null;
        String observed = kindOfClass(encounterClass);
        if ("research".equals(observed) || "research".equals(kind) || "gbl".equals(kind)) return null;
        if ("encounter".equals(kind) || ("max".equals(kind) && "research".equals(observed))) kind = observed;
        if ("research".equals(kind)) return null;
        if (!Arrays.asList("wild", "raid", "rocket", "max", "incense", "lure", "egg", "photobomb", "other").contains(kind)) kind = "other";
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", "catch");
        event.put("eid", eid);
        event.put("ts", timestampSeconds);
        event.put("dex", dex);
        event.put("form", form);
        event.put("costume", costume);
        event.put("shiny", shiny);
        event.put("iv", Arrays.asList(attack, defense, stamina));
        event.put("cp", cp);
        event.put("level", levelOf(multiplier));
        event.put("kind", kind);
        if (encounterId != null && encounterId.matches("[0-9]{1,20}")) event.put("encounter_id", encounterId);
        if (positionAllowed && validLatLon(encounterLat, encounterLon)) {
            event.put("lat", round6(encounterLat));
            event.put("lon", round6(encounterLon));
        }
        return event;
    }

    /** Encounter origins the client may report: manual encounter screen, Shiny Scanner, VGP+, Shundo Sniper. */
    static boolean validEncounterSource(String source) {
        return "wild".equals(source) || "shiny-scan".equals(source) || "vgp".equals(source) || "shundo".equals(source);
    }

    /**
     * Builds a wild/incense/lure encounter event. Unlike a catch, IVs, CP and level are only
     * known when the game exposed them, so they may be absent (stored as null, never guessed).
     * The encounter_id is the game's encounter id, used to mark this encounter caught when the
     * same spawn is later captured; it is never the event eid.
     */
    static Map<String, Object> buildEncounter(boolean encountersAllowed, boolean positionAllowed, boolean virtualMode,
            String eid, long timestampSeconds, int dex, int form, int costume, boolean shiny,
            Integer attack, Integer defense, Integer stamina, Integer cp, Double multiplier,
            String kind, String source, String encounterId, double encounterLat, double encounterLon) {
        if (!encountersAllowed || !virtualMode || eid == null || !eid.matches("[a-f0-9]{16}")
                || timestampSeconds <= 0 || dex < 1 || dex > 1025 || form < 0 || form > 65535
                || costume < 0 || costume > 65535) return null;
        if (!"wild".equals(kind) && !"incense".equals(kind) && !"lure".equals(kind)) return null;
        if (!validEncounterSource(source)) return null;
        boolean ivKnown = attack != null && defense != null && stamina != null;
        boolean ivAbsent = attack == null && defense == null && stamina == null;
        if (!ivKnown && !ivAbsent) return null;
        if (ivKnown && (!validIv(attack) || !validIv(defense) || !validIv(stamina))) return null;
        if (cp != null && (cp < 10 || cp > 10000)) return null;
        if (multiplier != null && (!Double.isFinite(multiplier)
                || multiplier < CPM[0] - 0.000001 || multiplier > CPM[CPM.length - 1] + 0.000001)) return null;
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", "encounter");
        event.put("eid", eid);
        event.put("ts", timestampSeconds);
        event.put("dex", dex);
        event.put("form", form);
        event.put("costume", costume);
        event.put("shiny", shiny);
        event.put("iv", ivKnown ? Arrays.asList(attack, defense, stamina) : null);
        event.put("cp", cp);
        event.put("level", multiplier == null ? null : levelOf(multiplier));
        event.put("kind", kind);
        event.put("source", source);
        if (encounterId != null && encounterId.matches("[0-9]{1,20}")) event.put("encounter_id", encounterId);
        if (positionAllowed && validLatLon(encounterLat, encounterLon)) {
            event.put("lat", round6(encounterLat));
            event.put("lon", round6(encounterLon));
        }
        return event;
    }

    static String formatEncounterLine(int dex, String speciesName, boolean shiny, int attack, int defense,
            int stamina, int cp, double level, String kind, String source, boolean located, boolean caught) {
        String label = (speciesName != null && !speciesName.trim().isEmpty())
            ? String.format(Locale.US, "#%03d %s", dex, speciesName.trim())
            : String.format(Locale.US, "#%03d", dex);
        double pct = ivPercent(attack, defense, stamina);
        String ivText = pct >= 0
            ? String.format(Locale.US, "%.1f%% (%d/%d/%d)", pct, attack, defense, stamina)
            : "?";
        String lvText = level > 0
            ? " · Lv " + ((Math.floor(level) == level)
                ? String.format(Locale.US, "%.0f", level)
                : String.format(Locale.US, "%.1f", level))
            : "";
        String safeKind = (kind == null || kind.isEmpty()) ? "other" : kind;
        String safeSource = (source == null || source.isEmpty()) ? "other" : source;
        return label + (shiny ? " ★" : "") + " · IV " + ivText + (cp > 0 ? " · CP " + cp : "") + lvText
            + " · " + safeKind + " · " + safeSource + (caught ? " · captured" : "") + (located ? " · pin" : "");
    }

    private static boolean validIv(int value) {
        return value >= 0 && value <= 15;
    }
}
