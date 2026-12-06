package dev.pgs;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The settings search catalogue: pure Java, no Android types, so it runs under the host JVM test
 * suite. The panel registers a view target for each entry; this class owns only the text and the
 * match order.
 *
 * <p>Every entry keeps one pre-normalised haystack (name, description, category, group and
 * synonyms), so a keystroke is a substring scan over a small list rather than a view walk. Matching
 * is case-insensitive and ignores Latin accents ({@code pokemon} finds {@code Pokémon}), while
 * preserving marks that distinguish Thai, Cyrillic and other scripts. Every query word must appear.
 */
final class SettingsSearch {
    static final class Entry {
        final int id;
        final String name, description, category, group;
        final int page;
        private final String normalizedName, normalizedDescription, sourceName, sourceDescription, haystack;

        private Entry(int id, String name, String description, String category, String group, int page) {
            this.id = id; this.name = I18n.t(name);
            this.description = localizedDescription(name, description, group, category);
            this.category = I18n.t(category); this.group = I18n.t(group); this.page = page;
            this.normalizedName = normalize(this.name);
            this.normalizedDescription = normalize(this.description);
            this.sourceName = normalize(name);
            this.sourceDescription = normalize(description);
            this.haystack = this.normalizedName + ' ' + this.normalizedDescription + ' '
                + normalize(this.category) + ' ' + normalize(this.group) + ' '
                + sourceName + ' ' + sourceDescription + ' ' + normalize(category) + ' '
                + normalize(group) + ' ' + normalize(synonyms(name));
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    // Explicit Unicode White_Space set, without JVM-only Pattern flags rejected on Android.
    private static final Pattern SPACES = Pattern.compile("[\\p{Z}\\x{0009}-\\x{000D}\\x{0085}]+");
    private static final Pattern COUNT = Pattern.compile("\\s*\\(\\d+\\)$");

    /** Register canonical English labels; translation affects display/search, never identity or page. */
    int add(String name, String group, String category, int page) {
        int id = entries.size();
        entries.add(new Entry(id, name, describe(name, group, category), category, group, page));
        return id;
    }

    int size() { return entries.size(); }

    /** All matches in display order: exact name, name prefix, name substring, then text matches. */
    List<Entry> find(String query) {
        String wanted = normalize(query);
        if (wanted.isEmpty() || entries.isEmpty()) return Collections.emptyList();
        String[] tokens = wanted.split(" ");
        ArrayList<Entry> hits = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            boolean all = true;
            for (int t = 0; t < tokens.length; t++) {
                if (!entry.haystack.contains(tokens[t])) { all = false; break; }
            }
            if (all) hits.add(entry);
        }
        final String whole = wanted;
        Collections.sort(hits, new Comparator<Entry>() {
            public int compare(Entry a, Entry b) {
                int rank = rank(a, whole) - rank(b, whole);
                if (rank != 0) return rank;
                int length = a.normalizedName.length() - b.normalizedName.length();
                if (length != 0) return length;
                return a.normalizedName.compareTo(b.normalizedName);
            }
        });
        return hits;
    }

    private static int rank(Entry entry, String query) {
        return Math.min(rank(entry.normalizedName, entry.normalizedDescription, query),
            rank(entry.sourceName, entry.sourceDescription, query));
    }

    private static int rank(String name, String description, String query) {
        if (name.equals(query)) return 0;
        if (name.startsWith(query)) return 1;
        if (name.contains(query)) return 2;
        if (description.startsWith(query)) return 3;
        if (description.contains(query)) return 4;
        return 5;
    }

    /** Fold Latin accents only; keep Thai vowels/tones, Cyrillic letters and Unicode shaping marks. */
    static String normalize(String value) {
        if (value == null || value.isEmpty()) return "";
        String lower = value.toLowerCase(Locale.ROOT).trim();
        String decomposed = Normalizer.normalize(lower, Normalizer.Form.NFD);
        StringBuilder folded = new StringBuilder(decomposed.length());
        boolean latinBase = false;
        for (int offset = 0; offset < decomposed.length();) {
            int point = decomposed.codePointAt(offset);
            offset += Character.charCount(point);
            int type = Character.getType(point);
            boolean mark = type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
            if (mark) {
                if (!latinBase) folded.appendCodePoint(point);
            } else {
                latinBase = Character.UnicodeScript.of(point) == Character.UnicodeScript.LATIN;
                folded.appendCodePoint(point);
            }
        }
        // Recompose non-Latin scripts: e.g. й and decomposed и + breve remain the same letter.
        String composed = Normalizer.normalize(folded, Normalizer.Form.NFC);
        return SPACES.matcher(composed).replaceAll(" ").trim();
    }

