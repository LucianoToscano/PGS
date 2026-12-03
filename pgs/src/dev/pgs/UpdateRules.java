package dev.pgs;

import java.util.Locale;

/** The updater's decisions, kept free of Android so they can be tested on their own. */
final class UpdateRules {
    private UpdateRules() {}

    /** Automatic foreground checks and retries; manual checks bypass only the local cadence. */
    static final long CHECK_MS = 60 * 60_000L, RETRY_MS = 30 * 60_000L;

    /** Fallback is scoped to one release and only to a failed install before any user prompt. */
    static final class InstallFallback {
        private String fallbackTag="";
        private boolean prompted;
        synchronized void begin(){prompted=false;}
        synchronized void prompt(){prompted=true;}
        synchronized void fail(String tag, boolean blockedOrAborted){
            if(blockedOrAborted&&!prompted&&parse(tag)!=null)fallbackTag=tag;
        }
        synchronized boolean useDownloads(String tag){return tag!=null&&!fallbackTag.isEmpty()&&fallbackTag.equals(tag);}
        synchronized void clear(){fallbackTag="";prompted=false;}
    }

    /** Monotonic-clock scheduling; access under the caller's lock. No overlapping requests. */
    static final class CheckSchedule {
        private long nextAuto, nextAllowed;
        private boolean inFlight;
        void restore(long now, long autoDelay, long serverDelay) {
            if (inFlight) throw new IllegalStateException("Check in progress");
            nextAuto = deadline(now, Math.max(0, autoDelay));
            nextAllowed = deadline(now, Math.max(0, serverDelay));
        }
        boolean begin(long now, boolean manualOrStartup) {
            if (inFlight || now < nextAllowed || (!manualOrStartup && now < nextAuto)) return false;
            inFlight = true;
            return true;
        }
        boolean beginAutomatic(long now, boolean startup, boolean retryPending) {
            return begin(now, startup && !retryPending);
        }
        long automaticWait(long now, boolean startup, boolean retryPending) {
            return startup && !retryPending ? manualWait(now) : autoWait(now);
        }
        void finish(long now, boolean success, long serverDelay) {
            if (!inFlight) throw new IllegalStateException("No check in progress");
            inFlight = false;
            nextAllowed = deadline(now, Math.max(0, serverDelay));
            nextAuto = deadline(now, Math.max(success ? CHECK_MS : RETRY_MS, Math.max(0, serverDelay)));
        }
        long manualWait(long now) { return Math.max(0, nextAllowed - now); }
        long autoWait(long now) { return Math.max(manualWait(now), Math.max(0, nextAuto - now)); }
    }

    static long remaining(long savedWall, long delay, long wallNow) {
        if (savedWall <= 0 || delay <= 0) return 0;
        // A backwards wall-clock adjustment must not extend a delay beyond the original duration.
        if (wallNow <= savedWall) return delay;
        return Math.max(0, delay - (wallNow - savedWall));
    }

    private static long deadline(long now, long delay) {
        return delay > Long.MAX_VALUE - now ? Long.MAX_VALUE : now + delay;
    }

    private static long secondsMillis(String value) {
        if (value == null || !value.trim().matches("[0-9]+")) return -1;
        try {
            long seconds = Long.parseLong(value.trim());
            return seconds > Long.MAX_VALUE / 1000L ? Long.MAX_VALUE : seconds * 1000L;
        } catch (NumberFormatException tooLarge) { return Long.MAX_VALUE; }
    }

