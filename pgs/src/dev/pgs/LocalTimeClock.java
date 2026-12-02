package dev.pgs;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/** UI-independent local clock. Geographic boundaries are offline; DST rules come from Android. */
final class LocalTimeClock {
    private static final Set<String> AVAILABLE = new HashSet<>(Arrays.asList(TimeZone.getAvailableIDs()));

    /** The zone ID this device knows for {@code zone}, or null. Older Android data only knows Nuuk by its former name. */
    static String known(String zone) { return known(zone, AVAILABLE); }
    static String known(String zone, Set<String> available) {
        if (zone == null) return null;
        if (available.contains(zone)) return zone;
        if (zone.equals("America/Nuuk") && available.contains("America/Godthab")) return "America/Godthab";
        return null;
    }
    private String zoneId;
    private Locale locale;
    private boolean use24;
    private long minute = Long.MIN_VALUE;
    private SimpleDateFormat formatter;
    private String text = "--:--";

    String label(double latitude, double longitude, long now, boolean twentyFourHour, Locale language) {
        final String zone;
        try { zone = known(TimeZoneLookup.zoneId(latitude, longitude)); }
        catch (IllegalArgumentException invalid) { return "--:--"; }
        // TimeZone silently returns GMT for unknown IDs. Never show a convincing wrong clock.
        if (zone == null) return "--:--";
        if (!zone.equals(zoneId) || !language.equals(locale) || use24 != twentyFourHour) {
            zoneId = zone; locale = language; use24 = twentyFourHour;
            formatter = new SimpleDateFormat(use24 ? "HH:mm z" : "h:mm a z", locale);
            formatter.setTimeZone(TimeZone.getTimeZone(zone));
            minute = Long.MIN_VALUE;
        }
        long currentMinute = Math.floorDiv(now, 60000L);
        if (currentMinute != minute) {
            text = formatter.format(new Date(now));
            minute = currentMinute;
        }
        return text;
    }

    /** Date, time and current UTC offset at {@code now}, e.g. "Fri, Nov 20 · 9:00 PM · UTC+9". */
    static String dateTime(TimeZone zone, long now, boolean twentyFourHour) {
        return dateTime(zone,now,twentyFourHour,Locale.US);
    }
    static String dateTime(TimeZone zone,long now,boolean twentyFourHour,Locale language) {
        SimpleDateFormat format = new SimpleDateFormat(twentyFourHour ? "EEE, MMM d · HH:mm" : "EEE, MMM d · h:mm a", language);
        format.setTimeZone(zone);
        return format.format(new Date(now)) + " · " + offset(zone.getOffset(now));
    }

    /** The same label for coordinates, or null when their zone is unknown on this device. */
    static String dateTime(double latitude, double longitude, long now, boolean twentyFourHour) {
        return dateTime(latitude,longitude,now,twentyFourHour,Locale.US);
    }
    static String dateTime(double latitude,double longitude,long now,boolean twentyFourHour,Locale language) {
        final String zone;
        try { zone = known(TimeZoneLookup.zoneId(latitude, longitude)); }
        catch (IllegalArgumentException invalid) { return null; }
        if (zone == null) return null;
        return dateTime(TimeZone.getTimeZone(zone), now, twentyFourHour,language);
    }

    /** Local clock minute for sorting, -1 when the device has no verified zone. */
    static int localMinute(double latitude,double longitude,long now){
        final String zone;
        try{zone=known(TimeZoneLookup.zoneId(latitude,longitude));}
        catch(IllegalArgumentException invalid){return -1;}
        if(zone==null)return -1;
        return (int)Math.floorMod(Math.floorDiv(now+(long)TimeZone.getTimeZone(zone).getOffset(now),60000L),1440L);
    }
    static boolean hours24(int format,boolean device){return format==1||format!=2&&device;}
    static String utcOffsetAt(double latitude,double longitude,long now){
        final String zone;
        try{zone=known(TimeZoneLookup.zoneId(latitude,longitude));}
        catch(IllegalArgumentException invalid){return null;}
        return zone==null?null:offset(TimeZone.getTimeZone(zone).getOffset(now));
    }
    static String offset(int ms) {
        int minutes = Math.abs(ms) / 60000;
        String label = "UTC" + (ms < 0 ? "-" : "+") + minutes / 60;
        return minutes % 60 == 0 ? label : label + String.format(Locale.US, ":%02d", minutes % 60);
    }
}
