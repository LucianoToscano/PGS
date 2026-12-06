package dev.pgs;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Exercises the owned-Pokemon export: native row parsing, PvPoke species ids, CSV rows, CP order, levels and JSON. */
public final class PokemonDumpTest {
    private static void expect(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final Object[] NO_DETAILS = new Object[PokemonDump.DETAIL_FIELDS.size()];

    private static PokemonDump.Entry entry(int dex, String name, boolean shadow, int cp, int levelHalf, int atk, int def, int hp,
                                           String fast, String charged1, String charged2) {
        return new PokemonDump.Entry(dex, name, shadow, cp, levelHalf, atk, def, hp, fast, charged1, charged2, "",
            NO_DETAILS, Collections.<String>emptyList());
    }

    private static PokemonDump.Entry formEntry(int dex, String name, String form) {
        Object[] details = new Object[PokemonDump.DETAIL_FIELDS.size()];
        details[PokemonDump.DETAIL_FIELDS.indexOf("form")] = form;
        return new PokemonDump.Entry(dex, name, false, 1000, 60, 15, 14, 13,
            "TACKLE", "BODY_SLAM", "", "", details, Collections.<String>emptyList());
    }

    private static final String FULL_DETAILS = ",\"id\":\"4939236159174654793\",\"shiny\":true,\"lucky\":false,"
        + "\"purified\":false,\"form\":\"RAICHU_ALOLA\",\"costume\":null,\"gender\":\"FEMALE\",\"size\":\"XXL\","
        + "\"caughtAt\":1794051371366,\"tradedAt\":null,\"favorite\":true,\"deployed\":false";
    private static final String NULL_DETAILS = ",\"id\":null,\"shiny\":null,\"lucky\":null,\"purified\":null,\"form\":null,"
        + "\"costume\":null,\"gender\":null,\"size\":null,\"caughtAt\":null,\"tradedAt\":null,\"favorite\":null,\"deployed\":null";

    public static void main(String[] args) throws Exception {
        formats();
        forms();
        nativeRows();
        chunkReader();
        archive();
        System.out.println("PokemonDump tests passed");
    }

    private static void formats() {
        expect("mr_mime".equals(PokemonDump.speciesId("Mr. Mime")), "Mr. Mime becomes mr_mime");
        expect("tapu_koko".equals(PokemonDump.speciesId("Tapu Koko")), "a space becomes an underscore");
        expect("ho_oh".equals(PokemonDump.speciesId("Ho-Oh")), "a hyphen becomes an underscore");
        expect("porygon_z".equals(PokemonDump.speciesId("Porygon-Z")), "Porygon-Z becomes porygon_z");
        expect("mime_jr".equals(PokemonDump.speciesId("Mime Jr.")), "Mime Jr. becomes mime_jr");
        expect("flabebe".equals(PokemonDump.speciesId("Flab\u00e9b\u00e9")), "accents fold to base letters");
        expect("nidoranfemale".equals(PokemonDump.speciesId("Nidoran\u2640")), "female symbol becomes female");
        expect("farfetchd".equals(PokemonDump.speciesId("Farfetch'd")), "punctuation is dropped");
        expect("40.5".equals(PokemonDump.levelText(81)) && "40".equals(PokemonDump.levelText(80)), "half level renders as .5");

        PokemonDump.Entry shadow = entry(122, "Mr. Mime", true, 1500, 81, 15, 14, 13, "CONFUSION_FAST", "PSYSTRIKE", "");
        expect("mr_mime-shadow,CONFUSION_FAST,PSYSTRIKE,none,40.5,15,14,13".equals(PokemonDump.pvpokeRow(shadow)),
            "shadow suffix and a missing charged move becomes none");

        PokemonDump.Entry high = entry(6, "Charizard", false, 2000, 60, 10, 10, 10, "FIRE_SPIN", "BLAST_BURN", "FIRE_BLAST");
        PokemonDump.Entry low = entry(25, "Pikachu", false, 300, 20, 14, 15, 13, "THUNDER_SHOCK", "WILD_CHARGE", "THUNDERBOLT");
        PokemonDump.Entry unknown = entry(1, "Bulbasaur", false, 100, -1, 1, 1, 1, "VINE_WHIP", "", "");
        expect(("pokemon,fast,charged1,charged2,level,atk,def,hp\n"
            + "pikachu,THUNDER_SHOCK,WILD_CHARGE,THUNDERBOLT,10,14,15,13\n"
            + "charizard,FIRE_SPIN,BLAST_BURN,FIRE_BLAST,30,10,10,10\n").equals(PokemonDump.csv(Arrays.asList(high, unknown, low))),
            "CSV has a header, rows sort by CP ascending and leave out unknown levels");

        String json = PokemonDump.json(Arrays.asList(high, unknown));
        expect(json.startsWith("[{\"dex\":6,\"name\":\"Charizard\",\"shadow\":false,\"cp\":2000,\"level\":30,\"atk\":10,"
            + "\"def\":10,\"hp\":10,\"fast\":\"FIRE_SPIN\",\"charged\":[\"BLAST_BURN\",\"FIRE_BLAST\"],\"nickname\":\"\""
            + NULL_DETAILS + "}"),
            "JSON row keeps the documented fields in order; absent details are null");
        expect(json.contains("\"level\":null"), "unknown level is JSON null");
        expect("\"a\\\"b\\\\c\\u0001\"".equals(PokemonDump.jsonString("a\"b\\c\u0001")), "JSON strings are escaped");

        PokemonDump.Entry emptyMoves = entry(1, "Bulbasaur", false, 100, 20, 1, 1, 1, "", "", "");
        expect("bulbasaur,none,none,none,10,1,1,1".equals(PokemonDump.pvpokeRow(emptyMoves)), "missing moves become none");
        Map<String, Integer> none = Collections.emptyMap();
        expect("Exported 5 Pokemon to Download/PGS/.".equals(PokemonDump.summary(5, "Download/PGS/", 0, true, none)),
            "clean summary");
        expect(("Exported 5 Pokemon to Download/PGS/. 2 without a known level are left out of the CSV."
            + " Move names unavailable; move ids were written.").equals(PokemonDump.summary(5, "Download/PGS/", 2, false, none)),
            "summary includes missing level and move id notes");
        Map<String, Integer> missing = new LinkedHashMap<>();
        missing.put("size", 5);
        missing.put("tradedAt", 1);
        expect(("Exported 5 Pokemon to Download/PGS/. Not available, written as null:"
            + " size (5 Pokemon), tradedAt (1 Pokemon).").equals(PokemonDump.summary(5, "Download/PGS/", 0, true, missing)),
            "summary names each unavailable field and how many Pokemon lack it");
    }

    private static void forms() {
        // Forms whose PvPoke speciesId was verified in the gamemaster pinned by
        // pgs/native/schema/pvp/provenance.json (pvpoke/pvpoke e02bde78, 2026-11-03).
        expect("raichu_alolan".equals(PokemonDump.pvpokeSpeciesId(formEntry(26, "Raichu", "RAICHU_ALOLA"))), "Alolan Raichu maps to raichu_alolan");
        expect("muk_alolan".equals(PokemonDump.pvpokeSpeciesId(formEntry(89, "Muk", "MUK_ALOLA"))), "Alolan Muk maps to muk_alolan");
        expect("stunfisk_galarian".equals(PokemonDump.pvpokeSpeciesId(formEntry(618, "Stunfisk", "STUNFISK_GALARIAN"))), "Galarian Stunfisk maps to stunfisk_galarian");
        expect("corsola_galarian".equals(PokemonDump.pvpokeSpeciesId(formEntry(222, "Corsola", "CORSOLA_GALARIAN"))), "Galarian Corsola maps to corsola_galarian");
        expect("moltres_galarian".equals(PokemonDump.pvpokeSpeciesId(formEntry(146, "Moltres", "MOLTRES_GALARIAN"))), "Galarian Moltres maps to moltres_galarian");
        expect("electrode_hisuian".equals(PokemonDump.pvpokeSpeciesId(formEntry(101, "Electrode", "ELECTRODE_HISUIAN"))), "Hisuian Electrode maps to electrode_hisuian");
        expect("wooper_paldean".equals(PokemonDump.pvpokeSpeciesId(formEntry(194, "Wooper", "WOOPER_PALDEA"))), "Paldean Wooper maps to wooper_paldean");
        expect("palkia_origin".equals(PokemonDump.pvpokeSpeciesId(formEntry(484, "Palkia", "PALKIA_ORIGIN"))), "Origin Palkia maps to palkia_origin");
        expect("dialga_origin".equals(PokemonDump.pvpokeSpeciesId(formEntry(483, "Dialga", "DIALGA_ORIGIN"))), "Origin Dialga maps to dialga_origin");
        expect("giratina_altered".equals(PokemonDump.pvpokeSpeciesId(formEntry(487, "Giratina", "GIRATINA_ALTERED"))), "Altered Giratina maps to giratina_altered");
        expect("giratina_origin".equals(PokemonDump.pvpokeSpeciesId(formEntry(487, "Giratina", "GIRATINA_ORIGIN"))), "Origin Giratina maps to giratina_origin");
        expect("deoxys_attack".equals(PokemonDump.pvpokeSpeciesId(formEntry(386, "Deoxys", "DEOXYS_ATTACK"))), "Attack Deoxys maps to deoxys_attack");
        expect("rotom_heat".equals(PokemonDump.pvpokeSpeciesId(formEntry(479, "Rotom", "ROTOM_HEAT"))), "Heat Rotom maps to rotom_heat");
        expect("castform_sunny".equals(PokemonDump.pvpokeSpeciesId(formEntry(351, "Castform", "CASTFORM_SUNNY"))), "Sunny Castform maps to castform_sunny");
        expect("wormadam_trash".equals(PokemonDump.pvpokeSpeciesId(formEntry(413, "Wormadam", "WORMADAM_TRASH"))), "Trash Wormadam maps to wormadam_trash");
        expect("cherrim_sunny".equals(PokemonDump.pvpokeSpeciesId(formEntry(421, "Cherrim", "CHERRIM_SUNNY"))), "Sunny Cherrim maps to cherrim_sunny");
        expect("darmanitan_galarian_zen".equals(PokemonDump.pvpokeSpeciesId(formEntry(555, "Darmanitan", "DARMANITAN_GALARIAN_ZEN"))), "Galarian Zen Darmanitan maps to darmanitan_galarian_zen");
        expect("tornadus_therian".equals(PokemonDump.pvpokeSpeciesId(formEntry(641, "Tornadus", "TORNADUS_THERIAN"))), "Therian Tornadus maps to tornadus_therian");
        expect("kyurem_black".equals(PokemonDump.pvpokeSpeciesId(formEntry(646, "Kyurem", "KYUREM_BLACK"))), "Black Kyurem maps to kyurem_black");
        expect("keldeo_resolute".equals(PokemonDump.pvpokeSpeciesId(formEntry(647, "Keldeo", "KELDEO_RESOLUTE"))), "Resolute Keldeo maps to keldeo_resolute");
        expect("meloetta_pirouette".equals(PokemonDump.pvpokeSpeciesId(formEntry(648, "Meloetta", "MELOETTA_PIROUETTE"))), "Pirouette Meloetta maps to meloetta_pirouette");
        expect("genesect_burn".equals(PokemonDump.pvpokeSpeciesId(formEntry(649, "Genesect", "GENESECT_BURN"))), "Burn Genesect maps to genesect_burn");
        expect("pumpkaboo_super".equals(PokemonDump.pvpokeSpeciesId(formEntry(710, "Pumpkaboo", "PUMPKABOO_SUPER"))), "Super Pumpkaboo maps to pumpkaboo_super");
        expect("hoopa_unbound".equals(PokemonDump.pvpokeSpeciesId(formEntry(720, "Hoopa", "HOOPA_UNBOUND"))), "Unbound Hoopa maps to hoopa_unbound");
        expect("oricorio_baile".equals(PokemonDump.pvpokeSpeciesId(formEntry(741, "Oricorio", "ORICORIO_BAILE"))), "Baile Oricorio maps to oricorio_baile");
        expect("lycanroc_dusk".equals(PokemonDump.pvpokeSpeciesId(formEntry(745, "Lycanroc", "LYCANROC_DUSK"))), "Dusk Lycanroc maps to lycanroc_dusk");
        expect("wishiwashi_school".equals(PokemonDump.pvpokeSpeciesId(formEntry(746, "Wishiwashi", "WISHIWASHI_SCHOOL"))), "School Wishiwashi maps to wishiwashi_school");
        expect("minior_meteor".equals(PokemonDump.pvpokeSpeciesId(formEntry(774, "Minior", "MINIOR_METEOR"))), "Meteor Minior maps to minior_meteor");
        expect("mimikyu_busted".equals(PokemonDump.pvpokeSpeciesId(formEntry(778, "Mimikyu", "MIMIKYU_BUSTED"))), "Busted Mimikyu maps to mimikyu_busted");
        expect("necrozma_ultra".equals(PokemonDump.pvpokeSpeciesId(formEntry(800, "Necrozma", "NECROZMA_ULTRA"))), "Ultra Necrozma maps to necrozma_ultra");
        expect("cramorant_gorging".equals(PokemonDump.pvpokeSpeciesId(formEntry(845, "Cramorant", "CRAMORANT_GORGING"))), "Gorging Cramorant maps to cramorant_gorging");
        expect("toxtricity_low_key".equals(PokemonDump.pvpokeSpeciesId(formEntry(849, "Toxtricity", "TOXTRICITY_LOW_KEY"))), "Low Key Toxtricity maps to toxtricity_low_key");
        expect("indeedee_female".equals(PokemonDump.pvpokeSpeciesId(formEntry(876, "Indeedee", "INDEEDEE_FEMALE"))), "Female Indeedee maps to indeedee_female");
        expect("morpeko_hangry".equals(PokemonDump.pvpokeSpeciesId(formEntry(877, "Morpeko", "MORPEKO_HANGRY"))), "Hangry Morpeko maps to morpeko_hangry");
        expect("urshifu_rapid_strike".equals(PokemonDump.pvpokeSpeciesId(formEntry(892, "Urshifu", "URSHIFU_RAPID_STRIKE"))), "Rapid Strike Urshifu maps to urshifu_rapid_strike");
        expect("calyrex_ice_rider".equals(PokemonDump.pvpokeSpeciesId(formEntry(898, "Calyrex", "CALYREX_ICE_RIDER"))), "Ice Rider Calyrex maps to calyrex_ice_rider");
        expect("mewtwo_armored".equals(PokemonDump.pvpokeSpeciesId(formEntry(150, "Mewtwo", "MEWTWO_A"))), "Armored Mewtwo (MEWTWO_A) maps to mewtwo_armored");
        expect("mewtwo_armored".equals(PokemonDump.pvpokeSpeciesId(formEntry(150, "Mewtwo", "MEWTWO_ARMORED"))), "Armored Mewtwo (MEWTWO_ARMORED) maps to mewtwo_armored");
        expect("zygarde".equals(PokemonDump.pvpokeSpeciesId(formEntry(718, "Zygarde", "ZYGARDE_FIFTY_PERCENT"))), "50% Zygarde maps to zygarde");
        expect("zygarde_10".equals(PokemonDump.pvpokeSpeciesId(formEntry(718, "Zygarde", "ZYGARDE_TEN_PERCENT"))), "10% Zygarde maps to zygarde_10");
        expect("tauros_aqua".equals(PokemonDump.pvpokeSpeciesId(formEntry(128, "Tauros", "TAUROS_PALDEA_AQUA"))), "Paldean Aqua Tauros maps to tauros_aqua");
        expect("mimikyu".equals(PokemonDump.pvpokeSpeciesId(formEntry(778, "Mimikyu", "MIMIKYU_DISGUISED"))), "Disguised Mimikyu is PvPoke's base mimikyu");
        expect("mr_mime".equals(PokemonDump.pvpokeSpeciesId(formEntry(122, "Mr. Mime", null))), "Mr. Mime base maps to mr_mime");
        expect("mr_mime_galarian".equals(PokemonDump.pvpokeSpeciesId(formEntry(122, "Mr. Mime", "MR_MIME_GALARIAN"))), "Galarian Mr. Mime maps to mr_mime_galarian");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(875, "Eiscue", "EISCUE_ICE_FACE"))), "Eiscue Ice Face stays in JSON only (released false, native spelling not confirmed)");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(875, "Eiscue", "EISCUE_NOICE_FACE"))), "Eiscue Noice Face stays in JSON only (released false, native spelling not confirmed)");

        // Base forms still map to the base species.
        expect("raichu".equals(PokemonDump.pvpokeSpeciesId(formEntry(26, "Raichu", "RAICHU_NORMAL"))), "a _NORMAL form is the base species");
        expect("raichu".equals(PokemonDump.pvpokeSpeciesId(formEntry(26, "Raichu", null))), "no form is the base species");

        // Forms with no verified PvPoke entry stay in JSON only.
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(6, "Charizard", "CHARIZARD_MEGA_Y"))), "a Mega form has no mapping");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(382, "Kyogre", "KYOGRE_PRIMAL"))), "a Primal form has no mapping");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(422, "Shellos", "SHELLOS_EAST"))), "Shellos East has no distinct PvPoke entry");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(550, "Basculin", "BASCULIN_WHITE"))), "Basculin White has no distinct PvPoke entry");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(671, "Florges", "FLORGES_RED"))), "Florges colours have no distinct PvPoke entry");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(676, "Furfrou", "FURFROU_DANDY"))), "Furfrou trims have no distinct PvPoke entry");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(893, "Zarude", "ZARUDE_DADA"))), "Zarude Dada has no distinct PvPoke entry");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(898, "Calyrex", "CALYREX_SHADOW_RIDER"))), "Calyrex Shadow Rider was not found in the gamemaster");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(899, "Ursaluna", "URSALUNA_BLOODMOON"))), "Ursaluna Bloodmoon was not found in the gamemaster");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(658, "Greninja", "GRENINJA_ASH"))), "Ash Greninja was not found in the gamemaster");

        // Ogerpon and Terapagos base exist in the pinned gamemaster with released
        // false, so they stay JSON-only for now (see unreleasedBase).
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(1017, "Ogerpon", null))), "Ogerpon base is not released in the gamemaster");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(1017, "Ogerpon", "OGERPON_NORMAL"))), "Ogerpon _NORMAL is not released in the gamemaster");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(1017, "Ogerpon", "OGERPON_WELLSPRING_MASK"))), "Ogerpon masks have no mapping");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(1024, "Terapagos", null))), "Terapagos base is not released in the gamemaster");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(1024, "Terapagos", "TERAPAGOS_STELLAR"))), "Terapagos Stellar has no mapping");

        // Negative tests: a form must never leak into another species' row.
        // Special forms are gated on Pokedex number and species id.
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(25, "Pikachu", "MEWTWO_A"))), "Pikachu with MEWTWO_A maps to nothing");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(25, "Pikachu", "MEWTWO_ARMORED"))), "Pikachu with MEWTWO_ARMORED maps to nothing");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(26, "Raichu", "MEWTWO_A"))), "Raichu with MEWTWO_A maps to nothing");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(26, "Raichu", "ZYGARDE_TEN_PERCENT"))), "Raichu with ZYGARDE_TEN_PERCENT maps to nothing");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(718, "Zygarde", "MEWTWO_A"))), "Zygarde with MEWTWO_A maps to nothing");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(128, "Tauros", "ZYGARDE_FIFTY_PERCENT"))), "Tauros with ZYGARDE_FIFTY_PERCENT maps to nothing");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(25, "Pikachu", "MIMIKYU_DISGUISED"))), "Pikachu with MIMIKYU_DISGUISED maps to nothing");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(25, "Pikachu", "EISCUE_ICE_FACE"))), "Pikachu with EISCUE_ICE_FACE maps to nothing");
        // _NORMAL must name this entry's species.
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(25, "Pikachu", "RAICHU_NORMAL"))), "Pikachu with RAICHU_NORMAL maps to nothing");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(26, "Raichu", "PIKACHU_NORMAL"))), "Raichu with PIKACHU_NORMAL maps to nothing");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(25, "Pikachu", "MEWTWO_NORMAL"))), "Pikachu with MEWTWO_NORMAL maps to nothing");
        // A suffix that is valid for one species does not prove the full id exists.
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(25, "Pikachu", "PIKACHU_ORIGIN"))), "pikachu_origin is not in the gamemaster");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(6, "Charizard", "CHARIZARD_ORIGIN"))), "charizard_origin is not in the gamemaster");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(25, "Pikachu", "PIKACHU_ALOLA"))), "pikachu_alolan is not in the gamemaster");
        // GMAX forms have no mapping.
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(6, "Charizard", "CHARIZARD_GMAX"))), "a GMAX form has no mapping");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(25, "Pikachu", "PIKACHU_GMAX"))), "a GMAX form has no mapping");
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(25, "Pikachu", "GMAX"))), "a bare GMAX form has no mapping");

        // A form that does not match the name never leaks into another species' row.
        expect("".equals(PokemonDump.pvpokeSpeciesId(formEntry(25, "Pikachu", "RAICHU_ALOLA"))), "a form that does not match the name maps to nothing");

        // The CSV row uses the mapped id, with the shadow suffix after it.
        Object[] details = new Object[PokemonDump.DETAIL_FIELDS.size()];
        details[PokemonDump.DETAIL_FIELDS.indexOf("form")] = "RAICHU_ALOLA";
        PokemonDump.Entry shadow = new PokemonDump.Entry(26, "Raichu", true, 1800, 60, 15, 14, 13,
            "THUNDER_SHOCK_FAST", "WILD_CHARGE", "", "", details, Collections.<String>emptyList());
        expect("raichu_alolan-shadow,THUNDER_SHOCK_FAST,WILD_CHARGE,none,30,15,14,13".equals(PokemonDump.pvpokeRow(shadow)),
            "a shadow Alolan form keeps the shadow suffix after the mapped id");
        expect(PokemonDump.csvEligible(shadow), "a mapped shadow form is CSV eligible");
    }

    private static void nativeRows() throws Exception {
        String base = "{\"dex\":26,\"shadow\":false,\"cp\":1800,\"levelHalf\":60,\"atk\":15,\"def\":14,\"hp\":13,"
            + "\"fast\":\"THUNDER_SHOCK_FAST\",\"charged\":[\"WILD_CHARGE\",\"\"],\"nickname\":\"Sparky \\\"1\\\"\"";
        JSONArray rows = new JSONArray("["
            + base + FULL_DETAILS + "},"
            // A build without size_ and tradedTimeMs_: the native side leaves the keys out.
            + base + ",\"id\":\"18446744073709551615\",\"shiny\":false,\"lucky\":true,\"purified\":true,\"form\":null,"
            + "\"costume\":\"FALL_2018\",\"gender\":\"GENDERLESS\",\"caughtAt\":1,\"favorite\":false,\"deployed\":true},"
            // A row from an older export without any detail.
            + base + "}]");
        JSONObject names = new JSONObject("{\"26\":\"Raichu\"}");
        List<PokemonDump.Entry> entries = PokemonDump.entries(rows, names);
        expect(entries.size() == 3, "every row becomes an entry");

        PokemonDump.Entry full = entries.get(0);
        expect("Raichu".equals(full.name) && full.levelHalf == 60 && "Sparky \"1\"".equals(full.nickname), "base fields still parse");
        expect(full.missing.isEmpty(), "a complete row misses nothing");
        expect((PokemonDump.CSV_HEADER+"\nraichu_alolan,THUNDER_SHOCK_FAST,WILD_CHARGE,none,30,15,14,13\n")
            .equals(PokemonDump.csv(Collections.singletonList(full))), "an Alolan form now maps to its PvPoke species id");
        String fullJson = PokemonDump.json(Collections.singletonList(full));
        expect(("[{\"dex\":26,\"name\":\"Raichu\",\"shadow\":false,\"cp\":1800,\"level\":30,\"atk\":15,\"def\":14,\"hp\":13,"
            + "\"fast\":\"THUNDER_SHOCK_FAST\",\"charged\":[\"WILD_CHARGE\",\"\"],\"nickname\":\"Sparky \\\"1\\\"\""
            + FULL_DETAILS + "}]").equals(fullJson), "the new fields follow nickname in the documented order: " + fullJson);
        expect(new JSONArray(fullJson).getJSONObject(0).getString("id").equals("4939236159174654793"),
            "the 64-bit id stays exact text");

        PokemonDump.Entry partial = entries.get(1);
        expect(Arrays.asList("size", "tradedAt").equals(partial.missing), "keys left out by the game build are missing");
        String partialJson = PokemonDump.json(Collections.singletonList(partial));
        expect(partialJson.contains(",\"id\":\"18446744073709551615\",\"shiny\":false,\"lucky\":true,\"purified\":true,"
            + "\"form\":null,\"costume\":\"FALL_2018\",\"gender\":\"GENDERLESS\",\"size\":null,\"caughtAt\":1,\"tradedAt\":null,"
            + "\"favorite\":false,\"deployed\":true}"), "missing fields are written as null: " + partialJson);

        PokemonDump.Entry old = entries.get(2);
        expect(old.missing.equals(PokemonDump.DETAIL_FIELDS), "an old row misses every new field");
        expect(PokemonDump.json(Collections.singletonList(old)).endsWith(NULL_DETAILS + "}]"), "an old row writes null details");
        expect(("pokemon,fast,charged1,charged2,level,atk,def,hp\nraichu,THUNDER_SHOCK_FAST,WILD_CHARGE,none,30,15,14,13\n")
            .equals(PokemonDump.csv(Collections.singletonList(old))), "the CSV is unchanged");

        Map<String, Integer> counts = PokemonDump.missingCounts(entries);
        expect(Arrays.asList("id", "shiny", "lucky", "purified", "form", "costume", "gender", "size", "caughtAt", "tradedAt",
            "favorite", "deployed").equals(Arrays.asList(counts.keySet().toArray())), "counts follow JSON order");
        expect(counts.get("size") == 2 && counts.get("tradedAt") == 2 && counts.get("id") == 1, "counts are per Pokemon");
        expect(PokemonDump.missingCounts(entries.subList(0, 1)).isEmpty(), "complete rows report nothing");

        expect("#26".equals(PokemonDump.entries(rows, null).get(0).name), "unknown names fall back to the dex number");
        expect(PokemonDump.csvOmitted(PokemonDump.entries(rows,null))==3,"unknown species are excluded from CSV");
    }
    private static void chunkReader() throws Exception {
        String row="{\"dex\":25,\"shadow\":false,\"cp\":300,\"levelHalf\":20,\"atk\":14,\"def\":15,\"hp\":13,\"fast\":\"THUNDER_SHOCK\",\"charged\":[\"WILD_CHARGE\"],\"id\":\"18446744073709551615\"}";
        JSONObject names=new JSONObject("{\"25\":\"Pikachu\"}");
        PokemonDump.ChunkReader reader=new PokemonDump.ChunkReader(7);
        expect(reader.accept(part(8,0,1,row),names)==null,"wrong token ignored");
        expect(reader.accept(part(7,0,2,row),names)==null,"partial data not returned");
        List<PokemonDump.Entry> result=reader.accept(part(7,1,2,row.replace("18446744073709551615","1")),names);
        expect(result.size()==2,"complete ordered export");
        expect(PokemonDump.csvOmitted(result)==0,"valid base rows are eligible");
        expect(PokemonDump.json(result).contains("18446744073709551615"),"unsigned id exact");
        PokemonDump.ChunkReader empty=new PokemonDump.ChunkReader(7);
        expect(empty.accept(part(7,0,1,""),names).isEmpty(),"empty bag is valid");
        for(String bad:Arrays.asList(part(7,1,2,row),part(7,0,1,row.replace("\"atk\":14","\"atk\":16")),part(7,0,1,row.replace("\"id\":\"18446744073709551615\"","\"id\":18446744073709551615")))){
            boolean rejected=false;try{new PokemonDump.ChunkReader(7).accept(bad,names);}catch(IllegalArgumentException expected){rejected=true;}
            expect(rejected,"malformed or out-of-order data rejected");
        }
        PokemonDump.ChunkReader duplicate=new PokemonDump.ChunkReader(7);duplicate.accept(part(7,0,2,row),names);
        boolean rejected=false;try{duplicate.accept(part(7,1,2,row),names);}catch(IllegalArgumentException expected){rejected=true;}
        expect(rejected,"duplicate ids rejected");
    }
    private static void archive() throws Exception {
        java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
        PokemonDump.Entry pikachu=entry(25,"Pikachu",false,300,20,14,15,13,"THUNDER_SHOCK","WILD_CHARGE","");
        List<PokemonDump.Entry> rows=Collections.singletonList(pikachu);
        PokemonDumpArchive.write(bytes,rows);
        try(java.util.zip.ZipInputStream in=new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(bytes.toByteArray()))){
            for(String name:Arrays.asList("pokemon-dump.json","pokemon-pvpoke.csv")){
                expect(name.equals(in.getNextEntry().getName()),"exact ZIP entry");
                java.io.ByteArrayOutputStream contents=new java.io.ByteArrayOutputStream();
                byte[] block=new byte[128];int n;while((n=in.read(block))!=-1)contents.write(block,0,n);
                expect(contents.toString("UTF-8").equals(name.endsWith(".json")?PokemonDump.json(rows):PokemonDump.csv(rows)),"exact archive data");
                in.closeEntry();
            }
            expect(in.getNextEntry()==null,"no private extra files");
        }
    }
    private static String part(long token,int index,int count,String rows){
        return "{\"token\":"+token+",\"index\":"+index+",\"count\":"+count+",\"phase\":\""+(index+1==count?"done":"part")+"\",\"named\":true,\"pokemon\":["+rows+"]}";
    }
}
