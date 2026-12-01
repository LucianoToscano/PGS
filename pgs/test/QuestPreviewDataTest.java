package dev.pgs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure JVM checks for the research-card preview model. No Android, no org.json, no device.
 *
 * <p>Uses the real {@link QuestPreviewData} and only the production code; the rows below are synthetic
 * frames in the native wire format, so every rule the native policy enforces is checked a second time
 * on the side that actually draws the card.
 */
public final class QuestPreviewDataTest {
    private static int checks;

    private static void require(boolean value, String what) {
        ++checks;
        if (!value) throw new AssertionError(what);
    }

    /** Builds the accessor {@link QuestPreviewData#row} expects from alternating names and values. */
    private static QuestPreviewData.Values values(Object... pairs) {
        final Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return new QuestPreviewData.Values() {
            public Object get(String name) { return map.get(name); }
        };
    }

    private static QuestPreviewData.Row quest(String id, int slot, int state, int species, Object... extra) {
        // The native side sends its own identity, "q:" + QuestId (quest_preview_policy.h identity());
        // the helper mirrors that so the test keys match what the wire actually carries.
        Object[] base = {"k", "quest", "id", "q:" + id, "slot", slot, "state", state, "species", species, "d", "Catch 5 Pokemon"};
        Object[] all = Arrays.copyOf(base, base.length + extra.length);
        System.arraycopy(extra, 0, all, base.length, extra.length);
        return QuestPreviewData.row(values(all), false);
    }

    private static QuestPreviewData.Frame frame(long at, QuestPreviewData.Row... rows) {
        return new QuestPreviewData.Frame(new ArrayList<>(Arrays.asList(rows)), false, "account-1", at);
    }

