package dev.pgs;

import java.util.Map;
import java.util.Set;
import java.util.Objects;

/** Read-only counts for a selected backup group. No values or keys are returned.
 * The caller must validate the backup schema and choose the destination profile first.
 * A missing incoming key never requests deletion. Conflicts require explicit consent.
 */
final class BackupPreviewCounts {
    final int added, unchanged, conflicts, invalid;
    private BackupPreviewCounts(int a, int u, int c, int i) {
        added=a; unchanged=u; conflicts=c; invalid=i;
    }
    static BackupPreviewCounts compare(Map<String, ?> current,
            Map<String, ?> incoming, Set<String> allowed) {
        Objects.requireNonNull(current); Objects.requireNonNull(incoming);
        Objects.requireNonNull(allowed);
        int a=0,u=0,c=0,i=0;
        for (Map.Entry<String, ?> entry : incoming.entrySet()) {
            String key=entry.getKey();
            Object value=entry.getValue();
            if (key==null || !allowed.contains(key) || !scalar(value)) { i++; continue; }
            if (!current.containsKey(key)) { a++; continue; }
            Object old=current.get(key);
            if (!scalar(old) || !old.getClass().equals(value.getClass())) { i++; continue; }
            if (old.equals(value)) u++; else c++;
        }
        return new BackupPreviewCounts(a,u,c,i);
    }
    private static boolean scalar(Object value) {
        if (value instanceof Float) return Float.isFinite((Float)value);
        if (value instanceof Double) return Double.isFinite((Double)value);
        return value instanceof String || value instanceof Boolean ||
            value instanceof Integer || value instanceof Long;
    }
}
