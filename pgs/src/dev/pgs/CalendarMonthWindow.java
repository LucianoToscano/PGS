package dev.pgs;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.TimeZone;
import java.util.Objects;

/** Calendar boundary and observed coverage only; never extrapolates missing history. */
final class CalendarMonthWindow {
    final long startMs, endMs, coveredMs;
    final boolean partial;
    private CalendarMonthWindow(long start, long end, long covered) {
        startMs=start; endMs=end; coveredMs=covered; partial=covered < end-start;
    }
    /** Call with a fixed profile time zone and a known continuous observation interval.
     * Unknown, reversed or future intervals contribute zero coverage.
     */
    static CalendarMonthWindow at(long now, TimeZone zone, long observedFrom, long observedTo) {
        if (now<=0) throw new IllegalArgumentException("Invalid time");
        Calendar c=new GregorianCalendar((TimeZone)Objects.requireNonNull(zone).clone());
        c.setTimeInMillis(now);
        c.set(Calendar.DAY_OF_MONTH,1);
        c.set(Calendar.HOUR_OF_DAY,0);
        c.set(Calendar.MINUTE,0);
        c.set(Calendar.SECOND,0);
        c.set(Calendar.MILLISECOND,0);
        long start=c.getTimeInMillis();
        long covered=0;
        if (observedFrom>0 && observedTo>=observedFrom && observedTo<=now) {
            covered=Math.max(0, observedTo-Math.max(start,observedFrom));
        }
        return new CalendarMonthWindow(start,now,covered);
    }

    /** Bounded per-profile monthly baseline. Stores only observed counter endpoints, not extrapolations. */
    static final class Accumulator {
        private String zoneId;
        private long firstAt, lastAt;
        private double[] first, last;
        private double earned, spent;
        private boolean dustComplete;

        void clear() {
            zoneId = null; first = last = null; firstAt = lastAt = 0;
            earned = spent = 0; dustComplete = false;
        }
        private static boolean valid(double[] v) {
            if (v == null || v.length != 7 || !(v[0] > 0)) return false;
            for (int i=0; i<v.length; i++) {
                if (Double.isNaN(v[i]) || Double.isInfinite(v[i])) return false;
                if (v[i] < 0 && !(i==6 && v[i]==-1)) return false;
            }
            return true;
        }
        private static boolean follows(double[] a, double[] b) {
            for (int i=0; i<6; i++) if (b[i] < a[i] - (i==4 ? 0.01 : 0.5)) return false;
            return true;
        }
        private boolean sameMonth(long now, TimeZone zone) {
            return last != null && now >= lastAt && zone.getID().equals(zoneId)
                && firstAt >= at(now, zone, 0, 0).startMs;
        }
        boolean record(long now, TimeZone zone, double[] reading) {
            if (now <= 0 || zone == null || !valid(reading)) return false;
            if (!sameMonth(now, zone) || !follows(last, reading)) {
                clear();
                zoneId = zone.getID(); firstAt = now; first = reading.clone();
                dustComplete = reading[6] >= 0;
            } else {
                if (reading[6] < 0 || last[6] < 0) dustComplete = false;
                else {
                    double diff = reading[6] - last[6];
                    if (diff > 0) earned += diff; else spent -= diff;
                    if (!Double.isFinite(earned) || !Double.isFinite(spent)) {
                        earned = spent = 0; dustComplete = false;
                    }
                }
            }
            last = reading.clone(); lastAt = now;
            return true;
        }
        long coveredMs(long now, TimeZone zone) {
            return sameMonth(now, zone) ? lastAt - firstAt : 0;
        }
        long updatedAt() { return lastAt; }
        boolean dustObserved() { return dustComplete && lastAt > firstAt; }
        double[] changes(long now, TimeZone zone) {
            if (!sameMonth(now, zone)) return null;
            double[] out = new double[8];
            for (int i=0; i<6; i++) out[i] = Math.max(0, last[i] - first[i]);
            out[6] = earned; out[7] = spent;
            return out;
        }
        String save() {
            if (last == null) return "";
            StringBuilder b = new StringBuilder(zoneId).append(';').append(firstAt)
                .append(';').append(lastAt).append(';').append(earned).append(';')
                .append(spent).append(';').append(dustComplete ? 1 : 0);
            for (double v : first) b.append(';').append(v);
            for (double v : last) b.append(';').append(v);
            return b.toString();
        }
        /** Reject malformed, future or stale month snapshots as a whole. */
        void load(String stored, long now, TimeZone zone) {
            clear();
            if (stored == null || stored.length() > 2048 || zone == null || now <= 0) return;
            String[] f = stored.split(";", -1);
            if (f.length != 20 || !zone.getID().equals(f[0])) return;
            try {
                long a = Long.parseLong(f[1]), b = Long.parseLong(f[2]);
                double e = Double.parseDouble(f[3]), s = Double.parseDouble(f[4]);
                if (a <= 0 || b < a || b > now || a < at(now, zone, 0, 0).startMs
                    || !Double.isFinite(e) || !Double.isFinite(s) || e < 0 || s < 0
                    || !("0".equals(f[5]) || "1".equals(f[5]))) return;
                double[] start = new double[7], end = new double[7];
                for (int i=0; i<7; i++) {
                    start[i] = Double.parseDouble(f[6+i]); end[i] = Double.parseDouble(f[13+i]);
                }
                if (!valid(start) || !valid(end) || !follows(start,end)) return;
                boolean dust = "1".equals(f[5]);
                if (dust && (start[6] < 0 || end[6] < 0)) return;
                zoneId = f[0]; firstAt = a; lastAt = b; first = start; last = end;
                earned = e; spent = s; dustComplete = dust;
            } catch (NumberFormatException ignored) { clear(); }
        }
    }
}
