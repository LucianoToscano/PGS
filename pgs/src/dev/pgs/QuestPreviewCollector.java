package dev.pgs;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Turns the native research-preview frame into {@link QuestPreviewData}.
 *
 * <p>Split out of {@link ResearchSettings} so the parsing rules live next to the model they feed and
 * stay small: the frame is bounded ({@link QuestPreviewData#fitsFrame}), a frame that does not parse is
 * refused whole, and nothing here can log, persist or transmit quest ids.
 */
final class QuestPreviewCollector {
    private QuestPreviewCollector() {}

    /**
     * Parses one frame. Returns null when the text is not a usable frame (the caller keeps whatever is
     * already shown rather than replacing a good list with a broken one).
     */
    static QuestPreviewData.Frame parse(String detail, String account, String session, long previous, long now) {
        if (detail == null || detail.isEmpty() || detail.length() > QuestPreviewData.MAX_FRAME) return null;
        int bytes=detail.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        try {
            JSONObject frame = new JSONObject(detail);
            if (frame.optInt("v", 0) != 2) return null;
            long at=frame.optLong("at",0);
            if (!QuestPreviewData.acceptsFrame(session,frame.optString("session",""),at,previous,now)) return null;
            JSONArray rows = frame.optJSONArray("rows");
            if (rows == null || rows.length() > QuestPreviewData.MAX_ROWS) return null;
            java.util.Set<String> keys=new java.util.HashSet<>();
            List<QuestPreviewData.Row> out = new ArrayList<>();
            int quests = 0, limbo = 0;
            for (int i = 0; i < rows.length() && out.size() < QuestPreviewData.MAX_ROWS; i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null) return null;
                QuestPreviewData.Row parsed = QuestPreviewData.row(new JsonValues(row), frame.optBoolean("truncated", false));
                if (parsed == null) return null;
                String key=parsed.limbo ? "l:"+parsed.limboId : QuestPreviewData.questKey(parsed.key,parsed.slot);
                if ((!parsed.limbo || !parsed.limboId.isEmpty()) && !keys.add(key)) return null;
                if (parsed.limbo) { if (++limbo > QuestPreviewData.MAX_LIMBO_ROWS) break; }
                else if (++quests > QuestPreviewData.MAX_QUEST_ROWS) break;
                out.add(parsed);
            }
            if (limbo > QuestPreviewData.MAX_LIMBO_ROWS || quests > QuestPreviewData.MAX_QUEST_ROWS) return null;
            if (!QuestPreviewData.fitsFrame(bytes, quests, limbo)) return null;
            return new QuestPreviewData.Frame(out, frame.optBoolean("truncated", false), account, at);
        } catch (Exception invalid) {
            return null;
        }
    }

    /**
     * Parses the diagnostics line: bounded counters plus a one-line reason. Returns null when it is not a
     * usable diagnostics object, so the panel simply shows no line instead of a broken one.
     */
    static QuestPreviewData.Diagnostics parseDiagnostics(String detail) {
        if (detail == null || detail.isEmpty() || detail.length() > 1024) return null;
        try {
            JSONObject d = new JSONObject(detail);
            if (d.optInt("v", 0) != 1) return null;
            return new QuestPreviewData.Diagnostics(
                d.optInt("scans", 0), d.optInt("failed", 0), d.optInt("quests", 0), d.optInt("field", 0),
                d.optInt("encounter", 0), d.optInt("named", 0), d.optInt("unknown", 0),
                d.optInt("rows", 0), d.optInt("limbo", 0), d.optString("reason", ""));
        } catch (Exception invalid) {
            return null;
        }
    }

    /**
     * Reads a JSON value by name, mapping JSON null and {@code JSONObject.NULL} to null and a JSON
     * array to a plain {@code List}, which is all the model's value reader accepts.
     */
    private static final class JsonValues implements QuestPreviewData.Values {
        private final JSONObject row;
        JsonValues(JSONObject row) { this.row = row; }
        public Object get(String name) {
            Object value = row.opt(name);
            if (value == null || value == JSONObject.NULL) return null;
            if (value instanceof JSONArray) {
                JSONArray array = (JSONArray) value;
                List<Object> list = new ArrayList<>(array.length());
                for (int i = 0; i < array.length(); i++) list.add(array.opt(i));
                return list;
            }
            return value;
        }
    }
}