    /** The setting name without its current value: {@code "Throw rating: Great"} becomes {@code "Throw rating"}. */
    static String cleanName(String raw) {
        if (raw == null) return "";
        String name = SPACES.matcher(raw.trim()).replaceAll(" ").trim();
        int split = name.indexOf(": ");
        if (split > 0) name = name.substring(0, split);
        name = COUNT.matcher(name).replaceAll("");
        String renamed = RENAMES.get(normalize(name));
        return renamed == null ? name : renamed;
    }

    private static String describe(String name, String group, String category) {
        String text = DESCRIPTIONS.get(normalize(name));
        if (text != null) return text;
        if ("quick menu entries".equals(normalize(group))) return "Show " + name + " in the quick menu.";
        if (group != null && !group.isEmpty()) return group + " option.";
        return category;
    }

    private static String localizedDescription(String name, String description, String group, String category) {
        if (DESCRIPTIONS.containsKey(normalize(name))) return I18n.t(description);
        if ("quick menu entries".equals(normalize(group))) {
            return I18n.format("Show %s in the quick menu.", I18n.t(name));
        }
        if (group != null && !group.isEmpty()) return I18n.format("%s option.", I18n.t(group));
        return I18n.t(category);
    }

    private static String synonyms(String name) {
        String value = SYNONYMS.get(normalize(name));
        return value == null ? "" : value;
    }

    private static final HashMap<String, String> DESCRIPTIONS = new HashMap<>();
    private static final HashMap<String, String> RENAMES = new HashMap<>();
    private static final HashMap<String, String> SYNONYMS = new HashMap<>();
    private static void put(HashMap<String, String> map, String key, String value) { map.put(normalize(key), value); }

