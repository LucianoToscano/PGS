package dev.pgs;

public final class UpdateRulesTest {
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] args) {
        check(UpdateRules.newer("v0.3.7", "v0.3.6"), "patch release is newer");
        check(UpdateRules.newer("v0.4.0", "v0.3.9"), "minor release is newer");
        check(UpdateRules.newer("v1.0.0", "v0.9.9"), "major release is newer");
        check(UpdateRules.newer("v0.3.10", "v0.3.9"), "numbers compare as numbers, not text");
        check(!UpdateRules.newer("v0.3.6", "v0.3.6"), "same release is not newer");
        check(!UpdateRules.newer("v0.3.5", "v0.3.6"), "older release is not newer");
        check(UpdateRules.newer("v0.3.6", "v0.3.6-beta.1"), "a full release replaces its pre-release");
        check(!UpdateRules.newer("v0.3.6-beta.2", "v0.3.6"), "a pre-release does not replace the full release");
        check(!UpdateRules.newer("v0.3.6-beta.2", "v0.3.6-beta.1"), "pre-releases of one version are not ordered");
        check(!UpdateRules.newer("latest", "v0.3.6"), "an unreadable tag is never newer");
        check(!UpdateRules.newer("v0.3.7", "dev"), "an unreadable installed version never updates");
        check(!UpdateRules.newer(null, "v0.3.6"), "a missing tag is never newer");
        check("PGS.v0.0.1.apk".equals(UpdateRules.assetName(false, "v0.0.1")), "GitHub-normalized PGS versioned file");
        check("".equals(UpdateRules.assetName(false, "invalid")), "malformed version cannot choose an APK");
        check(UpdateRules.parse("0.3") == null && UpdateRules.parse("v0.3.6.1") == null && UpdateRules.parse("v0..6") == null, "malformed versions are rejected");
        check(UpdateRules.parse("v1234567.0.0") == null, "over-long numbers are rejected");

        String hash = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789ABCDEF";
        String list = hash + "  PGS.v0.0.1.apk\n" + "ff" + hash.substring(2) + " *PGS-Root.apk\n";
        check(hash.toLowerCase(java.util.Locale.US).equals(UpdateRules.checksum(list, "PGS.v0.0.1.apk")), "checksum is found and lower-cased");
        check(UpdateRules.checksum(list, "PGS-Root.apk").startsWith("ff"), "a starred name is accepted");
        check(UpdateRules.checksum(list, "PGS-Root-module.zip") == null, "an unlisted file has no checksum");
        check(UpdateRules.checksum(list + hash + "  PGS.v0.0.1.apk\n", "PGS.v0.0.1.apk") == null, "a file listed twice is rejected");
        check(UpdateRules.checksum("zz" + hash.substring(2) + "  PGS.v0.0.1.apk\n", "PGS.v0.0.1.apk") == null, "a non-hex checksum is rejected");
        check(UpdateRules.checksum(hash.substring(1) + "  PGS.v0.0.1.apk\n", "PGS.v0.0.1.apk") == null, "a short checksum is rejected");

        check(UpdateRules.trustedUrl("https://github.com/LucianoToscano/PGS/releases/download/v0.3.7/PGS.v0.0.1.apk"), "the release URL is trusted");
        check(!UpdateRules.trustedUrl("http://github.com/jpitty03/PGS/releases/download/v0.3.7/PGS.v0.0.1.apk"), "plain HTTP is refused");
        check(!UpdateRules.trustedUrl("https://github.com/someone/PGS/releases/download/v0.3.7/PGS.v0.0.1.apk"), "another repository is refused");
        check(!UpdateRules.trustedUrl(null), "a missing URL is refused");

        check(UpdateRules.sizeAllowed(186_207_943L) && !UpdateRules.sizeAllowed(0) && !UpdateRules.sizeAllowed(UpdateRules.MAX_BYTES + 1), "sizes are bounded");
        check("178 MB".equals(UpdateRules.megabytes(186_207_943L)) && "".equals(UpdateRules.megabytes(0)), "size label");
        check("PGS.v0.0.1.apk".equals(UpdateRules.assetName(false, "v0.0.1")) && "PGS-Root.apk".equals(UpdateRules.assetName(true, "v0.0.1")), "asset per build");
        String release = "https://github.com/LucianoToscano/PGS/releases";
        check((release + "/tag/v0.0.8").equals(UpdateRules.installedReleaseUrl("v0.0.8")), "exact installed release link");
        check((release + "/tag/v0.0.9").equals(UpdateRules.installedReleaseUrl("0.0.9")), "future version uses its own tag");
        check((release + "/tag/v0.0.9-beta.1").equals(UpdateRules.installedReleaseUrl("v0.0.9-beta.1")), "candidate link retains suffix");
        check(release.equals(UpdateRules.installedReleaseUrl("https://example.org")) && release.equals(UpdateRules.installedReleaseUrl(null)), "invalid version cannot inject an external URL");
        check(UpdateRules.CHECK_MS == 300_000L && UpdateRules.RETRY_MS == 60_000L, "check cadence");
        UpdateRules.CheckSchedule schedule = new UpdateRules.CheckSchedule();
        check(schedule.begin(0, false), "first automatic check");
        check(!schedule.begin(0, true), "no concurrent manual check");
        schedule.finish(1000, true, 0);
        check(!schedule.begin(60_999, true) && !schedule.begin(61_000, false), "manual cooldown and automatic interval");
        check(schedule.begin(61_000, true), "manual check after cooldown");
        schedule.finish(62_000, false, 0);
        check(!schedule.begin(121_999, true) && schedule.begin(122_000, false), "offline retry after one minute");
        schedule.finish(123_000, false, 0);
        check(!schedule.begin(242_999, true) && schedule.begin(243_000, true), "repeated failure backs off");
        schedule.finish(244_000, false, 900_000);
        check(!schedule.begin(1_143_999, true) && schedule.begin(1_144_000, false), "server delay cannot be bypassed");
        schedule.finish(1_145_000, true, 0);
        check(!schedule.begin(1_444_999, false) && schedule.begin(1_445_000, false), "successful check restores five-minute cadence");
        schedule.finish(1_446_000, false, 0);
        check(schedule.manualWait(1_446_000) == 60_000, "success resets backoff");
        check(UpdateRules.serverDelayMillis("120", null, null, 0) == 120_000, "numeric Retry-After");
        check(UpdateRules.serverDelayMillis("Thu, 01 Jan 1970 00:02:00 GMT", null, null, 60_000) == 60_000, "date Retry-After");
        check(UpdateRules.serverDelayMillis("60", "0", "300", 100_000) == 200_000, "exhausted rate limit reset");
        check(UpdateRules.serverDelayMillis("invalid", "1", "300", 100_000) == 0, "ignore unrelated reset");
        check(UpdateRules.serverDelayMillis("0", "0", "1", 2000) == 0, "expired reset");
        System.out.println("UpdateRulesTest passed");
    }
}
