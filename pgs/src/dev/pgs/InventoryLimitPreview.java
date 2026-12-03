package dev.pgs;

/** Read-only candidate calculation. Never issues a discard or retries an old snapshot. */
final class InventoryLimitPreview {
    private InventoryLimitPreview() {}
    static int excess(int observed, int maximum, int protectedCount, boolean fresh) {
        if (!fresh || observed < 0 || maximum < 0 || protectedCount < 0 || protectedCount > observed)
            return 0;
        return Math.min(Math.max(0, observed - maximum), observed - protectedCount);
    }
}
