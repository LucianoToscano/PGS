"""Session stats rolling history: hourly and 24-hour changes, storage and resets."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from test_control_java import java_tools

ROOT = Path(__file__).resolve().parents[1]

class SessionStatsHistoryJavaTests(unittest.TestCase):
    def test_rolling_changes(self):
        compiler, runtime = java_tools()
        with tempfile.TemporaryDirectory(prefix='pgs-session-stats-') as work:
            sources = [ROOT / 'src/dev/pgs/SessionStatsHistory.java', ROOT / 'test/SessionStatsHistoryTest.java']
            result = subprocess.run([str(compiler), '-encoding', 'UTF-8', '-d', work, *map(str, sources)], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            result = subprocess.run([str(runtime), '-cp', work, 'dev.pgs.SessionStatsHistoryTest'], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_profile_isolation_and_storage_failure(self):
        compiler, runtime = java_tools()
        fixtures = {
            "android/content/Context.java": """
package android.content;
public abstract class Context {
    public static final int MODE_PRIVATE = 0;
    public Context getApplicationContext() { return this; }
    public abstract SharedPreferences getSharedPreferences(String name, int mode);
}
""",
            "android/content/SharedPreferences.java": """
package android.content;
public interface SharedPreferences {
    String getString(String key, String fallback);
    Editor edit();
    interface Editor {
        Editor putString(String key, String value);
        void apply();
        boolean commit();
    }
}
""",
            "dev/pgs/AccountProfiles.java": """
package dev.pgs;
final class AccountProfiles {
    static String id = "";
    static boolean verified;
    static String currentId() { return id; }
    static boolean statisticsAllowed() { return verified; }
}
""",
            "org/json/JSONObject.java": """
package org.json;
import java.util.HashMap;
public class JSONObject {
    private final HashMap<String, Double> values = new HashMap<>();
    public JSONObject(String detail) {
        for (String part : detail.substring(1, detail.length()-1).split(",")) {
            String[] p = part.split(":");
            values.put(p[0].replace("\\\"", ""), Double.valueOf(p[1]));
        }
    }
    public boolean has(String key) { return values.containsKey(key); }
    public double getDouble(String key) { return values.get(key); }
    public double optDouble(String key, double fallback) { return values.getOrDefault(key, fallback); }
}
""",
            "dev/pgs/SessionStatsProfileTest.java": """