    static {
        put(RENAMES, "Evolve", "Evolve stages");
        put(RENAMES, "Applies to", "Evolve applies to");
        put(RENAMES, "Selected species", "Evolve species");
        put(RENAMES, "Encounter", "Encounter IV display");
        put(RENAMES, "Pokémon stats screen", "Pokémon stats IV display");
        put(RENAMES, "Pokémon storage list", "Storage list IV display");
        put(RENAMES, "Heal", "Heal timing");
        put(RENAMES, "Heal when", "Heal threshold");
        put(RENAMES, "Items", "Healing items");
        put(RENAMES, "Priority", "Incubator priority");
        put(RENAMES, "VGP+", "VGP+ mode");

        put(DESCRIPTIONS, "Location spoofing", "Use the spoofed location instead of the device GPS.");
        put(DESCRIPTIONS, "Coordinates & speed", "Set the latitude, longitude and walking speed.");
        put(DESCRIPTIONS, "World map", "Pick a destination, walk route or nearby point on the map.");
        put(DESCRIPTIONS, "Show joystick", "Show the on-screen movement joystick.");
        put(DESCRIPTIONS, "Idle walking", "Walk in a circle when the joystick is idle. Speed 0 pauses it.");
        put(DESCRIPTIONS, "Game map tap", "Choose what a single or double tap on the game map does.");
        put(DESCRIPTIONS, "Spawn booster (80 m)", "Load nearby Pokémon sooner. Can cause lag in busy areas.");
        put(DESCRIPTIONS, "Cooldown overlay", "Show the estimated catch cooldown timer on the map.");
        put(DESCRIPTIONS, "Skip teleport confirmation", "Teleport right away without the cooldown dialog.");
        put(DESCRIPTIONS, "Cooldown history", "Review recent cooldown actions and locations.");
        put(DESCRIPTIONS, "Show local time", "Show the wall-clock time at the spoofed coordinates.");
        put(DESCRIPTIONS, "Count encounters", "Count wild encounters for this account in a rolling 24 hours.");
        put(DESCRIPTIONS, "Show the count on the map", "Show the encounter count next to the PGS title.");
        put(DESCRIPTIONS, "Quick catch", "Speed up or skip the catch summary after a throw.");
        put(DESCRIPTIONS, "Faster catch summary", "Speed up or skip the catch summary after a throw.");
        put(DESCRIPTIONS, "Throw rating", "Set the throw quality used for automatic throws.");
        put(DESCRIPTIONS, "Throw variety", "Pick a random throw quality for each throw.");
        put(DESCRIPTIONS, "Always curveball", "Curve every automatic throw.");
        put(DESCRIPTIONS, "Always hit", "Make automatic throws always land.");
        put(DESCRIPTIONS, "AR+ throw bonus", "Apply the AR+ throw bonus to automatic throws.");
        put(DESCRIPTIONS, "Show catch chance", "Show the catch chance during an encounter.");
        put(DESCRIPTIONS, "Catch preview", "Show caught, broke free or fled as soon as the result is known.");
        put(DESCRIPTIONS, "Auto ball", "Pick the cheapest ball that reaches your target catch chance.");
        put(DESCRIPTIONS, "Auto ball target", "Catch chance target used by Auto ball.");
        put(DESCRIPTIONS, "Auto throw", "Throw automatically using your ball, berry and throw settings.");
        put(DESCRIPTIONS, "Catch on map (tap Pokémon)", "Catch a tapped wild, lure or incense Pokémon without opening it.");
        put(DESCRIPTIONS, "Catch berries & overlay", "Use berries automatically and show the berry picker overlay.");
        put(DESCRIPTIONS, "Berry priority", "Choose the berry order for automatic catching.");
        put(DESCRIPTIONS, "Transfer new catches", "Transfer new catches below the IV cutoff after the catch summary.");
        put(DESCRIPTIONS, "Keep IV at or above", "IV cutoff for auto transfer: catches at or above it are kept. Slider or typed value, 0 to 100.");
        put(DESCRIPTIONS, "Custom keep list", "Keep specific species, including all forms, from auto-transfer.");
        put(DESCRIPTIONS, "Keep-all overlay button", "Show a floating Keep All button that holds every catch.");
        put(DESCRIPTIONS, "Keep Great League PvP IVs", "Keep catches that rank well in Great League.");
        put(DESCRIPTIONS, "Keep Ultra League PvP IVs", "Keep catches that rank well in Ultra League.");
        put(DESCRIPTIONS, "Keep Master League PvP IVs", "Keep catches that rank well in Master League.");
        put(DESCRIPTIONS, "Evolve before transferring", "Evolve new catches before applying transfer rules.");
        put(DESCRIPTIONS, "Evolve stages", "Try one or all available evolution stages.");
        put(DESCRIPTIONS, "Evolve applies to", "Apply evolution to selected species only or to every transfer.");
        put(DESCRIPTIONS, "Evolve species", "Choose the species to evolve before transferring.");
        put(DESCRIPTIONS, "Encounter IV display", "Show level, IVs and PvP rank on the catch screen.");
        put(DESCRIPTIONS, "Pokémon stats IV display", "Show IV details on the Pokémon stats screen.");
        put(DESCRIPTIONS, "Storage list IV display", "Show IV details in the Pokémon storage list.");
        put(DESCRIPTIONS, "Mass Evolve", "Evolve many Pokémon in one run.");
        put(DESCRIPTIONS, "Pokémon nickname generator", "Enter the values shown in Pokémon details. Copy the preview to rename manually.");
        put(SYNONYMS, "Pokémon nickname generator", "nickname name generator iv level rank apelido nome");
        put(DESCRIPTIONS, "VGP overlay", "Show the Virtual Go Plus button and status on the map.");
        put(DESCRIPTIONS, "VGP+ mode", "Extended Virtual Go Plus ball, berry and throw control.");
        put(DESCRIPTIONS, "VGP+ auto ball", "Pick a ball by catch chance for VGP+.");
        put(DESCRIPTIONS, "VGP+ auto ball target", "Catch chance target used by VGP+ auto ball.");
        put(DESCRIPTIONS, "Standard ball", "Ball used by VGP+ when auto ball is off.");
        put(DESCRIPTIONS, "Standard berry", "Up to 3 berries in order; VGP+ uses the first one in stock.");
        put(DESCRIPTIONS, "High CP threshold", "Use the premium ball and berry above this CP.");
        put(DESCRIPTIONS, "High level threshold", "Use the premium ball and berry above this level.");
        put(DESCRIPTIONS, "Curveball", "Curve VGP+ throws.");
        put(DESCRIPTIONS, "Catch speed", "How long VGP+ waits before each throw and scan.");
        put(DESCRIPTIONS, "Auto-spin Gym discs", "Spin nearby Gym discs while VGP is running.");
        put(DESCRIPTIONS, "Candy species (Pinap)", "Species that receive Pinap berries.");
        put(DESCRIPTIONS, "Catch only shinies", "Open every Pokémon but throw only at shinies.");
        put(DESCRIPTIONS, "Catch only backgrounds", "Throw only at Pokémon with a location or special background.");
        put(DESCRIPTIONS, "Catch only", "Catch only the selected species.");
        put(DESCRIPTIONS, "Nearby Pokémon", "Let Virtual Go Plus catch nearby Pokémon.");
        put(DESCRIPTIONS, "Nearby PokéStops", "Let Virtual Go Plus spin nearby PokéStops.");
        put(DESCRIPTIONS, "Push notifications", "Notify when Virtual Go Plus acts.");
        put(DESCRIPTIONS, "Stop on cooldown (estimated)", "Pause Virtual Go Plus during the estimated cooldown.");
        put(DESCRIPTIONS, "Quick spin", "Spin PokéStops automatically.");
        put(DESCRIPTIONS, "Auto Lucky Egg", "Use a Lucky Egg whenever none is active.");
        put(DESCRIPTIONS, "Auto Star Piece", "Use a Star Piece whenever none is active.");
        put(DESCRIPTIONS, "Auto-transfer items", "Trim inventory items down to limits you choose.");
        put(DESCRIPTIONS, "Smart battling", "Fill teams with counters and swap to the best counter.");
        put(DESCRIPTIONS, "Smart healing", "Heal and revive automatically between battles.");
        put(DESCRIPTIONS, "Heal timing", "Choose when Smart healing runs.");
        put(DESCRIPTIONS, "Heal threshold", "Choose how much HP missing starts healing.");
        put(DESCRIPTIONS, "Healing items", "Use smart potion choices or heal fully.");
        put(DESCRIPTIONS, "Revive fainted Pokémon", "Revive fainted Pokémon during Smart healing.");
        put(DESCRIPTIONS, "Gym Slotter & Berry Feeder", "Place defenders and feed gyms automatically.");
        put(DESCRIPTIONS, "Battle until defeated", "Repeat a gym battle until the gym is defeated.");
        put(DESCRIPTIONS, "Remote Gym Feeding", "Feed the gyms you defend once with surplus berries.");
        put(DESCRIPTIONS, "Auto-Raid", "Find and complete nearby raids.");
        put(DESCRIPTIONS, "Auto Rocket", "Walk to Team GO Rocket stops, battle and catch the shadow Pokémon.");
        put(DESCRIPTIONS, "Auto Max", "Go to Power Spots, join Max Battles of the chosen tiers, battle and catch the boss.");
        put(DESCRIPTIONS, "Auto quick attack", "Use fast attacks automatically in battles.");
        put(DESCRIPTIONS, "Auto charged attack", "Use charged attacks automatically in battles.");
        put(DESCRIPTIONS, "Auto Max attack", "Use Max attacks automatically in Dynamax battles.");
        put(DESCRIPTIONS, "Auto dodge", "Dodge automatically in battles.");
        put(DESCRIPTIONS, "Auto shield", "Use shields automatically in Team Rocket battles.");
        put(DESCRIPTIONS, "Auto incubate", "Hatch eggs with the unlimited incubator.");
        put(DESCRIPTIONS, "Egg Preview", "Show the Pokémon and IVs each egg will hatch into.");
        put(DESCRIPTIONS, "Incubator priority", "Hatch the shortest or longest distance egg first.");
        put(DESCRIPTIONS, "Auto open gifts", "Open friend gifts automatically.");
        put(DESCRIPTIONS, "Auto send gifts", "Send friend gifts automatically.");
        put(DESCRIPTIONS, "Add an owned sticker", "Add an owned sticker when sending gifts.");
        put(DESCRIPTIONS, "Send & Open Gifts", "Open and send friend gifts in one batch.");
        put(DESCRIPTIONS, "Run the Buddy Emotion Engine", "Build buddy mood with snapshots and petting.");
        put(DESCRIPTIONS, "Open gifts your buddy brings back", "Open gifts returned by your buddy.");
        put(DESCRIPTIONS, "Show EP overlay", "Show the buddy excitement status overlay.");
        put(DESCRIPTIONS, "Feeding priority", "Choose the berry order used by the buddy engine.");
        put(DESCRIPTIONS, "Reserve per berry", "Keep this many of each berry before feeding.");
        put(DESCRIPTIONS, "Shundo Sniper (Experimental)", "Teleport to nearby spawns looking for a shundo.");
        put(DESCRIPTIONS, "Shiny Scanner (Experimental)", "Check nearby wild Pokémon for shinies without catching.");
        put(DESCRIPTIONS, "Daily Incense Session", "Walk a 15-minute incense session at 10.5 km/h.");
        put(DESCRIPTIONS, "Research", "Auto-claim, delete and catch field research.");
        put(DESCRIPTIONS, "Halloween 2026", "Event preferences for Halloween 2026.");
        put(DESCRIPTIONS, "Go Wild November 2026", "Event preferences for GO Wild Area 2026.");
        put(DESCRIPTIONS, "Trainer privacy", "Hide account labels or show a visual alias. Experimental game text masking is not guaranteed for streaming.");
        put(DESCRIPTIONS, "Privacidade do treinador", "Ocultar nomes de contas ou mostrar apelido visual. A ocultação experimental no jogo não garante proteção em lives.");
        put(SYNONYMS, "Trainer privacy", "conceal username hide trainer streamer privacy alias");
        put(SYNONYMS, "Privacidade do treinador", "ocultar esconder nome treinador apelido streamer live privacidade");
        put(DESCRIPTIONS, "Dark theme", "Switch the whole interface between the dark and light palette.");
        put(DESCRIPTIONS, "UI scale", "Resize the joystick and map overlays.");
        put(DESCRIPTIONS, "Lucky Egg on Ultra and Best Friends", "Use a Lucky Egg to double the friendship XP when you reach Ultra or Best Friends.");
        put(DESCRIPTIONS, "Skip cutscenes", "Skip repeatable cutscenes and hatch animations, the daily Stay Aware screen, and the speed and weather warnings.");
        put(DESCRIPTIONS, "Lower resolution", "Draw the map and Pokémon at half resolution.");
        put(DESCRIPTIONS, "Limit to 20 FPS", "Cap the game at 20 frames per second.");
        put(DESCRIPTIONS, "Low graphics quality", "Turn off shadows, fog, reflections and other heavy effects.");
        put(DESCRIPTIONS, "Proximity pocket mode", "Cover the proximity sensor to dim the display. Uncover or tap to restore.");
        put(DESCRIPTIONS, "Accounts", "Switch, add or manage game accounts.");
        put(DESCRIPTIONS, "Export / import settings", "Back up or restore every saved setting.");
        put(DESCRIPTIONS, "Run log / export", "Open the run log and export it as text.");
        put(DESCRIPTIONS, "Live map sharing", "Temporary external live map: virtual position and catches only. Turn off at any time.");
        put(DESCRIPTIONS, "Diagnostics", "Camera and catch or spin capture diagnostics.");

        put(DESCRIPTIONS, "Keep legendary / mythical / Ultra Beasts", "Never auto-transfer legendary, mythical or Ultra Beast Pokémon.");
        put(DESCRIPTIONS, "Keep shiny Pokemon", "Never auto-transfer shiny Pokémon.");
        put(DESCRIPTIONS, "Keep event Pokemon", "Never auto-transfer Pokémon caught during an event.");
        put(DESCRIPTIONS, "Keep background Pokemon", "Never auto-transfer Pokémon with a special background.");
        put(DESCRIPTIONS, "Keep XXS", "Never auto-transfer XXS Pokémon.");
        put(DESCRIPTIONS, "Keep XXL", "Never auto-transfer XXL Pokémon.");
        put(DESCRIPTIONS, "Keep 0% IV (0/0/0)", "Never auto-transfer a 0% IV Pokémon.");
        put(DESCRIPTIONS, "Keep costume Pokemon", "Never auto-transfer costume Pokémon.");
        put(DESCRIPTIONS, "Keep shadow Pokemon", "Never auto-transfer shadow Pokémon.");
        put(DESCRIPTIONS, "Keep Dynamax Pokemon", "Never auto-transfer Dynamax Pokémon.");
        put(DESCRIPTIONS, "Keep Gigantamax Pokemon", "Never auto-transfer Gigantamax Pokémon.");

        put(SYNONYMS, "Location spoofing", "fake gps mock location teleport");
        put(SYNONYMS, "Coordinates & speed", "lat lon latitude longitude kmh walking speed");
        put(SYNONYMS, "World map", "map place search pin route");
        put(SYNONYMS, "Auto Rocket", "team go rocket grunt leader shadow invasion battle");
        put(SYNONYMS, "Auto Max", "max battle dynamax gigantamax power spot powerspot max particles mp station");
        put(SYNONYMS, "Auto ball", "ball pokeball great ultra catch rate");
        put(SYNONYMS, "Auto throw", "throw catch automatic");
        put(SYNONYMS, "Transfer new catches", "transfer iv appraise candy auto");
        put(SYNONYMS, "Keep IV at or above", "iv cutoff threshold percent transfer keep minimum slider");
        put(SYNONYMS, "Custom keep list", "keep species list transfer");
        put(SYNONYMS, "Keep Great League PvP IVs", "pvp rank great league");
        put(SYNONYMS, "Keep Ultra League PvP IVs", "pvp rank ultra league");
        put(SYNONYMS, "Keep Master League PvP IVs", "pvp rank master league");
        put(SYNONYMS, "Encounter IV display", "iv overlay catch screen stats");
        put(SYNONYMS, "Pokémon stats IV display", "iv overlay stats screen");
        put(SYNONYMS, "Storage list IV display", "iv overlay storage list");
        put(SYNONYMS, "VGP overlay", "go plus virtual vgp button");
        put(SYNONYMS, "Quick spin", "pokestop spin stop");
        put(SYNONYMS, "Auto Lucky Egg", "xp boost double xp egg");
        put(SYNONYMS, "Auto Star Piece", "stardust boost dust");
        put(SYNONYMS, "Catch preview", "caught fled broke free result toast");
        put(SYNONYMS, "Smart healing", "heal potion revive");
        put(SYNONYMS, "Auto incubate", "egg incubator hatch");
        put(SYNONYMS, "Egg Preview", "egg hatch species ivs predict ovo ovos previsão chocar");
        put(SYNONYMS, "Send & Open Gifts", "vivillon scatterbug postcard pin unpin medal cartão cartões presente");
        put(SYNONYMS, "Dark theme", "light mode appearance");
        put(SYNONYMS, "UI scale", "size resize scale overlays");
        put(SYNONYMS, "Limit to 20 FPS", "fps frames battery performance");
        put(SYNONYMS, "Lower resolution", "resolution battery performance graphics");
        put(SYNONYMS, "Low graphics quality", "graphics quality battery performance shadows");
        put(SYNONYMS, "Proximity pocket mode", "pocket proximity sensor screen dim blackout battery bolso proximidade tela brilho");
        put(SYNONYMS, "Export / import settings", "backup restore settings");
        put(SYNONYMS, "Run log / export", "log txt diagnostics export");
        put(SYNONYMS, "Live map sharing", "live feed radar compartilhar mapa apelido privacidade");
        put(SYNONYMS, "Shiny Scanner (Experimental)", "shiny scan scanner notification");
        put(SYNONYMS, "Shundo Sniper (Experimental)", "shundo sniper teleport shiny");
    }
}
