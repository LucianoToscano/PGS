package dev.pgs;

import java.util.HashMap;
import java.util.Map;

/** Local preview only; no writes to inventory, no inferred IVs or ranks. */
final class NicknamePolicy {
    static final int MAX_LENGTH = 12; // conservative UTF-16 bound, never truncate a name
    private NicknamePolicy() {}

    private static boolean validText(String text, int max) {
        if (text == null || text.length() > max) return false;
        for (int i = 0; i < text.length();) {
            int cp = text.codePointAt(i);
            if (Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT
                    || (cp >= 0xD800 && cp <= 0xDFFF)) return false;
            i += Character.charCount(cp);
        }
        return true;
    }
    private static Integer integer(String raw, int low, int high) {
        if (raw == null || !raw.trim().matches("[0-9]{1,4}")) return null;
        int n = Integer.parseInt(raw.trim());
        return n >= low && n <= high ? n : null;
    }
    private static String level(String raw) {
        if (raw == null || !raw.trim().matches("[0-9]{1,2}([.,][05])?")) return null;
        double n = Double.parseDouble(raw.trim().replace(',', '.'));
        if (n < 1 || n > 51) return null;
        return n == (int)n ? Integer.toString((int)n) : Double.toString(n);
    }
    static String render(String pattern, String name, String ivs, String level, String rank) {
        if (!validText(pattern, 96) || !validText(name, 96)) return null;
        Map<String,String> values = new HashMap<>();
        if (!name.trim().isEmpty()) values.put("name", name.trim());
        String[] parts = ivs == null ? new String[0] : ivs.split("/", -1);
        if (parts.length == 3) {
            Integer a = integer(parts[0], 0, 15), d = integer(parts[1], 0, 15), s = integer(parts[2], 0, 15);
            if (a != null && d != null && s != null) {
                values.put("a", a.toString()); values.put("d", d.toString()); values.put("s", s.toString());
                values.put("iv", Integer.toString(Math.round(100f * (a + d + s) / 45f)));
            }
        }
        String lvl = level(level); if (lvl != null) values.put("lvl", lvl);
        Integer pvp = integer(rank, 1, 4096); if (pvp != null) values.put("rank", pvp.toString());
        StringBuilder output = new StringBuilder();
        for (int i = 0; i < pattern.length();) {
            char c = pattern.charAt(i);
            if (c == '{') {
                int end = pattern.indexOf('}', i + 1);
                if (end < 0) return null;
                String value = values.get(pattern.substring(i + 1, end));
                if (value == null) return null;
                output.append(value); i = end + 1;
            } else if (c == '}') return null;
            else { output.append(c); ++i; }
            if (output.length() > 96) return null;
        }
        String result = output.toString().trim();
        return !result.isEmpty() && validText(result, MAX_LENGTH) ? result : null;
    }
}
