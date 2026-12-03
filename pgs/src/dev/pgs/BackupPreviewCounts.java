package dev.pgs;

import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.HashMap;

/** Counts and internal write planning for a selected backup group. Counts expose no values or keys.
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
    /** For a validated preference group, compare the same numeric types that restore writes.
     * Overlay fractions are stored as float; other numeric preferences as int.
     * Invalid numbers remain invalid rather than being silently truncated.
     */
    static BackupPreviewCounts comparePreferenceGroup(Map<String, ?> current,
            Map<String, ?> incoming, Set<String> allowed, boolean overlayFractions) {
        return compare(current, normalizePreferenceGroup(incoming, overlayFractions), allowed);
    }
    /** Internal write plan, not a preview payload. Missing and unchanged keys are never written.
     * Caller must validate schema, freeze profile and recheck the confirmed snapshot before writing.
     */
    static Map<String,Object> planPreferenceWrites(Map<String, ?> current,
            Map<String, ?> incoming, Set<String> allowed, boolean overlayFractions,
            boolean overwriteConflicts) {
        Map<String,?> snapshot=new HashMap<>(Objects.requireNonNull(current));
        Map<String,Object> normalized=normalizePreferenceGroup(incoming, overlayFractions);
        Set<String> keys=new java.util.HashSet<>(Objects.requireNonNull(allowed));
        if (compare(snapshot,normalized,keys).invalid!=0)
            throw new IllegalArgumentException("Invalid preference group");
        Map<String,Object> writes=new HashMap<>();
        for (Map.Entry<String,Object> entry : normalized.entrySet()) {
            String key=entry.getKey();
            Object value=entry.getValue();
            if (!snapshot.containsKey(key) || (overwriteConflicts && !value.equals(snapshot.get(key))))
                writes.put(key,value);
        }
        return java.util.Collections.unmodifiableMap(writes);
    }
    private static Map<String,Object> normalizePreferenceGroup(Map<String, ?> incoming,
            boolean overlayFractions) {
        Objects.requireNonNull(incoming);
        Map<String,Object> normalized=new HashMap<>();
        for (Map.Entry<String,?> entry : incoming.entrySet()) {
            Object value=entry.getValue();
            if (value instanceof Number) {
                double n=((Number)value).doubleValue();
                if (overlayFractions) {
                    value=Double.isFinite(n)&&n>=0&&n<=1 ? Float.valueOf((float)n) : null;
                } else {
                    value=Double.isFinite(n)&&n>=Integer.MIN_VALUE&&n<=Integer.MAX_VALUE&&n==Math.rint(n)
                        ? Integer.valueOf((int)n) : null;
                }
            }
            normalized.put(entry.getKey(),value);
        }
        return normalized;
    }
    private static boolean scalar(Object value) {
        if (value instanceof Float) return Float.isFinite((Float)value);
        if (value instanceof Double) return Double.isFinite((Double)value);
        return value instanceof String || value instanceof Boolean ||
            value instanceof Integer || value instanceof Long;
    }
}
