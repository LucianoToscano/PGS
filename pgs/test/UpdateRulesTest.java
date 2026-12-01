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

        UpdateRules.InstallFallback fallback=new UpdateRules.InstallFallback();
        fallback.begin(); fallback.fail("v0.0.9",true);
        check(fallback.useDownloads("v0.0.9")&&!fallback.useDownloads("v0.1.0"),"blocked install fallback scoped to release");
        fallback.clear();fallback.begin();fallback.prompt();fallback.fail("v0.0.9",true);
        check(!fallback.useDownloads("v0.0.9"),"user cancellation after prompt does not force fallback");
        fallback.begin();fallback.fail("v0.0.9",false);
        check(!fallback.useDownloads("v0.0.9"),"storage/signature failures do not trigger manual fallback");
        fallback.begin();fallback.fail("v0.0.9",true);fallback.clear();
        check(!fallback.useDownloads("v0.0.9"),"clear after success");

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
        check(UpdateRules.CHECK_MS == 3_600_000L && UpdateRules.RETRY_MS == 1_800_000L, "check cadence");
        UpdateRules.CheckSchedule schedule = new UpdateRules.CheckSchedule();
        schedule.restore(0, UpdateRules.CHECK_MS, 0);
        check(!schedule.begin(0, false), "startup off defers first periodic check");
        check(schedule.begin(0, true), "startup or manual check bypasses local interval");
        check(!schedule.begin(0, true), "no concurrent manual check");
        schedule.finish(1_000, true, 0);
        check(schedule.autoWait(1_000) == 3_600_000 && schedule.manualWait(1_000) == 0, "one hour after success, manual immediately");
        check(!schedule.begin(3_600_999, false) && schedule.begin(3_601_000, false), "hourly automatic check");
        schedule.finish(3_602_000, false, 0);
        check(schedule.autoWait(3_602_000) == 1_800_000, "first failure waits 30 minutes");
        check(schedule.begin(3_602_001, true), "manual can retry local failure immediately");
        schedule.finish(3_603_000, false, 0);
        check(!schedule.begin(5_402_999, false) && schedule.begin(5_403_000, false), "retry after 30 minutes, not exponential");
        schedule.finish(5_404_000, false, 3_600_000);
        check(!schedule.begin(9_003_999, true) && schedule.begin(9_004_000, false), "longer server delay cannot be bypassed");
        schedule.finish(9_005_000, true, 0);
        check(schedule.autoWait(9_005_000) == 3_600_000, "success restores hourly cadence");
        check(UpdateRules.remaining(1_000, 1_800_000, 61_000) == 1_740_000, "persisted retry across restarts");
        check(UpdateRules.remaining(1_000, 1_800_000, 2_000_000) == 0, "expired persisted delay");
        check(UpdateRules.remaining(1_000, 1_800_000, 500) == 1_800_000, "clock moved backwards");
        schedule.restore(10_000, 1_740_000, 0);
        check(schedule.automaticWait(10_000, true, true) == 1_740_000, "startup shows preserved retry deadline");
        check(!schedule.beginAutomatic(10_000, true, true), "reopening does not bypass automatic failure retry");
        check(schedule.beginAutomatic(1_750_000, true, true), "startup retry runs once due");
        schedule.finish(1_750_001, true, 0);
        check(schedule.beginAutomatic(1_750_002, true, false), "fresh startup after success may check immediately");
        schedule.finish(1_750_003, true, 0);
        schedule.restore(10_000, 1_740_000, 600_000);
        check(!schedule.begin(609_999, true) && schedule.begin(610_000, true), "restored server delay blocks even startup");
        check(UpdateRules.serverDelayMillis("120", null, null, 0) == 120_000, "numeric Retry-After");
        check(UpdateRules.serverDelayMillis("Thu, 01 Jan 1970 00:02:00 GMT", null, null, 60_000) == 60_000, "date Retry-After");
        check(UpdateRules.serverDelayMillis("60", "0", "300", 100_000) == 200_000, "exhausted rate limit reset");
        check(UpdateRules.serverDelayMillis("invalid", "1", "300", 100_000) == 0, "ignore unrelated reset");
        check(UpdateRules.serverDelayMillis("0", "0", "1", 2000) == 0, "expired reset");
        System.out.println("UpdateRulesTest passed");
    }
}