    /** Retry-After supports seconds or an HTTP date; exhausted API quota supplies an epoch reset. */
    static long serverDelayMillis(String retryAfter, String remaining, String reset, long wallNow) {
        long parsedSeconds = secondsMillis(retryAfter);
        long wait = Math.max(0, parsedSeconds);
        if (retryAfter != null && parsedSeconds < 0) {
            java.text.SimpleDateFormat parser = new java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US);
            parser.setLenient(false);
            java.text.ParsePosition position = new java.text.ParsePosition(0);
            String value = retryAfter.trim();
            java.util.Date parsed = parser.parse(value, position);
            if (parsed != null && position.getIndex() == value.length() && parsed.getTime() > wallNow)
                wait = Math.max(wait, parsed.getTime() - wallNow);
        }
        if (remaining != null && "0".equals(remaining.trim())) {
            long resetMs = secondsMillis(reset);
            if (resetMs > wallNow) wait = Math.max(wait, resetMs - wallNow);
        }
        return wait;
    }
    /** The largest update accepted, and the free space kept beyond the download itself. */
    static final long MAX_BYTES = 600L * 1024 * 1024, SPARE_BYTES = 64L * 1024 * 1024;

    /**
     * The numbers of a release tag such as "v0.3.6" or "0.3.6-beta.1" (the suffix is ignored), or null
     * when it is not three dot-separated numbers.
     */
    static int[] parse(String tag) {
        if (tag == null) return null;
        String text = tag.trim();
        if (text.startsWith("v") || text.startsWith("V")) text = text.substring(1);
        int dash = text.indexOf('-');
        if (dash >= 0) text = text.substring(0, dash);
        String[] parts = text.split("\\.", -1);
        if (parts.length != 3) return null;
        int[] numbers = new int[3];
        for (int i = 0; i < 3; i++) {
            if (parts[i].isEmpty() || parts[i].length() > 6) return null;
            for (int c = 0; c < parts[i].length(); c++) if (!Character.isDigit(parts[i].charAt(c))) return null;
            numbers[i] = Integer.parseInt(parts[i]);
        }
        return numbers;
    }

    /** True when {@code latest} is a later release than {@code installed}; false when either is unreadable. */
    static boolean newer(String latest, String installed) {
        int[] a = parse(latest), b = parse(installed);
        if (a == null || b == null) return false;
        for (int i = 0; i < 3; i++) if (a[i] != b[i]) return a[i] > b[i];
        // The same numbers: a full release replaces a pre-release of it, nothing else does.
        return installed.indexOf('-') >= 0 && latest.indexOf('-') < 0;
    }

    /** The settings version is a direct link to the installed release, even if a newer one exists. */
    static String installedReleaseUrl(String installed) {
        final String base = "https://github.com/LucianoToscano/PGS/releases";
        if (installed == null) return base;
        String tag = installed.trim();
        if (!tag.matches("[vV]?[0-9]{1,6}\\.[0-9]{1,6}\\.[0-9]{1,6}(?:-[A-Za-z0-9.-]+)?")) return base;
        if (tag.startsWith("v") || tag.startsWith("V")) tag = tag.substring(1);
        return base + "/tag/v" + tag;
    }

    /** GitHub Release assets normalize spaces to dots; Android package stays unchanged. */
    static String assetName(boolean rooted, String tag) {
        if (rooted) return "PGS-Root.apk";
        return parse(tag) == null ? "" : "PGS." + tag + ".apk";
    }

    /**
     * The SHA-256 of {@code file} from a checksum list ("<64 hex>  <name>" per line, a leading '*' on the
     * name allowed), lower case, or null when the list does not name it exactly once.
     */
    static String checksum(String list, String file) {
        if (list == null || file == null) return null;
        String found = null;
        for (String line : list.split("\n")) {
            String row = line.trim();
            int gap = row.indexOf(' ');
            if (gap != 64) continue;
            String hash = row.substring(0, 64).toLowerCase(Locale.US), name = row.substring(64).trim();
            if (name.startsWith("*")) name = name.substring(1);
            if (!name.equals(file)) continue;
            for (int i = 0; i < 64; i++) if (Character.digit(hash.charAt(i), 16) < 0) return null;
            if (found != null) return null;
            found = hash;
        }
        return found;
    }

    /** Only release files served by GitHub over HTTPS are downloaded. */
    static boolean trustedUrl(String url) {
        return url != null && url.startsWith("https://github.com/LucianoToscano/PGS/releases/download/");
    }

    static boolean sizeAllowed(long bytes) { return bytes > 0 && bytes <= MAX_BYTES; }

    /** "186 MB" for the menu row. */
    static String megabytes(long bytes) {
        return bytes <= 0 ? "" : Math.max(1, Math.round(bytes / (1024.0 * 1024.0))) + " MB";
    }
}