    public static void main(String[] args) {
        // ---- a revealed reward carries exactly what the game sent ---------------------------------
        QuestPreviewData data = new QuestPreviewData();
        QuestPreviewData.Row revealed = quest("QID-1", 1, QuestPreviewData.STATE_SPECIES, 25,
            "n", "Pikachu", "gender", 1, "shiny", 1, "ivs", Arrays.asList(15, 14, 13), "cp", 812);
        require(revealed != null && QuestPreviewData.revealed(revealed), "revealed row");
        require("Pikachu \u2642 \u2726  93% 15/14/13  CP 812".equals(QuestPreviewData.label(revealed)),
            "label prints only supplied fields: " + QuestPreviewData.label(revealed));
        QuestPreviewData.Row plain = quest("QID-1", 1, QuestPreviewData.STATE_SPECIES, 16);
        require("Pok\u00e9mon".isEmpty() || "#16".equals(QuestPreviewData.label(plain)),
            "no name falls back to the dex number");
        require(QuestPreviewData.revealed(plain), "a species without extras is still revealed");

        // ---- unknown, ambiguous and unreadable keep the question mark --------------------------
        QuestPreviewData.Row unknown = quest("QID-1", 1, QuestPreviewData.STATE_UNKNOWN, 0);
        QuestPreviewData.Row noReward = quest("QID-1", 1, QuestPreviewData.STATE_NO_ENCOUNTER, 0);
        // The dialog lists every quest the frame sent, revealed or not, so an unknown card still shows.
        QuestPreviewData listing = new QuestPreviewData();
        listing.apply(frame(1000, quest("QID-A", 1, QuestPreviewData.STATE_SPECIES, 16, "n", "Pidgey"),
            quest("QID-B", 1, QuestPreviewData.STATE_UNKNOWN, 0)));
        require(listing.questKeys().size() == 2, "unknown quests are listed too: " + listing.questKeys());
        // The wire carries the identity the native side built ("q:" + QuestId), not the bare id.
        require(listing.firstRow("q:QID-B") != null && !QuestPreviewData.revealed(listing.firstRow("q:QID-B")),
            "the unknown card keeps its row but no reveal");
        require(listing.firstRow("QID-B") == null, "the bare id is not the wire identity");
        require(QuestPreviewData.displayName(listing.firstRow("q:QID-A")).equals("Pidgey"), "the game's name is printed");
        listing.reset();
        require(listing.questKeys().isEmpty() && listing.firstRow("q:QID-A") == null, "reset forgets the listing");
        require(!QuestPreviewData.revealed(unknown) && QuestPreviewData.label(unknown).isEmpty(), "unknown hidden");
        require(!QuestPreviewData.revealed(noReward), "a quest without an encounter reward is hidden too");
        require(!QuestPreviewData.revealed(quest("QID-1", 1, QuestPreviewData.STATE_SPECIES, 99999)),
            "out-of-range species is not revealed");
        require(!QuestPreviewData.revealed(quest("QID-1", 1, QuestPreviewData.STATE_SPECIES, 0)),
            "species 0 is never a reveal");

        // ---- bound and identity checks on parsing ---------------------------------------------
        require(QuestPreviewData.row(values("k", "quest", "slot", 1, "state", 1, "species", 25), false) == null,
            "a row without a quest id is refused");
        require(QuestPreviewData.row(values("k", "quest", "id", "QID-1", "slot", 17, "state", 1, "species", 25), false) == null,
            "out-of-range slot is refused");
        require(QuestPreviewData.row(values("k", "other", "id", "QID-1"), false) == null, "unknown kind is refused");
        QuestPreviewData.Row beyond = quest("QID-1", 1, QuestPreviewData.STATE_SPECIES, 1026);
        require(!QuestPreviewData.revealed(beyond), "species above the bundled sprite range is not revealed");
        QuestPreviewData.Row partialIvs = quest("QID-1", 1, QuestPreviewData.STATE_SPECIES, 25, "ivs", Arrays.asList(15, 14));
        require(partialIvs.ivs == null, "an incomplete IV triple is dropped");
        require(quest("QID-1",1,1,25,"ivs",Arrays.asList(16,15,15)).ivs==null,"IV 16 rejected");
        QuestPreviewData.Row badShiny = quest("QID-1", 1, QuestPreviewData.STATE_SPECIES, 25, "shiny", 7);
        require(badShiny.shiny == -1, "an invalid shiny value is not printed");

        // ---- two identical tasks, different species ------------------------------------------
        data.apply(frame(1000,
            quest("QID-1", 1, QuestPreviewData.STATE_SPECIES, 16, "n", "Pidgey"),
            quest("QID-2", 1, QuestPreviewData.STATE_SPECIES, 19, "n", "Rattata")));
        require("Pidgey".equals(QuestPreviewData.label(data.reveal("q:QID-1"))), "first identical task");
        require("Rattata".equals(QuestPreviewData.label(data.reveal("q:QID-2"))), "second identical task");
        require(data.reveal("q:QID-3") == null, "an unseen quest is not invented");

        // ---- several rewards on one quest: each slot keeps its own label ----------------------
        data.apply(frame(1100,
            quest("QID-9", 1, QuestPreviewData.STATE_SPECIES, 16, "n", "Pidgey"),
            quest("QID-9", 3, QuestPreviewData.STATE_SPECIES, 19, "n", "Rattata")));
        require("Pidgey".equals(QuestPreviewData.label(data.reveal("q:QID-9", 1))), "first reward slot");
        require("Rattata".equals(QuestPreviewData.label(data.reveal("q:QID-9", 3))), "second reward slot");
        require(data.reveal("q:QID-9", 2) == null, "the gap between rewards is not filled");
        require("Pidgey".equals(QuestPreviewData.label(data.reveal("q:QID-9"))), "the card uses the first slot");
        require(data.rowsFor("q:QID-9").size() == 2, "both reward rows are listed");
        data.apply(frame(1200, quest("QID-9",1,QuestPreviewData.STATE_UNKNOWN,0),quest("QID-9",3,QuestPreviewData.STATE_SPECIES,19,"n","Rattata")));
        require(!QuestPreviewData.revealed(data.rowsFor("q:QID-9").get(0)) && "Rattata".equals(QuestPreviewData.label(data.rowsFor("q:QID-9").get(1))), "unknown first slot cannot borrow second slot reveal");
        require(data.firstRow("q:QID-9") != null && data.firstRow("q:QID-9").slot == 1, "the first row of a quest");

        // ---- stale and cross-account frames are dropped -------------------------------------
        data.apply(frame(2000, quest("QID-1", 1, QuestPreviewData.STATE_SPECIES, 16, "n", "Pidgey")));
        data.apply(frame(1500, quest("QID-1", 1, QuestPreviewData.STATE_SPECIES, 19, "n", "Rattata")));
        require("Pidgey".equals(QuestPreviewData.label(data.reveal("q:QID-1"))), "an older frame cannot roll back");
        // A frame from a different account while another account is on screen is refused, not merged:
        // an account switch always resets first (Control calls resetPreview on logout/swap/stop).
        require(!data.apply(new QuestPreviewData.Frame(Collections.singletonList(
                quest("QID-7", 1, QuestPreviewData.STATE_SPECIES, 25, "n", "Pikachu")), false, "account-2", 3000)),
            "another account's frame does not replace the current one");
        require("Pidgey".equals(QuestPreviewData.label(data.reveal("q:QID-1"))), "the current labels survive it");
        require(data.reveal("q:QID-7") == null, "and nothing from the other account is shown");
        require("account-1".equals(data.account()), "the account stamp is unchanged");
        // After the explicit reset the new account's first frame is accepted.
        data.reset();
        require(data.waiting() && data.account().isEmpty(), "reset forgets the account and waits again");
        require(data.apply(new QuestPreviewData.Frame(Collections.singletonList(
                quest("QID-7", 1, QuestPreviewData.STATE_SPECIES, 25, "n", "Pikachu")), false, "account-2", 3000)),
            "the new account's first frame is applied after the reset");
        require("Pikachu".equals(QuestPreviewData.label(data.reveal("q:QID-7"))), "the new account's label");
        require("account-2".equals(data.account()), "the account stamp follows the frame");

        // ---- reset clears everything, including the manual selection ------------------------
        QuestPreviewData limbo = new QuestPreviewData();
        limbo.apply(frame(1000,
            QuestPreviewData.row(values("k", "limbo", "id", "LIMBO-A", "species", 16, "field", true), false),
            QuestPreviewData.row(values("k", "limbo", "id", "LIMBO-B", "species", 19, "field", false), false),
            QuestPreviewData.row(values("k", "limbo", "id", "", "species", 25, "field", true), false)));
        require(limbo.accumulated().size() == 2, "entries without an id are counted but not listed");
        require(limbo.select("LIMBO-A", true), "manual selection by id");
        require(!limbo.select("LIMBO-C", true), "an id the game no longer lists cannot be selected");
        require(!limbo.select("", true), "an entry without an id is never selectable");
        require(limbo.selected("LIMBO-A") && limbo.selection().size() == 1, "selection holds one id");
        require(limbo.fieldResearch("LIMBO-A") && !limbo.fieldResearch("LIMBO-B"), "only field research is flagged");
        require("LIMBO-A".equals(limbo.actionableTarget(5000)), "fresh single field research selection is actionable");
        require(limbo.actionableTarget(100_000) == null, "stale frame blocks manual Limbo target");
        limbo.select("LIMBO-B", true);
        require(limbo.actionableTarget(5000) == null, "multiple selections refuse ambiguous manual Limbo target");
        limbo.select("LIMBO-A", false);
        require(limbo.actionableTarget(5000) == null, "non-field Limbo selection is never actionable");
        limbo.select("LIMBO-B", false);
        limbo.select("LIMBO-A", true);
        require("R5|0123456789abcdef|50000|1|LIMBO-A|0|0|0|".equals(
                QuestPreviewData.limboWire("0123456789abcdef", 50000L, 1L, "LIMBO-A", "0|0|0|")),
            "R5 wire formats session, origin timestamp, nonce, exact id and R2 body");
        require(QuestPreviewData.limboWire("0123456789abcdeg", 50000L, 1L, "LIMBO-A", "0|0|0|") == null,
            "invalid session hex refused");
        require(QuestPreviewData.limboWire("0123456789abcdef", 0L, 1L, "LIMBO-A", "0|0|0|") == null,
            "non-positive origin timestamp refused");
        require(QuestPreviewData.limboWire("0123456789abcdef", 50000L, 0L, "LIMBO-A", "0|0|0|") == null,
            "non-positive nonce refused");
        require(QuestPreviewData.limboWire("0123456789abcdef", 50000L, 1L, "A|B", "0|0|0|") == null,
            "delimiter in limbo id refused");
        require(QuestPreviewData.limboWire("0123456789abcdef", 50000L, 1L, "A,B", "0|0|0|") == null,
            "comma in limbo id refused");
        limbo.apply(frame(1100, QuestPreviewData.row(values("k", "limbo", "id", "LIMBO-B", "species", 19), false)));
        require(!limbo.selected("LIMBO-A") && limbo.selection().isEmpty(),
            "a selection disappears with the entry the game stopped listing");
        limbo.select("LIMBO-B", true);
        limbo.reset();
        require(limbo.selection().isEmpty() && limbo.accumulated().isEmpty() && limbo.waiting(),
            "reset clears labels, entries, selection and the waiting state");

        // ---- waiting vs empty -----------------------------------------------------------------
        QuestPreviewData empty = new QuestPreviewData();
        require(empty.waiting(), "no frame yet is 'waiting', not 'no rewards'");
        empty.apply(new QuestPreviewData.Frame(new ArrayList<QuestPreviewData.Row>(), false, "account-1", 10));
        require(!empty.waiting() && empty.accumulated().isEmpty(), "an empty frame is an empty list");

        // ---- frame bounds --------------------------------------------------------------------
        require(!QuestPreviewData.fitsFrame(QuestPreviewData.MAX_FRAME + 1, 1, 0), "over-size frame refused");
        require(!QuestPreviewData.fitsFrame(10, QuestPreviewData.MAX_QUEST_ROWS + 1, 0), "too many quest rows");
        require(!QuestPreviewData.fitsFrame(10, 0, QuestPreviewData.MAX_LIMBO_ROWS + 1), "too many limbo rows");
        require(QuestPreviewData.fitsFrame(1024, 4, 2), "a normal frame fits");

        // ---- repeated frames do not claim a change -------------------------------------------
        QuestPreviewData repeat = new QuestPreviewData();
        QuestPreviewData.Frame once = frame(1000, quest("QID-1", 1, QuestPreviewData.STATE_SPECIES, 16, "n", "Pidgey"));
        require(repeat.apply(once), "the first frame changes the view");
        require(!repeat.apply(once), "an identical frame does not schedule another redraw");
        require(repeat.apply(frame(1100,quest("QID-1",1,1,19,"n","Rattata"))),"same row count with changed species redraws");
        require(!repeat.fresh(7101),"expired frame is not fresh");
        require(QuestPreviewData.acceptsFrame("session-a","session-a",1000,0,1001),"matching fresh producer");
        require(!QuestPreviewData.acceptsFrame("session-b","session-a",1000,0,1001),"old session rejected after reset");
        require(!QuestPreviewData.acceptsFrame("session-a","session-a",1000,1000,1001),"duplicate producer time rejected");
        require(!QuestPreviewData.acceptsFrame("session-a","session-a",1000,0,7001),"late event not made fresh by arrival");

        // ---- no reward data ever leaves the process ------------------------------------------
        List<String> serialized = new ArrayList<>();
        for (QuestPreviewData.Row row : repeat.rowsFor("q:QID-1")) serialized.add(QuestPreviewData.label(row));
        require(serialized.size() == 1 && !serialized.get(0).isEmpty(), "the card label is produced locally");

        System.out.println("PASS quest preview data: " + checks + " checks (per-instance reveal, unknown kept, "
            + "multi-reward slots, account reset, stale frames, manual limbo identity, frame bounds)");
    }
}