package dev.pgs;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.HashMap;
import java.io.IOException;
public final class SessionStatsProfileTest {
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
    static final class Store extends Context implements SharedPreferences {
        final HashMap<String, Object> data = new HashMap<>();
        boolean fail, failRead;
        final Store monthly;
        Store() { this(true); }
        Store(boolean root) { monthly = root ? new Store(false) : null; }
        public SharedPreferences getSharedPreferences(String name, int mode) {
            if ("session-stats-calendar-month".equals(name) && monthly != null) return monthly;
            check("pgs-session-stats".equals(name), "legacy namespace unchanged");
            return this;
        }
        public String getString(String key, String fallback) {
            if (failRead) throw new IllegalStateException("read unavailable");
            return (String)data.getOrDefault(key, fallback);
        }
        public Editor edit() {
            return new Editor() {
                String key, value;
                public Editor putString(String k, String v) { key=k; value=v; return this; }
                public void apply() { if (fail) throw new IllegalStateException("write unavailable"); data.put(key,value); }
                public boolean commit() { if (fail) return false; data.put(key,value); return true; }
            };
        }
    }
    private static void reading(int xp) {
        SessionStats.publish("{\\"xp\\":"+xp+",\\"caught\\":0,\\"seen\\":0,\\"stops\\":0,\\"km\\":0,\\"hatched\\":0}");
    }
    private static double delta() {
        SessionStatsHistory.Change value = SessionStats.change(SessionStatsHistory.HOUR_MS);
        return value == null ? -1 : value.get(SessionStatsHistory.XP);
    }
    private static double monthDelta() {
        SessionStatsHistory.Change value = SessionStats.monthChange();
        return value == null ? -1 : value.get(SessionStatsHistory.XP);
    }
    public static void main(String[] args) throws Exception {
        Store store = new Store();
        store.data.put("unknown", "preserved");
        store.data.put("bad", 42);
        SessionStats.prepare(store);
        AccountProfiles.id = "a";
        reading(500);
        check(delta() == -1, "unverified identity hidden");
        AccountProfiles.verified = true;
        AccountProfiles.id = "unknown";
        reading(900);
        SessionStats.flush();
        check(delta() == -1 && "preserved".equals(store.data.get("unknown")), "no unknown namespace");
        AccountProfiles.id = "a";
        reading(1000); reading(1300);
        check(delta() == 300, "first profile history");
        check(monthDelta() == 300, "first profile monthly history");
        store.fail = true;
        SessionStats.flush();
        boolean failed = false;
        try { SessionStats.flushAccountWrites(); } catch (IOException expected) { failed = true; }
        check(failed, "durable failure reported");
        AccountProfiles.id = "b";
        check(delta() == -1, "failed outgoing save blocks other profile");
        check(monthDelta() == -1, "failed outgoing save hides monthly history");
        reading(9999);
        store.fail = false;
        AccountProfiles.id = "a";
        check(delta() == 300, "failed save retains pending history");
        SessionStats.flushAccountWrites();
        AccountProfiles.id = "b";
        check(delta() == -1, "new profile starts empty");
        reading(9000); reading(9050);
        check(delta() == 50, "second profile independent");
        check(monthDelta() == 50, "second profile monthly independent");
        SessionStats.flushAccountWrites();
        AccountProfiles.id = "a";
        check(delta() == 300, "return restores first history");
        check(monthDelta() == 300, "return restores first monthly history");
        check(store.monthly.data.containsKey("a") && store.monthly.data.containsKey("b"), "monthly store independent");
        AccountProfiles.verified = false;
        reading(2000);
        check(delta() == -1, "transition hides stats");
        check(monthDelta() == -1, "transition hides monthly stats");
        AccountProfiles.verified = true;
        check(delta() == 300, "unverified event not recorded");
        SessionStats.publish(null);
        SessionStats.publish(new String(new char[4097]).replace('\\0', 'x'));
        check(delta() == 300, "invalid payload ignored");
        AccountProfiles.id = "bad";
        reading(500); reading(550);
        check(delta() == 50, "incompatible storage uses memory");
        SessionStats.flushAccountWrites();
        check(Integer.valueOf(42).equals(store.data.get("bad")), "incompatible stored value preserved");
        store.failRead = true;
        AccountProfiles.id = "unavailable";
        reading(200); reading(250);
        check(delta() == 50, "failed read uses memory");
        SessionStats.flushAccountWrites();
        check(!store.data.containsKey("unavailable"), "failed read never overwritten");
        store.failRead = false;
        AccountProfiles.id = "monthly-failure";
        reading(100); reading(200);
        SessionStats.flushAccountWrites();
        Object oldRolling = store.data.get("monthly-failure");
        Object oldMonthly = store.monthly.data.get("monthly-failure");
        reading(250);
        store.monthly.fail = true;
        boolean monthlyFailed = false;
        try { SessionStats.flushAccountWrites(); } catch (IOException expected) { monthlyFailed = true; }
        check(monthlyFailed, "monthly durable failure reported");
        check(!oldRolling.equals(store.data.get("monthly-failure")), "rolling save survives monthly failure");
        check(oldMonthly.equals(store.monthly.data.get("monthly-failure")), "failed monthly write preserved");
        AccountProfiles.id = "other-after-failure";
        check(delta() == -1 && monthDelta() == -1, "failed monthly save blocks profile switch");
        store.monthly.fail = false;
        AccountProfiles.id = "monthly-failure";
        check(delta() == 150 && monthDelta() == 150, "pending month data retained");
        SessionStats.flushAccountWrites();
        check(!oldMonthly.equals(store.monthly.data.get("monthly-failure")), "monthly retry saved");
        AccountProfiles.id = "other-after-failure";
        check(delta() == -1 && monthDelta() == -1, "new profile independent after retry");
        System.out.println("SessionStatsProfile: all checks passed");
    }
}
""",
        }
        with tempfile.TemporaryDirectory(prefix='pgs-session-profile-') as work:
            sources = [ROOT / 'src/dev/pgs/SessionStatsHistory.java', ROOT / 'src/dev/pgs/SessionStats.java', ROOT / 'src/dev/pgs/CalendarMonthWindow.java']
            for name, content in fixtures.items():
                path = Path(work) / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(content, encoding='utf-8')
                sources.append(path)
            result = subprocess.run([str(compiler), '-encoding', 'UTF-8', '-d', work, *map(str, sources)], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            result = subprocess.run([str(runtime), '-cp', work, 'dev.pgs.SessionStatsProfileTest'], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
