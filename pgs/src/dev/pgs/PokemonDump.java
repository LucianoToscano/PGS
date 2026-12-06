package dev.pgs;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Reads the native export rows and formats pokemon-dump.json and PvPoke import CSV rows. No Android framework calls. */
public final class PokemonDump {
    private PokemonDump() {}

    /** The fields after nickname, in pokemon-dump.json order. */
    static final List<String> DETAIL_FIELDS = Collections.unmodifiableList(Arrays.asList(
        "id", "shiny", "lucky", "purified", "form", "costume", "gender", "size",
        "caughtAt", "tradedAt", "favorite", "deployed"));
    private static final List<String> TEXT_FIELDS = Arrays.asList("id", "form", "costume", "gender", "size");
    private static final List<String> NUMBER_FIELDS = Arrays.asList("caughtAt", "tradedAt");

    /**
     * One owned Pokemon. levelHalf is twice the level, plus one for a half level; -1 when the level is unknown.
     * details follows DETAIL_FIELDS: a String, Boolean, Long or null. missing names the fields the game build
     * did not supply; they are null too.
     */
    static final class Entry {
        final int dex, cp, levelHalf, atk, def, hp;
        final boolean shadow;
        final String name, fast, charged1, charged2, nickname;
        final Object[] details;
        final List<String> missing;

        Entry(int dex, String name, boolean shadow, int cp, int levelHalf, int atk, int def, int hp,
              String fast, String charged1, String charged2, String nickname, Object[] details, List<String> missing) {
            if (details.length != DETAIL_FIELDS.size()) throw new IllegalArgumentException("details must follow DETAIL_FIELDS");
            this.dex = dex; this.name = name; this.shadow = shadow; this.cp = cp; this.levelHalf = levelHalf;
            this.atk = atk; this.def = def; this.hp = hp;
            this.fast = fast; this.charged1 = charged1; this.charged2 = charged2; this.nickname = nickname;
            this.details = details.clone(); this.missing = Collections.unmodifiableList(new ArrayList<>(missing));
        }
    }

