package dev.pgs;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;

/** Foreground-only display blackout. No wake lock, service, native transport or new permission. */
final class ProximityPocketMode implements SensorEventListener {
    private final Activity activity;
    private final FrameLayout parent;
    private final SensorManager manager;
    private final Sensor sensor;
    private Dialog blackout;
    private final PocketModePolicy policy = new PocketModePolicy();
    private boolean registered, attempted, closed;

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

    private void apply(boolean dim) {
        if (!dim) {
            Dialog dialog = blackout;
            blackout = null;
            if (dialog != null) {
                try { dialog.dismiss(); } catch (RuntimeException detached) { /* host closed */ }
                Control.setPocketBlackout(false);
            }
            return;
        }
        if (blackout != null) return;
        Dialog dialog = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        Window window = dialog.getWindow();
        if (window == null) { policy.dismiss(); return; }

        View cover = new View(activity);
        cover.setBackgroundColor(Color.BLACK);
        cover.setContentDescription(I18n.t("Cover the proximity sensor to dim the display. Uncover or tap to restore."));
        cover.setOnClickListener(v -> { policy.dismiss(); apply(false); });
        dialog.setContentView(cover);
        dialog.setCancelable(false);

        // A touchable, non-focusable window keeps the host's foreground/sensor gate valid.
        // Dismissing it restores the host's original brightness and bar settings automatically.
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        WindowManager.LayoutParams layout = window.getAttributes();
        layout.width = layout.height = WindowManager.LayoutParams.MATCH_PARENT;
        layout.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF;
        if (Build.VERSION.SDK_INT >= 28) {
            layout.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        window.setAttributes(layout);
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            dialog.setOnShowListener(d -> hideSystemBars(window));
        }
        hideSystemBars(window);
        blackout = dialog;
        try {
            dialog.show();
            Control.setPocketBlackout(true);
            hideSystemBars(window);
        } catch (RuntimeException unavailable) {
            policy.dismiss();
            apply(false);
        }
    }

    private static void hideSystemBars(Window window) {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = window.getDecorView().getWindowInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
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
    }
}
