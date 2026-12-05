package dev.pgs;

public final class SessionStatsHistoryTest {
    static int checks;
    static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }
    static void near(double expected, double actual, String what) { check(Math.abs(expected - actual) < 1e-6, what + ": " + expected + " != " + actual); }
    static double[] v(double xp, double caught, double seen, double stops, double km, double hatched, double dust) {
        return new double[]{xp, caught, seen, stops, km, hatched, dust};
    }
    static double[] v(double xp, double caught, double seen, double stops, double km, double hatched) {
        return v(xp, caught, seen, stops, km, hatched, -1);
    }

    public static void main(String[] args) {
        check(SessionStatsHistory.quotaBand(0, 100, true, true, true) == SessionStatsHistory.QuotaBand.BELOW, "known zero");
        check(SessionStatsHistory.quotaBand(79, 100, true, true, true) == SessionStatsHistory.QuotaBand.BELOW, "below 80");
        check(SessionStatsHistory.quotaBand(80, 100, true, true, true) == SessionStatsHistory.QuotaBand.NEAR, "at 80");
        check(SessionStatsHistory.quotaBand(89, 100, true, true, true) == SessionStatsHistory.QuotaBand.NEAR, "below 90");
        check(SessionStatsHistory.quotaBand(90, 100, true, true, true) == SessionStatsHistory.QuotaBand.VERY_NEAR, "at 90");
        check(SessionStatsHistory.quotaBand(100, 100, true, true, true) == SessionStatsHistory.QuotaBand.REACHED, "at quota");
        check(SessionStatsHistory.quotaBand(101, 100, true, true, true) == SessionStatsHistory.QuotaBand.REACHED, "over quota");
        check(SessionStatsHistory.quotaBand(99, 100, false, true, true) == SessionStatsHistory.QuotaBand.UNKNOWN, "unverified or stale rule");
        check(SessionStatsHistory.quotaBand(99, 100, true, false, true) == SessionStatsHistory.QuotaBand.UNKNOWN, "partial or stale count");
        check(SessionStatsHistory.quotaBand(99, 100, true, true, false) == SessionStatsHistory.QuotaBand.UNKNOWN, "other account, action or window");
        check(SessionStatsHistory.quotaBand(-1, 100, true, true, true) == SessionStatsHistory.QuotaBand.UNKNOWN, "missing count");
        check(SessionStatsHistory.quotaBand(0, 0, true, true, true) == SessionStatsHistory.QuotaBand.UNKNOWN, "no positive quota");
        check(SessionStatsHistory.quotaBand(1, 3, true, true, true) == SessionStatsHistory.QuotaBand.BELOW, "small quota");
        check(SessionStatsHistory.quotaBand(8, 11, true, true, true) == SessionStatsHistory.QuotaBand.BELOW, "fractional 80 rounded up");
        check(SessionStatsHistory.quotaBand(9, 11, true, true, true) == SessionStatsHistory.QuotaBand.NEAR, "fractional 80 crossed");
        check(SessionStatsHistory.quotaBand(10, 11, true, true, true) == SessionStatsHistory.QuotaBand.VERY_NEAR, "fractional 90 crossed");
        check(SessionStatsHistory.quotaBand(Long.MAX_VALUE - 1, Long.MAX_VALUE, true, true, true) == SessionStatsHistory.QuotaBand.VERY_NEAR, "no overflow");
        check(SessionStatsHistory.quotaBand(Long.MAX_VALUE, Long.MAX_VALUE, true, true, true) == SessionStatsHistory.QuotaBand.REACHED, "max quota");

        final long MIN = 60_000L, T0 = 1_795_000_000_000L;
        SessionStatsHistory h = new SessionStatsHistory();
        check(h.change(SessionStatsHistory.HOUR_MS) == null, "no reading yet");
        check(!h.record(T0, v(0, 0, 0, 0, 0, 0)), "an empty proto is not a reading");
        check(!h.record(T0, new double[]{1, 2}), "wrong shape");
        check(!h.record(T0, v(100, Double.NaN, 0, 0, 0, 0)), "NaN");
        check(!h.record(T0, v(100, 0, 0, 0, 0, 0, -5)), "a balance below -1");

        // One reading a minute for 3 hours: +100 XP, +1 catch, +2 seen, +0.01 km and +100 stardust a minute.
        for (int m = 0; m <= 180; m++)
            check(h.record(T0 + m * MIN, v(1_000_000 + 100.0 * m, 5000 + m, 8000 + 2 * m, 3000 + m / 10, 1234.5 + 0.01 * m, 700, 50_000 + 100.0 * m)), "record " + m);
        SessionStatsHistory.Change hour = h.change(SessionStatsHistory.HOUR_MS);
        near(6000, hour.get(SessionStatsHistory.XP), "hour XP");
        near(60, hour.get(SessionStatsHistory.CAUGHT), "hour caught");
        near(120, hour.get(SessionStatsHistory.SEEN), "hour seen");
        near(0.6, hour.get(SessionStatsHistory.KM), "hour km");
        near(0, hour.get(SessionStatsHistory.HATCHED), "hour hatched");
        near(6000, hour.get(SessionStatsHistory.DUST), "hour stardust earned");
        near(0, hour.get(SessionStatsHistory.DUST_SPENT), "nothing spent");
        check(hour.coveredMs == SessionStatsHistory.HOUR_MS, "hour fully covered");
        // Only 3 hours known: the day reports the change since the first reading and says so.
        SessionStatsHistory.Change day = h.change(SessionStatsHistory.DAY_MS);
        near(18000, day.get(SessionStatsHistory.XP), "day XP since first reading");
        check(day.coveredMs == 180 * MIN, "day covers 3 h");

        // Clipboard projection has only relative coverage and fixed aggregate fields.
        String[] labels = {"XP", "dust", "caught", "seen", "stops", "km", "hatched"};
        String exported = SessionStatsHistory.exportSummary(day, SessionStatsHistory.DAY_MS, "Stats", "24 h", labels);
        check(exported.contains("180/1440 min"), "partial window is explicit");
        check(!exported.contains(Long.toString(day.updatedAt)), "no absolute time");
        check(exported.contains("dust: ≈18,000"), "dust marked as an estimate");
        check(SessionStatsHistory.exportSummary(null, SessionStatsHistory.HOUR_MS, "Stats", "1 h", labels) == null, "no empty copy");
        check(SessionStatsHistory.exportSummary(new SessionStatsHistory.Change(new double[8], 0, T0),
            SessionStatsHistory.HOUR_MS, "Stats", "1 h", labels) == null, "no uncovered copy");
        double[] source = new double[8]; source[0] = 5;
        SessionStatsHistory.Change snapshot = new SessionStatsHistory.Change(source, MIN, T0);
        source[0] = 10;
        check(snapshot.get(SessionStatsHistory.XP) == 5, "snapshot independent of source array");
        String missing = SessionStatsHistory.exportSummary(snapshot, SessionStatsHistory.HOUR_MS, "Stats", "1 h", labels);
        check(missing.contains("dust: –"), "unknown dust not zero");
        check(!missing.contains(Long.toString(T0)), "timestamp absent");

        // Spending 10,000 stardust on a power-up counts as spent, not as negative earnings; earning resumes.
        check(h.record(T0 + 181 * MIN, v(1_018_100, 5181, 8362, 3018, 1236.31, 700, 68_100 - 10_000)), "power-up");
        check(h.record(T0 + 182 * MIN, v(1_018_200, 5182, 8364, 3018, 1236.32, 701, 58_100 + 100)), "record 182");
        // The reading nets that minute's +100 against the 10,000 spent.
        near(9_900, h.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.DUST_SPENT), "spent");
        near(5900, h.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.DUST), "earned keeps its pace");
        near(6000, h.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.XP), "interpolated hour XP");
        near(1, h.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.HATCHED), "hatched counted");
        // A reading without the balance neither earns nor spends, and the next one compares with the last known.
        check(h.record(T0 + 183 * MIN, v(1_018_300, 5183, 8366, 3018, 1236.33, 701)), "no balance");
        check(h.record(T0 + 184 * MIN, v(1_018_400, 5184, 8368, 3018, 1236.34, 701, 58_400)), "balance again");
        near(5900, h.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.DUST), "earned across a missing balance");

        // Save and load keep the numbers; the rounded km does not look like a reset afterwards.
        String saved = h.save();
        SessionStatsHistory r = new SessionStatsHistory();
        r.load(saved, T0 + 184 * MIN);
        near(6000, r.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.XP), "reloaded hour XP");
        near(9_900, r.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.DUST_SPENT), "reloaded spent");
        check(r.record(T0 + 185 * MIN, v(1_018_500, 5185, 8370, 3018, 1236.3496, 701, 58_500)), "km a hair lower is fine");
        near(6000, r.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.XP), "hour after reload (steady 100 XP a minute)");
        near(5900, r.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.DUST), "stardust after reload (the power-up minute earned nothing)");
        check(r.size() > 0, "history kept");

        // History saved before stardust was tracked still loads, with no stardust history.
        SessionStatsHistory old = new SessionStatsHistory();
        old.load((T0) + ":1000;1;2;3;4.5;6|" + (T0 + 10 * MIN) + ":2000;2;3;3;4.6;6", T0 + 10 * MIN);
        near(1000, old.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.XP), "old format XP");
        check(old.record(T0 + 11 * MIN, v(2100, 2, 3, 3, 4.6, 6, 900)), "first balance after old format");
        near(0, old.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.DUST), "first balance earns nothing");
        check(!old.change(SessionStatsHistory.HOUR_MS).dustObserved, "unknown legacy baseline remains unknown");

        // A counter going down (another account) starts the history again.
        check(r.record(T0 + 186 * MIN, v(50_000, 10, 20, 5, 3, 1, 100)), "other account reading");
        near(0, r.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.XP), "fresh history");
        near(0, r.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.DUST), "fresh stardust");
        check(r.change(SessionStatsHistory.DAY_MS).coveredMs == 0, "nothing covered yet");

        // A day later the oldest samples are dropped and the day window is full.
        SessionStatsHistory d = new SessionStatsHistory();
        for (int m = 0; m <= 26 * 60; m += 5) d.record(T0 + m * MIN, v(1_000_000 + 10.0 * m, 0, 0, 0, 0, 0, 10.0 * m));
        SessionStatsHistory.Change full = d.change(SessionStatsHistory.DAY_MS);
        near(14400, full.get(SessionStatsHistory.XP), "full day XP");
        near(14400, full.get(SessionStatsHistory.DUST), "full day stardust");
        check(full.coveredMs == SessionStatsHistory.DAY_MS, "day fully covered");
        check(d.size() <= 25 * 12 + 2, "pruned to about 25 hours: " + d.size());
        d.load("garbage|12:1;2|" + saved.substring(0, 20), T0);
        check(d.change(SessionStatsHistory.HOUR_MS) == null, "malformed storage is ignored");
        // Persisted data integrity: malformed rows never wipe previously accepted samples.
        SessionStatsHistory local = new SessionStatsHistory();
        check(!local.record(T0, v(100,0,0,0,0,0,-0.5)), "fractional negative balance rejected");
        check(!local.record(T0, v(100,0,0,0,Double.POSITIVE_INFINITY,0,0)), "non-finite reading rejected");
        check(local.record(T0, v(100,0,0,0,0,0,10)), "valid reading");
        check(!local.save().contains("|"), "identical newest sample serialized once");
        check(local.record(T0, v(200,0,0,0,0,0,20)), "same timestamp may have newer counters");
        String sameInstant = local.save();
        check(sameInstant.contains("|"), "distinct same-time sample retained");
        local.load(sameInstant, T0);
        near(100, local.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.XP), "same-time change survives round trip");
        check(sameInstant.equals(local.save()), "same-time round trip stable");
        local.load(T0 + ":100;0;0;0;0;0;10;4;20|" +
                (T0 + MIN) + ":200;0;0;0;0;0;9;4;25|" +
                (T0 + 2 * MIN) + ":300;0;0;0;0;0;15;6;25", T0 + 2 * MIN);
        near(5, local.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.DUST), "decreasing dust total skipped");
        near(2, local.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.DUST_SPENT), "spent total preserved");
        local.load(T0 + ":100;0;0;0;0;0;10;4;20|" +
                (T0 + MIN) + ":200;0;0;0;0;0|" +
                (T0 + 2 * MIN) + ":300;0;0;0;0;0;15;6;25", T0 + 2 * MIN);
        near(5, local.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.DUST), "legacy row cannot erase modern dust");
        local.load(T0 + ":100;0;0;0;0;0;0;0;10|" +
                (T0 + MIN) + ":10;0;0;0;0;0;0;0;10|" +
                (T0 + 2 * MIN) + ":300;0;0;0;0;0;0;0;10", T0 + 2 * MIN);
        near(200, local.change(SessionStatsHistory.HOUR_MS).get(SessionStatsHistory.XP), "corrupt decreasing counter cannot reset stored history");
        local.load(T0 + ":100;0;0;0;0;0;0;0;-0.5", T0);
        check(local.change(SessionStatsHistory.HOUR_MS) == null, "invalid persisted balance rejected");
        local.load(sameInstant, T0 + SessionStatsHistory.KEEP_MS + 2 * MIN);
        check(local.change(SessionStatsHistory.HOUR_MS) == null, "expired history not displayed");
        local.load("x".repeat(80_001), T0);
        check(local.change(SessionStatsHistory.HOUR_MS) == null, "oversized history rejected");
        System.out.println("SessionStatsHistory: " + checks + " checks passed");
    }
}
