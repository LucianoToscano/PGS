package dev.pgs;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

/** Foreground-only display overlay. No wake lock, service, native transport or new permission. */
final class ProximityPocketMode implements SensorEventListener {
    private final Activity activity;
    private final FrameLayout parent;
    private final SensorManager manager;
    private final Sensor sensor;
    private final View cover;
    private final PocketModePolicy policy = new PocketModePolicy();
    private boolean registered, attempted, shown, closed;
    private float previousBrightness;
    private boolean previousKeepScreenOn;
    private View barsDecor;
    private int addedBarsFlags;

    private static SensorManager manager(Context context) {
        try { return (SensorManager) context.getSystemService(Context.SENSOR_SERVICE); }
        catch (RuntimeException unavailable) { return null; }
    }
    private static Sensor sensor(SensorManager manager) {
        try { return manager == null ? null : manager.getDefaultSensor(Sensor.TYPE_PROXIMITY); }
        catch (RuntimeException unavailable) { return null; }
    }
    static boolean available(Context context) { return sensor(manager(context)) != null; }

    ProximityPocketMode(Activity activity, FrameLayout parent) {
        this.activity = activity;
        this.parent = parent;
        manager = manager(activity);
        sensor = sensor(manager);
        cover = new View(activity);
        cover.setBackgroundColor(Color.BLACK);
        cover.setVisibility(View.GONE);
        cover.setClickable(true);
        cover.setFocusable(false);
        cover.setContentDescription(I18n.t("Cover the proximity sensor to dim the display. Uncover or tap to restore."));
        cover.setOnClickListener(v -> { policy.dismiss(); apply(false); });
        parent.addView(cover, new FrameLayout.LayoutParams(-1, -1));
    }

    void sync(boolean enabled) {
        boolean active = enabled && !closed && sensor != null && activity.hasWindowFocus()
                && !activity.isFinishing() && !activity.isDestroyed() && parent.isAttachedToWindow();
        if (!active) { stop(); return; }
        if (!registered && !attempted) {
            attempted = true;
            try { registered = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL); }
            catch (RuntimeException unavailable) { registered = false; }
        }
        apply(registered && policy.shouldDim(SystemClock.elapsedRealtime()));
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (closed || !registered || event == null || event.sensor != sensor) return;
        if (event.values == null || event.values.length == 0 || !activity.hasWindowFocus()) {
            policy.reset(); apply(false); return;
        }
        policy.sample(event.values[0], sensor.getMaximumRange(), SystemClock.elapsedRealtime());
        if (!policy.shouldDim(SystemClock.elapsedRealtime())) apply(false);
        // Pad's existing 100 ms foreground tick applies the debounced near state.
    }
    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {
        if (accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE) { policy.reset(); apply(false); }
    }

    // Legacy system UI flags are supported by the existing Activity decor.
    // Only remove bits this mode added, preserving pre-existing and unrelated flags.
    @SuppressWarnings("deprecation")
    private void hideSystemBars(Window window) {
        View decor = window.getDecorView();
        if (decor == null) return;
        int previous = decor.getSystemUiVisibility();
        int requested = View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        barsDecor = decor;
        addedBarsFlags = PocketModePolicy.addedUiFlags(previous, requested);
        if (addedBarsFlags != 0) decor.setSystemUiVisibility(previous | addedBarsFlags);
    }

    @SuppressWarnings("deprecation")
    private void restoreSystemBars() {
        View decor = barsDecor;
        int added = addedBarsFlags;
        barsDecor = null;
        addedBarsFlags = 0;
        if (decor == null || added == 0) return;
        try {
            int current = decor.getSystemUiVisibility();
            int restored = PocketModePolicy.restoreUiFlags(current, added);
            if (current != restored) decor.setSystemUiVisibility(restored);
        } catch (RuntimeException ignored) { /* decor may already be detached */ }
    }

    private void apply(boolean dim) {
        if (shown == dim) return;
        Window window = activity.getWindow();
        if (window == null) { cover.setVisibility(View.GONE); restoreSystemBars(); shown = false; return; }
        if (dim) {
            WindowManager.LayoutParams lp = window.getAttributes();
            previousBrightness = lp.screenBrightness;
            previousKeepScreenOn = (lp.flags & WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0;
            shown = true; // rollback even if only part of the window mutation succeeds
            try {
                lp.screenBrightness = 0f;
                window.setAttributes(lp);
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                cover.bringToFront();
                cover.setVisibility(View.VISIBLE);
                hideSystemBars(window);
            } catch (RuntimeException error) {
                policy.dismiss();
                apply(false);
            }
        } else {
            cover.setVisibility(View.GONE);
            shown = false;
            restoreSystemBars();
            try {
                WindowManager.LayoutParams lp = window.getAttributes();
                if (lp.screenBrightness == 0f) {
                    lp.screenBrightness = previousBrightness;
                    window.setAttributes(lp);
                }
            } catch (RuntimeException ignored) { /* window may already be detached */ }
            try {
                if (!previousKeepScreenOn) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            } catch (RuntimeException ignored) { /* window may already be detached */ }
        }
    }
    private void stop() {
        if (registered) {
            registered = false;
            try { manager.unregisterListener(this); } catch (RuntimeException ignored) {}
        }
        attempted = false;
        policy.reset();
        apply(false);
    }
    void close() {
        if (closed) return;
        closed = true;
        stop();
        cover.setOnClickListener(null);
        parent.removeView(cover);
    }
}
