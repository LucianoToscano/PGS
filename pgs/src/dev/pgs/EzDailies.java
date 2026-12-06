package dev.pgs;

import android.os.SystemClock;
import android.app.Application;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Properties;
import org.json.JSONObject;

/**
 * EZ Button Dailies: one tap runs the chosen daily tasks in turn. The free Shop box, Buddy hearts, the
 * free Mega Evolution, the free Raid Pass and the research stamp are native steps (native/dailies.cpp,
 * command "D1|token|step|options|latitude|longitude" in transport slot 12); gifts reuse
 * {@link GiftBatchSettings} and the daily Route reuses the game Routes walker for one Route. Each step
 * reports done, skipped or an error, and the list moves on. Steps the game itself limits are checked
 * by the native side each time; the gifts and Route steps are remembered as done for the day.
 */
public final class EzDailies {
    private EzDailies() {}

    /** The tasks, in the order they run. native: the dailies.cpp step number, 0 for a Java-side step. */
    public enum Step {
        BOX("Free Shop box", 1), GIFTS("Send & Open Gifts", 0), BUDDY("Buddy hearts", 2), MEGA("Free Mega Evolution", 3),
        RAID("Free Raid Pass", 4), STAMP("Research stamp", 5), ROUTE("Daily Route", 0), LEADER("Team Leader training", 6);
        public final String label; final int nativeStep;
        Step(String label, int nativeStep) { this.label = label; this.nativeStep = nativeStep; }
        int bit() { return 1 << ordinal(); }
    }
    public static final int ALL = (1 << Step.values().length) - 1;
    /** The order the steps run and are listed in (bits stay by declaration, so saved choices keep their meaning). */
    public static final Step[] ORDER = {Step.BOX, Step.GIFTS, Step.BUDDY, Step.MEGA, Step.RAID, Step.STAMP, Step.LEADER, Step.ROUTE};
    /** Buddy: treat, play, snapshot and the snapshot's Smeargle photobomb. */
    private static final int BUDDY_OPTIONS = 1 | 2 | 4 | 8;
    private static final long NATIVE_LIMIT_MS = 200000, LEADER_LIMIT_MS = 660000, ROUTE_LIMIT_MS = 3 * 3600000L;

    private static final Object LOCK = new Object();
    private static int steps = ALL, doneMask;
    private static String doneDay = "";
    private static SharedPreferences history;
    private static boolean running;
    private static long token = System.currentTimeMillis(), since;
    private static int queue, current = -1;
    private static boolean started;  // the current step's work was handed out
    private static boolean walkingRoute;
    private static final DailyRouteWait routeWait = new DailyRouteWait();
    private static boolean again;  // this run repeats steps already done today  // the Route step found a Route and is walking it
    private static String message = "Not running";
    private static final String[] results = new String[Step.values().length];

    public static int steps() { synchronized (LOCK) { return steps; } }
    public static boolean running() { synchronized (LOCK) { return running; } }
    /** True while the Team Leader training step runs. */
    public static boolean trainingRunning() { synchronized (LOCK) { return running && current == Step.LEADER.ordinal(); } }
    /** Daily Route opts into the bounded Mateo encounter wait. */
    static boolean routeRunning(){synchronized(LOCK){return running&&current==Step.ROUTE.ordinal();}}
    public static String status() { synchronized (LOCK) { return displayText(message); } }
    /** Translate presentation only; the native protocol and log messages stay unchanged. */
    static String displayText(String raw) {
        if(raw==null||raw.isEmpty())return "";
        String translated=I18n.t(raw);if(!translated.equals(raw))return translated;
        int split=raw.indexOf(": ");
        if(split>0){String label=raw.substring(0,split);for(Step step:Step.values())if(step.label.equals(label))return I18n.t(label)+": "+displayText(raw.substring(split+2));
            if(label.equals("Skipped")||label.equals("Stopped")||label.equals("Error")||label.equals("Done"))return I18n.t(label)+": "+I18n.t(raw.substring(split+2));}
        return raw;
    }
    /** The last result line for a step, or "Done today", or "". */
    public static String result(Step step) {
        synchronized (LOCK) {
            String r = results[step.ordinal()];
            if (r != null) return displayText(r);
            return doneToday(step) ? I18n.t("Done today") : "";
        }
    }

    public static void read(Properties p) {
        synchronized (LOCK) {
            try { int n = Integer.parseInt(p.getProperty("ezDailiesSteps", String.valueOf(ALL))); steps = n >= 0 && n <= ALL ? n : ALL; }
            catch (NumberFormatException invalid) { steps = ALL; }
        }
    }
    public static void write(Properties p) {
        synchronized (LOCK) {
            p.setProperty("ezDailiesSteps", String.valueOf(steps));
        }
    }

