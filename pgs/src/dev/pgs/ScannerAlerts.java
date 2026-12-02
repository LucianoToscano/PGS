package dev.pgs;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

/** Android owns the sound, vibration, volume and silent choice for each notification channel. */
final class ScannerAlerts {
    private ScannerAlerts() {}
    private static String channel(ScannerAlertPolicy.Kind kind) {
        switch (kind) {
            case SHUNDO: return "pgs-shundo";
            case LEGENDARY: return "pgs-legendary-shiny";
            default: return "pgs-shiny"; // preserve the existing user's channel and sound
        }
    }
    private static String title(ScannerAlertPolicy.Kind kind) {
        switch (kind) {
            case SHUNDO: return I18n.t("Shundo Sniper") + " · 100% · " + I18n.t("Shiny");
            case LEGENDARY: return I18n.t("Legendary") + " · " + I18n.t("Shiny");
            default: return I18n.t("PGS shiny found");
        }
    }
    private static NotificationManager prepare(Context context, ScannerAlertPolicy.Kind kind) {
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return null;
        manager.createNotificationChannel(new NotificationChannel(channel(kind), title(kind), NotificationManager.IMPORTANCE_HIGH));
        return manager;
    }
    static void post(Context context, ScannerAlertPolicy.Kind kind, String text) {
        if (context == null || kind == null || text == null || text.isEmpty()) return;
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return;
        try {
            NotificationManager manager = prepare(context, kind);
            if (manager == null || !manager.areNotificationsEnabled()) return;
            NotificationChannel selected = manager.getNotificationChannel(channel(kind));
            if (selected == null || selected.getImportance() == NotificationManager.IMPORTANCE_NONE) return;
            manager.notify(7302 + kind.ordinal(), new Notification.Builder(context, channel(kind))
                .setSmallIcon(android.R.drawable.star_on).setContentTitle(title(kind))
                .setContentText(text).setAutoCancel(true).build());
        } catch (RuntimeException error) {
            Control.event("scanner-notification-error", error.getClass().getSimpleName());
        }
    }
    static void settingsButtons(Activity activity, LinearLayout body) {
        for (ScannerAlertPolicy.Kind kind : ScannerAlertPolicy.Kind.values()) {
            Button button = new Button(body.getContext());
            button.setAllCaps(false);
            button.setText(I18n.t("Settings") + " · " + title(kind));
            body.addView(button);
            button.setOnClickListener(v -> openSettings(activity, kind));
        }
    }
    private static void openSettings(Activity activity, ScannerAlertPolicy.Kind kind) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        try {
            if (prepare(activity, kind) == null) return;
            activity.startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName())
                .putExtra(Settings.EXTRA_CHANNEL_ID, channel(kind)));
        } catch (RuntimeException unavailable) {
            try {
                activity.startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName()));
            } catch (RuntimeException ignored) {
                Toast.makeText(activity, I18n.t("Notifications are off for this app. Allow them in Android settings to get shiny alerts."), Toast.LENGTH_LONG).show();
            }
        }
    }
}
