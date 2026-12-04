package dev.pgs;
/** Observed monotonic callback rate, not configured FPS or proof of rendered game FPS. */
final class ObservedFrameRate {
    private long first = -1, last = -1;
    private int intervals;
    private static final long GAP_NS = 2_000_000_000L;
    void reset() { first = last = -1; intervals = 0; }
    void frame(long nanos) {
        if (nanos < 0) { reset(); return; }
        if (last < 0 || nanos <= last || nanos - last > GAP_NS || intervals >= 120) {
            reset(); first = last = nanos; return;
        }
        last = nanos; intervals++;
    }
    double observed(long now) {
        if (intervals < 2 || now < last || now - last > GAP_NS || last <= first)
            return Double.NaN;
        return intervals * 1_000_000_000.0 / (last - first);
    }
}