    /** Completion is account-specific even when the user shares ordinary settings across profiles. */
    static void bindHistory(Application app) {
        SharedPreferences prefs=AccountProfiles.preferences(app,"ezDailiesHistory");
        synchronized(LOCK){history=prefs;doneDay=prefs.getString("day","");doneMask=prefs.getInt("mask",0)&ALL;}
    }
    private static String today() { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()); }
    private static boolean doneToday(Step s) { return today().equals(doneDay) && (doneMask & s.bit()) != 0; }
    private static void markDone(Step s) {
        String day = today();
        if (!day.equals(doneDay)) { doneDay = day; doneMask = 0; }
        doneMask |= s.bit();
        if(history!=null)history.edit().putString("day",doneDay).putInt("mask",doneMask).apply();
    }

    public static void start(int mask) {
        if ((mask & ALL) == 0) throw new IllegalArgumentException("Choose at least one daily.");
        if (!Control.automationReady()) throw new IllegalStateException("Wait for the game and location to be ready.");
        if (AutoRaid.running() || AutoRocket.running() || AutoMax.running() || StampRally.running() || OneShotAutomation.enabled()
            || GiftBatchSettings.running() || GiftBatchSettings.stopPending() || BatchEvolutionSettings.enabled() || ShundoSniper.active() || GymAutomationSettings.running() || Control.gameRoutesRunning() || Control.automationPlanning())
            throw new IllegalStateException("Stop the current Automation task first.");
        synchronized (LOCK) {
            if (running) return;
            steps = mask & ALL; queue = steps; current = -1; started = false; token++; running = true;
            // Only steps already done today ticked: the user wants them again, so run them anyway.
            boolean allDone = true;
            for (Step s : Step.values()) if ((steps & s.bit()) != 0 && !doneToday(s)) allDone = false;
            again = allDone;
            java.util.Arrays.fill(results, null);
            message = "Starting";
        }
        Control.saveSettings();
        Control.event("ez-dailies-session", "Started");
    }

    public static void stop() {
        Step step;
        synchronized (LOCK) {
            if (!running) return;
            step = current >= 0 ? Step.values()[current] : null;
            if (step != null && results[step.ordinal()] == null) results[step.ordinal()] = "Stopped";
            running = false; current = -1; token++; message = "Stopped";
        }
        // Outside LOCK: these take their own locks.
        if (step == Step.GIFTS) GiftBatchSettings.stop();
        if (step == Step.ROUTE) { Control.setGameRoutesPlanning(false); if (Control.gameRoutesRunning()) Control.stopGameRoutes(); }
    }

    public static void reset() { synchronized (LOCK) { running = false; current = -1; token++; message = "Not running"; } }
    /** A different game account has its own dailies. */
    public static void accountChanged() { synchronized (LOCK) { java.util.Arrays.fill(results, null); } }

    /** The slot-12 command while a native step runs, else null. */
    public static String config() {
        synchronized (LOCK) {
            if (!running || current < 0 || !started) return null;
            Step s = Step.values()[current];
            if (s.nativeStep == 0) return null;
            return "D1|" + token + "|" + s.nativeStep + "|" + (s == Step.BUDDY ? BUDDY_OPTIONS : 0) + "|"
                + String.format(Locale.US, "%.6f", Control.currentLatitude()) + "|" + String.format(Locale.US, "%.6f", Control.currentLongitude());
        }
    }

    /** Native step results: {token, step, phase running|done|skipped|error|stopped|info, message}. */
    public static void publish(String detail) {
        try {
            JSONObject event = new JSONObject(detail);
            long received = Long.parseLong(event.getString("token"));
            String phase = event.optString("phase", "");
            if (event.has("detail") || !(phase.equals("running")||phase.equals("done")||phase.equals("skipped")||phase.equals("error")||phase.equals("stopped"))) return;  // diagnostics and unknown phases are not terminal results
            synchronized (LOCK) {
                if (!running || received != token || current < 0) return;
                Step s = Step.values()[current];
                if (event.optInt("step") != s.nativeStep) return;
                String text = event.optString("message", "");
                if ("running".equals(phase)) { message = s.label + ": " + text; since = SystemClock.elapsedRealtime(); return; }
                if ("done".equals(phase)) finishStep(s, text, true);
                else if ("skipped".equals(phase)) finishStep(s, "Skipped: " + text, false);
                else finishStep(s, ("stopped".equals(phase) ? "Stopped: " : "Error: ") + text, false);
            }
        } catch (Exception invalid) {
            Control.event("ez-dailies-diagnostic", "Invalid controller event: " + invalid.getClass().getSimpleName() + ": " + invalid.getMessage());
        }
    }

    // Holds LOCK.
    private static void finishStep(Step s, String text, boolean done) {
        results[s.ordinal()] = text.isEmpty() ? (done ? "Done" : "Skipped") : text;
        if (done) markDone(s);
        current = -1; started = false; token++;
        Control.event("ez-dailies-step", s.label + ": " + results[s.ordinal()]);
    }

    /** Called by the main movement loop: hands out the next step and watches the Java-side ones. */
    public static void tick(boolean manual) {
        Step step; boolean begin;
        synchronized (LOCK) {
            if (!running) return;
            if (current < 0) {
                int next = -1;
                for (Step s : ORDER) if ((queue & s.bit()) != 0) { next = s.ordinal(); break; }
                if (next < 0) { running = false; message = "Done"; Control.event("ez-dailies-session", "Done"); return; }
                queue &= ~(1 << next); current = next; started = false; since = SystemClock.elapsedRealtime();
                Step s = Step.values()[next];
                message = s.label + ": starting";
                if (!again && (s == Step.GIFTS || s == Step.ROUTE || s == Step.LEADER) && doneToday(s)) { results[next] = "Done earlier today"; current = -1; return; }
            }
            step = Step.values()[current]; begin = !started;
            if (step.nativeStep != 0) {
                started = true;
                if (SystemClock.elapsedRealtime() - since > (step == Step.LEADER ? LEADER_LIMIT_MS : NATIVE_LIMIT_MS)) finishStep(step, "Error: no answer from the game", false);
                return;
            }
        }
        // Java-side steps run outside LOCK: they call into other automations' locks.
        if (step == Step.GIFTS) tickGifts(begin);
        else if (step == Step.ROUTE) tickRoute(begin);
    }

    private static boolean current(Step step) { return running && current == step.ordinal(); }

    private static void tickGifts(boolean begin) {
        if (begin) {
            try { GiftBatchSettings.startForDailies(GiftBatchSettings.fullBagDefault(), GiftBatchSettings.pinPostcardsDefault()); }
            catch (IllegalStateException | IllegalArgumentException refused) {
                synchronized (LOCK) { if (current(Step.GIFTS)) finishStep(Step.GIFTS, "Skipped: " + refused.getMessage(), false); }
                return;
            }
            synchronized (LOCK) { if (current(Step.GIFTS)) { started = true; message = Step.GIFTS.label + ": sending and opening"; } }
            return;
        }
        if (GiftBatchSettings.running() || GiftBatchSettings.stopPending()) return;
        String result = GiftBatchSettings.status();
        int cut = result.indexOf('\n');
        String line = cut < 0 ? result : result.substring(0, cut);
        boolean done=GiftBatchSettings.completedSuccessfully();
        synchronized (LOCK) { if (current(Step.GIFTS)) finishStep(Step.GIFTS, line, done); }
    }

    private static void tickRoute(boolean begin) {
        long now = SystemClock.elapsedRealtime();
        if (begin) {
            Control.setGameRoutesPlanning(true);  // asks the game for the nearby Routes
            synchronized (LOCK) { if (current(Step.ROUTE)) { started = true; walkingRoute = false; since = now; routeWait.begin(now); message = Step.ROUTE.label + ": looking for a Route"; } }
            return;
        }
        boolean walking = Control.gameRoutesRunning();
        String routeStatus = Control.gameRoutesStatus();
        boolean mapVisible = Control.mapHudVisible();
        boolean release = false, tryStart = false, stopRoute = false;
        synchronized (LOCK) {
            if (!current(Step.ROUTE)) return;
            long age = now - since;
            if (!walkingRoute) {
                if (walking) { walkingRoute = true; since = now; release = true; message = Step.ROUTE.label + ": " + routeStatus; }
                else {
                    switch (routeWait.sample(mapVisible, now)) {
                        case WAIT_FOR_MAP:
                            message = Step.ROUTE.label + ": waiting for the map";
                            break;
                        case MAP_TIMEOUT:
                            finishStep(Step.ROUTE, "Skipped: map did not become visible", false);
                            release = true;
                            break;
                        case LIST_TIMEOUT:
                            finishStep(Step.ROUTE, "Skipped: " + (routeStatus == null || routeStatus.isEmpty() ? "no Route nearby" : routeStatus), false);
                            release = true;
                            break;
                        case TRY_ROUTE:
                            tryStart = true;
                            break;
                    }
                }
            } else if (!walking) {
                boolean done = routeStatus != null && routeStatus.startsWith("Done: 1 ");
                finishStep(Step.ROUTE, done ? "Completed a Route" : "Stopped: " + routeStatus, done);
            } else if (age > ROUTE_LIMIT_MS) {
                finishStep(Step.ROUTE, "Error: the Route took too long", false);
                release = true; stopRoute = true;
            } else message = Step.ROUTE.label + ": " + routeStatus;
        }
        if (release) Control.setGameRoutesPlanning(false);
        if (stopRoute) Control.stopGameRoutes();
        if (tryStart && !Control.mapHudVisible()) return;
        if (tryStart) { try { Control.startGameRoutes(1); } catch (IllegalArgumentException notReady) { } }
    }
}
