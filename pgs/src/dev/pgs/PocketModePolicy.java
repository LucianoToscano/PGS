package dev.pgs;

/** Pure, fail-open proximity policy. An accidental brush must not black out the display. */
final class PocketModePolicy {
    static final long NEAR_DELAY_MS = 500L;
    private long nearSince = -1L;
    private boolean dismissed;

    static int addedUiFlags(int previous, int requested) { return requested & ~previous; }
    static int restoreUiFlags(int current, int added) { return current & ~added; }

    void reset() { nearSince = -1L; dismissed = false; }
    void sample(float distance, float maxRange, long now) {
        if (now < 0 || !Float.isFinite(distance) || !Float.isFinite(maxRange)
                || distance < 0f || maxRange <= 0f || distance >= maxRange) {
            reset();
            return;
        }
        if (nearSince < 0L || now < nearSince) nearSince = now;
    }
    boolean shouldDim(long now) {
        return nearSince >= 0L && now >= nearSince && now - nearSince >= NEAR_DELAY_MS && !dismissed;
    }
    void dismiss() { if (nearSince >= 0L) dismissed = true; }
}