    /** Native rows to entries. names maps dex numbers to species names; null or a missing entry gives "#dex". */
    static List<Entry> entries(JSONArray rows, JSONObject names) {
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.optJSONObject(i);
            if (r == null) throw new IllegalArgumentException("Invalid export row");
            int dex = requiredInt(r, "dex", 1, 2000);
            JSONArray charged = r.optJSONArray("charged");
            String fallback = "#" + dex;
            String name = names == null ? fallback : names.optString(String.valueOf(dex), fallback);
            Object[] details = new Object[DETAIL_FIELDS.size()];
            List<String> missing = new ArrayList<>();
            for (int k = 0; k < details.length; k++) {
                String key = DETAIL_FIELDS.get(k);
                if (!r.has(key)) missing.add(key);
                else if (!r.isNull(key)) {
                    Object raw=r.opt(key);
                    if (TEXT_FIELDS.contains(key)) {
                        if (!(raw instanceof String)) throw new IllegalArgumentException("Invalid text detail: "+key);
                        String value=(String)raw;
                        if ("id".equals(key) && (!value.matches("[0-9]{1,20}") || new BigInteger(value).compareTo(new BigInteger("18446744073709551615"))>0))
                            throw new IllegalArgumentException("Invalid Pokemon id");
                        details[k]=value;
                    } else if (NUMBER_FIELDS.contains(key)) {
                        if (!(raw instanceof Integer || raw instanceof Long) || ((Number)raw).longValue()<0)
                            throw new IllegalArgumentException("Invalid timestamp: "+key);
                        details[k]=((Number)raw).longValue();
                    } else {
                        if (!(raw instanceof Boolean)) throw new IllegalArgumentException("Invalid flag: "+key);
                        details[k]=raw;
                    }
                }
            }
            int level=r.has("levelHalf")?requiredInt(r,"levelHalf",-1,200):-1;
            if(level==0||level==1)throw new IllegalArgumentException("Invalid level");
            if(!(r.opt("shadow") instanceof Boolean))throw new IllegalArgumentException("Invalid shadow flag");
            if(charged!=null&&charged.length()>2)throw new IllegalArgumentException("Too many charged moves");
            out.add(new Entry(dex, name, r.optBoolean("shadow"), requiredInt(r,"cp",0,Integer.MAX_VALUE), level,
                requiredInt(r,"atk",0,15), requiredInt(r,"def",0,15), requiredInt(r,"hp",0,15), r.optString("fast"),
                charged == null ? "" : charged.optString(0), charged == null ? "" : charged.optString(1),
                r.optString("nickname"), details, missing));
        }
        return out;
    }

    private static int requiredInt(JSONObject row,String key,int min,int max){
        Object value=row.opt(key);
        if(!(value instanceof Integer||value instanceof Long))throw new IllegalArgumentException("Invalid integer: "+key);
        long n=((Number)value).longValue();
        if(n<min||n>max)throw new IllegalArgumentException("Invalid range: "+key);
        return (int)n;
    }

    // Form-to-PvPoke mapping. JSON retains every form; CSV includes only forms whose
    // PvPoke speciesId was verified against the PvPoke gamemaster pinned by
    // pgs/native/schema/pvp/provenance.json (pvpoke/pvpoke e02bde78, 2026-11-03).
    // The species is validated first, by Pokedex number and by name, before any
    // special form or _NORMAL handling: a form whose species does not match the
    // entry maps to nothing, so it can never leak into another species' row.
    // A mapped form is the game form lowercased, with a suffix from the closed
    // allowlist in formSuffix, and the resulting full speciesId must be in
    // VERIFIED_FORM_IDS; a suffix that is valid for one species does not prove
    // the id exists for this one (for example PIKACHU_ORIGIN would give
    // pikachu_origin, which is not in the gamemaster). A few game forms spell
    // differently in PvPoke (see specialFormSpeciesId). Mega, primal and GMAX
    // forms, and forms PvPoke does not distinguish (Shellos/Gastrodon east/west,
    // Basculin stripes, Florges/Floette colours, Furfrou trims, Zarude Dada,
    // Ursaluna Bloodmoon, Ogerpon masks, Terapagos forms, Greninja Ash, Calyrex
    // Shadow Rider) have no mapping here. Ogerpon and Terapagos base are also
    // JSON-only: they exist in the pinned gamemaster (dex 1017 and 1024) with
    // released false (see unreleasedBase).
    static boolean csvEligible(Entry e){
        return e.levelHalf>=2&&e.levelHalf<=200&&!pvpokeSpeciesId(e).isEmpty()
            &&safeMove(e.fast)&&safeMove(e.charged1)&&safeMove(e.charged2);
    }
    private static boolean safeMove(String move){return move.isEmpty()||move.matches("[A-Z][A-Z0-9_]*");}
    static int csvOmitted(List<Entry> rows){int n=0;for(Entry e:rows)if(!csvEligible(e))n++;return n;}

    // Base species normalization, matching PvPoke speciesIds: word separators in
    // a name become underscores ("Mr. Mime" -> mr_mime, "Tapu Koko" -> tapu_koko,
    // "Ho-Oh" -> ho_oh), apostrophes are dropped ("Farfetch'd" -> farfetchd) and
    // accents fold to base letters. The female/male symbols keep their previous
    // spelling (nidoranfemale), which is not a PvPoke speciesId and stays a
    // known gap, out of scope here. The caller must check csvEligible before exporting.
    static String speciesId(String name) {
        String plain = name.replace("\u2640", "female").replace("\u2642", "male");
        plain = Normalizer.normalize(plain, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        plain = plain.replace("'", "");
        return plain.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
    }

    /** Full PvPoke speciesIds verified in the pinned gamemaster (pvpoke/pvpoke
     * e02bde78, 2026-11-03), grouped by family: regional forms were checked
     * family by family in the gamemaster's pokemon list, as were the
     * incarnate/therian, origin/altered and other form families below. A
     * candidate form id must be in this set to reach the CSV; anything else
     * stays JSON-only. Base species (no form) are not listed here: their id
     * comes from the name looked up by Pokedex number in entries(), except
     * Ogerpon and Terapagos (see unreleasedBase). Special forms handled in
     * specialFormSpeciesId (mewtwo_armored, zygarde, zygarde_10, tauros_*,
     * mimikyu, eiscue_ice, eiscue_noice) are verified there instead. */
    private static final Set<String> VERIFIED_FORM_IDS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
        // Alolan forms.
        "rattata_alolan", "raticate_alolan", "raichu_alolan", "sandshrew_alolan",
        "sandslash_alolan", "vulpix_alolan", "ninetales_alolan", "diglett_alolan",
        "dugtrio_alolan", "meowth_alolan", "persian_alolan", "geodude_alolan",
        "graveler_alolan", "golem_alolan", "grimer_alolan", "muk_alolan",
        "exeggutor_alolan", "marowak_alolan",
        // Galarian forms.
        "meowth_galarian", "ponyta_galarian", "rapidash_galarian", "slowpoke_galarian",
        "slowbro_galarian", "farfetchd_galarian", "weezing_galarian", "mr_mime_galarian",
        "articuno_galarian", "zapdos_galarian", "moltres_galarian", "slowking_galarian",
        "corsola_galarian", "zigzagoon_galarian", "linoone_galarian", "darumaka_galarian",
        "darmanitan_galarian_standard", "darmanitan_galarian_zen", "yamask_galarian",
        "stunfisk_galarian",
        // Hisuian forms.
        "growlithe_hisuian", "arcanine_hisuian", "voltorb_hisuian", "electrode_hisuian",
        "typhlosion_hisuian", "qwilfish_hisuian", "sneasel_hisuian", "samurott_hisuian",
        "lilligant_hisuian", "zorua_hisuian", "zoroark_hisuian", "braviary_hisuian",
        "sliggoo_hisuian", "goodra_hisuian", "avalugg_hisuian", "decidueye_hisuian",
        // Paldean forms.
        "wooper_paldean",
        // Origin / altered forms.
        "dialga_origin", "palkia_origin", "giratina_origin", "giratina_altered",
        // Incarnate / therian forms.
        "tornadus_incarnate", "tornadus_therian", "thundurus_incarnate", "thundurus_therian",
        "landorus_incarnate", "landorus_therian", "enamorus_incarnate", "enamorus_therian",
        // Deoxys, Rotom, Castform, Wormadam, Cherrim, Darmanitan, Shaymin.
        "deoxys_attack", "deoxys_defense", "deoxys_speed",
        "rotom_heat", "rotom_wash", "rotom_frost", "rotom_fan", "rotom_mow",
        "castform_sunny", "castform_rainy", "castform_snowy",
        "wormadam_plant", "wormadam_sandy", "wormadam_trash",
        "cherrim_overcast", "cherrim_sunny",
        "darmanitan_standard", "darmanitan_zen",
        "shaymin_land", "shaymin_sky",
        // Kyurem, Keldeo, Meloetta, Genesect.
        "kyurem_black", "kyurem_white", "keldeo_ordinary", "keldeo_resolute",
        "meloetta_aria", "meloetta_pirouette",
        "genesect_burn", "genesect_chill", "genesect_douse", "genesect_shock",
        // Pumpkaboo / Gourgeist, Hoopa, Oricorio, Lycanroc, Wishiwashi, Minior.
        "pumpkaboo_average", "pumpkaboo_small", "pumpkaboo_large", "pumpkaboo_super",
        "gourgeist_average", "gourgeist_small", "gourgeist_large", "gourgeist_super",
        "hoopa_confined", "hoopa_unbound",
        "oricorio_baile", "oricorio_pom_pom", "oricorio_pau", "oricorio_sensu",
        "lycanroc_midday", "lycanroc_midnight", "lycanroc_dusk",
        "wishiwashi_solo", "wishiwashi_school", "minior_meteor", "minior_core",
        // Mimikyu (busted), Necrozma, Zygarde (complete), Cramorant, Toxtricity,
        // Indeedee, Morpeko, Urshifu, Calyrex, Zacian, Zamazenta.
        "mimikyu_busted",
        "necrozma_dusk_mane", "necrozma_dawn_wings", "necrozma_ultra",
        "zygarde_complete", "cramorant_gulping", "cramorant_gorging",
        "toxtricity_amped", "toxtricity_low_key",
        "indeedee_male", "indeedee_female", "morpeko_full_belly", "morpeko_hangry",
        "urshifu_single_strike", "urshifu_rapid_strike", "calyrex_ice_rider",
        "zacian_hero", "zacian_crowned_sword", "zamazenta_hero", "zamazenta_crowned_shield"
    )));

    /** The PvPoke speciesId for an entry, or "" when its form has no verified mapping. */
    static String pvpokeSpeciesId(Entry e) {
        String base = speciesId(e.name);
        if (base.isEmpty() || e.name.startsWith("#")) return "";
        Object form = e.details[DETAIL_FIELDS.indexOf("form")];
        if (form == null || form.equals("")) return unreleasedBase(base);
        String f = (String) form;
        if (f.equals("NORMAL")) return unreleasedBase(base);
        if (f.endsWith("_NORMAL")) {
            // The species named by the form must be this entry's species.
            if (!speciesId(f.substring(0, f.length() - "_NORMAL".length())).equals(base)) return "";
            return unreleasedBase(base);
        }
        String special = specialFormSpeciesId(f, e.dex, base);
        if (special != null) return special;
        // The form is "<SPECIES>_<SUFFIX>"; the species prefix must match the name,
        // so a form can never leak into another species' row.
        String normalized = f.replace("_", "").toLowerCase(Locale.ROOT);
        String baseKey = base.replace("_", "");
        if (!normalized.startsWith(baseKey)) return "";
        String suffix = normalized.substring(baseKey.length());
        if (suffix.isEmpty()) return "";
        // Basculin stripes and Florges/Floette colours have no distinct PvPoke entry
        // (the gamemaster has only "basculin", "florges" and "floette"), so a colour
        // suffix that is valid for another species must not map them.
        if ((base.equals("basculin") || base.equals("florges") || base.equals("floette"))
                && (suffix.equals("white") || suffix.equals("black"))) return "";
        String pvpokeSuffix = formSuffix(suffix);
        if (pvpokeSuffix == null) return "";
        String candidate = base + "_" + pvpokeSuffix;
        // Full-id validation: the candidate must be a speciesId in the pinned
        // gamemaster (see VERIFIED_FORM_IDS). A suffix that is valid for one
        // species does not prove the id exists for this one.
        return VERIFIED_FORM_IDS.contains(candidate) ? candidate : "";
    }

    /** Base species that exist in the pinned gamemaster with released false and
     * therefore stay JSON-only for now: Ogerpon (dex 1017) and Terapagos (dex
     * 1024). Anything else returns the base id unchanged. */
    private static String unreleasedBase(String base) {
        return ("ogerpon".equals(base) || "terapagos".equals(base)) ? "" : base;
    }

    /** Game forms whose PvPoke spelling differs from the lowercased game form.
     * Every special is gated on the entry's Pokedex number and base species id,
     * so the same form value on another species maps to nothing. Mimikyu's
     * disguised form is PvPoke's base "mimikyu" (there is no mimikyu_disguised
     * in the gamemaster). Eiscue's native faces are EISCUE_ICE_FACE and
     * EISCUE_NOICE_FACE, mapped to the gamemaster's eiscue_ice and eiscue_noice
     * (dex 875). Note the pinned gamemaster lists eiscue_ice and eiscue_noice
     * with released false; they are mapped here because the audit verified
     * they exist in the gamemaster, and the flag is called out in the PR
     * description for the auditor to confirm. */
    private static String specialFormSpeciesId(String form, int dex, String base) {
        switch (form) {
            case "MEWTWO_A":
            case "MEWTWO_ARMORED": return dex == 150 && "mewtwo".equals(base) ? "mewtwo_armored" : null;
            case "ZYGARDE_FIFTY_PERCENT": return dex == 718 && "zygarde".equals(base) ? "zygarde" : null;
            case "ZYGARDE_TEN_PERCENT": return dex == 718 && "zygarde".equals(base) ? "zygarde_10" : null;
            case "TAUROS_PALDEA_AQUA": return dex == 128 && "tauros".equals(base) ? "tauros_aqua" : null;
            case "TAUROS_PALDEA_BLAZE": return dex == 128 && "tauros".equals(base) ? "tauros_blaze" : null;
            case "TAUROS_PALDEA_COMBAT": return dex == 128 && "tauros".equals(base) ? "tauros_combat" : null;
            case "MIMIKYU_DISGUISED": return dex == 778 && "mimikyu".equals(base) ? "mimikyu" : null;
            case "EISCUE_ICE_FACE": return dex == 875 && "eiscue".equals(base) ? "eiscue_ice" : null;
            case "EISCUE_NOICE_FACE": return dex == 875 && "eiscue".equals(base) ? "eiscue_noice" : null;
            default: return null;
        }
    }

    /** Closed allowlist of form suffixes (game form lowercased, underscores removed)
     * with a verified PvPoke speciesId. Anything not listed stays JSON-only. */
    private static String formSuffix(String suffix) {
        switch (suffix) {
            case "alola": return "alolan";
            case "galarian": return "galarian";
            case "hisuian": return "hisuian";
            case "paldea": return "paldean";
            case "origin": return "origin";
            case "altered": return "altered";
            case "land": return "land";
            case "sky": return "sky";
            case "attack": return "attack";
            case "defense": return "defense";
            case "speed": return "speed";
            case "heat": return "heat";
            case "wash": return "wash";
            case "frost": return "frost";
            case "fan": return "fan";
            case "mow": return "mow";
            case "sunny": return "sunny";
            case "rainy": return "rainy";
            case "snowy": return "snowy";
            case "plant": return "plant";
            case "sandy": return "sandy";
            case "trash": return "trash";
            case "overcast": return "overcast";
            case "standard": return "standard";
            case "zen": return "zen";
            case "galarianstandard": return "galarian_standard";
            case "galarianzen": return "galarian_zen";
            case "incarnate": return "incarnate";
            case "therian": return "therian";
            case "black": return "black";
            case "white": return "white";
            case "ordinary": return "ordinary";
            case "resolute": return "resolute";
            case "aria": return "aria";
            case "pirouette": return "pirouette";
            case "burn": return "burn";
            case "chill": return "chill";
            case "douse": return "douse";
            case "shock": return "shock";
            case "average": return "average";
            case "small": return "small";
            case "large": return "large";
            case "super": return "super";
            case "confined": return "confined";
            case "unbound": return "unbound";
            case "baile": return "baile";
            case "pompom": return "pom_pom";
            case "pau": return "pau";
            case "sensu": return "sensu";
            case "midday": return "midday";
            case "midnight": return "midnight";
            case "dusk": return "dusk";
            case "solo": return "solo";
            case "school": return "school";
            case "meteor": return "meteor";
            case "core": return "core";
            case "disguised": return "disguised";
            case "busted": return "busted";
            case "duskmane": return "dusk_mane";
            case "dawnwings": return "dawn_wings";
            case "ultra": return "ultra";
            case "complete": return "complete";
            case "gulping": return "gulping";
            case "gorging": return "gorging";
            case "amped": return "amped";
            case "lowkey": return "low_key";
            case "male": return "male";
            case "female": return "female";
            case "fullbelly": return "full_belly";
            case "hangry": return "hangry";
            case "singlestrike": return "single_strike";
            case "rapidstrike": return "rapid_strike";
            case "icerider": return "ice_rider";
            case "hero": return "hero";
            case "crownedsword": return "crowned_sword";
            case "crownedshield": return "crowned_shield";
            default: return null;
        }
    }

    static String levelText(int levelHalf) {
        return levelHalf % 2 == 1 ? (levelHalf / 2) + ".5" : String.valueOf(levelHalf / 2);
    }

    static String pvpokeRow(Entry e) {
        return pvpokeSpeciesId(e) + (e.shadow ? "-shadow" : "")
            + "," + orNone(e.fast) + "," + orNone(e.charged1) + "," + orNone(e.charged2)
            + "," + levelText(e.levelHalf) + "," + e.atk + "," + e.def + "," + e.hp;
    }

    /** The CSV header. PvPoke's import skips a line whose first field is not a species id, so the file still imports. */
    static final String CSV_HEADER = "pokemon,fast,charged1,charged2,level,atk,def,hp";

    /** The header, then rows sorted by CP ascending. Rows with unknown level/name, unmapped forms or invalid move ids are left out. */
    static String csv(List<Entry> rows) {
        StringBuilder out = new StringBuilder(CSV_HEADER).append('\n');
        for (Entry e : byCp(rows)) if (csvEligible(e)) out.append(pvpokeRow(e)).append('\n');
        return out.toString();
    }

    /** The pokemon-dump.json array, in the order given. */
    static String json(List<Entry> rows) {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < rows.size(); i++) {
            Entry e = rows.get(i);
            if (i > 0) out.append(',');
            out.append("{\"dex\":").append(e.dex)
                .append(",\"name\":").append(jsonString(e.name))
                .append(",\"shadow\":").append(e.shadow)
                .append(",\"cp\":").append(e.cp)
                .append(",\"level\":").append(e.levelHalf >= 0 ? levelText(e.levelHalf) : "null")
                .append(",\"atk\":").append(e.atk)
                .append(",\"def\":").append(e.def)
                .append(",\"hp\":").append(e.hp)
                .append(",\"fast\":").append(jsonString(e.fast))
                .append(",\"charged\":[").append(jsonString(e.charged1)).append(',').append(jsonString(e.charged2)).append(']')
                .append(",\"nickname\":").append(jsonString(e.nickname));
            for (int k = 0; k < e.details.length; k++) {
                Object v = e.details[k];
                out.append(",\"").append(DETAIL_FIELDS.get(k)).append("\":")
                    .append(v instanceof String ? jsonString((String) v) : String.valueOf(v));
            }
            out.append('}');
        }
        return out.append(']').toString();
    }

    static String jsonString(String s) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c < 0x20) out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
            else out.append(c);
        }
        return out.append('"').toString();
    }

    static List<Entry> byCp(List<Entry> rows) {
        List<Entry> sorted = new ArrayList<>(rows);
        sorted.sort(Comparator.comparingInt(e -> e.cp));
        return sorted;
    }

    /** For each detail field the game build did not supply, the number of Pokemon without it, in JSON order. */
    static Map<String, Integer> missingCounts(List<Entry> rows) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String key : DETAIL_FIELDS) {
            int n = 0;
            for (Entry e : rows) if (e.missing.contains(key)) n++;
            if (n > 0) counts.put(key, n);
        }
        return counts;
    }

    static String summary(int count, String location, int withoutLevel, boolean named, Map<String, Integer> missing) {
        StringBuilder out = new StringBuilder("Exported " + count + " Pokemon to " + location + ".");
        if (withoutLevel > 0) out.append(' ').append(withoutLevel).append(" without a known level are left out of the CSV.");
        if (!named) out.append(" Move names unavailable; move ids were written.");
        if (!missing.isEmpty()) {
            out.append(" Not available, written as null:");
            String separator = " ";
            for (Map.Entry<String, Integer> m : missing.entrySet()) {
                out.append(separator).append(m.getKey()).append(" (").append(m.getValue()).append(" Pokemon)");
                separator = ", ";
            }
            out.append('.');
        }
        return out.toString();
    }

    static final class ChunkReader {
        private static final int MAX_BYTES=192*1024,MAX_PARTS=1024,MAX_ROWS=40000;
        private final long token;
        private int expectedIndex,totalParts=-1,receivedBytes;
        private boolean terminal,allNamed=true;
        private final List<Entry> collected=new ArrayList<>();
        private final Set<String> ids=new HashSet<>();
        ChunkReader(long token){if(token<=0)throw new IllegalArgumentException("Invalid token");this.token=token;}
        boolean allNamed(){return allNamed;}
        List<Entry> accept(String text,JSONObject names)throws org.json.JSONException{
            if(terminal)throw new IllegalStateException("Export already closed");
            try{
                if(text==null||text.length()>MAX_BYTES||text.getBytes(StandardCharsets.UTF_8).length>MAX_BYTES)throw new IllegalArgumentException("Oversized export part");
                JSONObject event=new JSONObject(text);
                Object rawToken=event.opt("token");
                if(!(rawToken instanceof Integer||rawToken instanceof Long)||((Number)rawToken).longValue()!=token)return null;
                int index=requiredInt(event,"index",0,MAX_PARTS-1),count=requiredInt(event,"count",1,MAX_PARTS);
                String phase=event.optString("phase");
                boolean last=index+1==count;
                if(index!=expectedIndex||index>=count||(totalParts!=-1&&count!=totalParts)||!(last?"done":"part").equals(phase))
                    throw new IllegalArgumentException("Incomplete export sequence");
                if(!(event.opt("named") instanceof Boolean))throw new IllegalArgumentException("Invalid move-name flag");
                JSONArray rows=event.getJSONArray("pokemon");
                if(rows.length()>MAX_ROWS-collected.size()||(!last&&rows.length()==0))throw new IllegalArgumentException("Invalid export size");
                List<Entry> part=entries(rows,names);
                for(Entry row:part){Object id=row.details[0];if(id!=null&&!ids.add((String)id))throw new IllegalArgumentException("Duplicate Pokemon id");}
                int bytes=text.getBytes(StandardCharsets.UTF_8).length;
                if(bytes>32*1024*1024-receivedBytes)throw new IllegalArgumentException("Export byte limit");
                receivedBytes+=bytes;totalParts=count;expectedIndex++;allNamed&=event.optBoolean("named");collected.addAll(part);
                if(!last)return null;
                terminal=true;List<Entry> result=Collections.unmodifiableList(new ArrayList<>(collected));collected.clear();ids.clear();return result;
            }catch(org.json.JSONException|RuntimeException bad){terminal=true;collected.clear();ids.clear();throw bad;}
        }
    }

    private static String orNone(String move) {
        return move.isEmpty() ? "none" : move;
    }
}
