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
    // Regional forms translate (_ALOLA -> _alolan, _PALDEA -> _paldean); a few game
    // forms spell differently in PvPoke (see specialFormSpeciesId). Every other mapped
    // form is the game form lowercased, with a suffix from the closed allowlist in
    // formSuffix; anything else stays JSON-only. Mega, primal and GMAX forms, and
    // forms PvPoke does not distinguish (Shellos/Gastrodon east/west, Basculin
    // stripes, Florges/Floette colours, Furfrou trims, Eiscue faces, Zarude Dada,
    // Ursaluna Bloodmoon, Ogerpon masks, Terapagos, Greninja Ash, Calyrex Shadow
    // Rider) have no mapping here.
    static boolean csvEligible(Entry e){
        return e.levelHalf>=2&&e.levelHalf<=200&&!pvpokeSpeciesId(e).isEmpty()
            &&safeMove(e.fast)&&safeMove(e.charged1)&&safeMove(e.charged2);
    }
    private static boolean safeMove(String move){return move.isEmpty()||move.matches("[A-Z][A-Z0-9_]*");}
    static int csvOmitted(List<Entry> rows){int n=0;for(Entry e:rows)if(!csvEligible(e))n++;return n;}

    // Base species normalization only; the caller must check csvEligible before exporting.
    static String speciesId(String name) {
        String plain = name.replace("\u2640", "female").replace("\u2642", "male");
        plain = Normalizer.normalize(plain, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return plain.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** The PvPoke speciesId for an entry, or "" when its form has no verified mapping. */
    static String pvpokeSpeciesId(Entry e) {
        String base = speciesId(e.name);
        if (base.isEmpty() || e.name.startsWith("#")) return "";
        Object form = e.details[DETAIL_FIELDS.indexOf("form")];
        if (form == null || form.equals("")) return base;
        String f = (String) form;
        if (f.equals("NORMAL") || f.endsWith("_NORMAL")) return base;
        String special = specialFormSpeciesId(f);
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
        return base + "_" + pvpokeSuffix;
    }

    /** Game forms whose PvPoke spelling differs from the lowercased game form. */
    private static String specialFormSpeciesId(String form) {
        switch (form) {
            case "MEWTWO_A":
            case "MEWTWO_ARMORED": return "mewtwo_armored";
            case "ZYGARDE_FIFTY_PERCENT": return "zygarde";
            case "ZYGARDE_TEN_PERCENT": return "zygarde_10";
            case "TAUROS_PALDEA_AQUA": return "tauros_aqua";
            case "TAUROS_PALDEA_BLAZE": return "tauros_blaze";
            case "TAUROS_PALDEA_COMBAT": return "tauros_combat";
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
