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
}
