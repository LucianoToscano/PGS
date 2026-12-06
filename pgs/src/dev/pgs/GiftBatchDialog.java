package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * One-shot "Send &amp; Open Gifts" dialog. Drives the coordinator-owned {@link GiftBatchSettings}
 * runtime: a single pass sends available gifts and then opens received gifts, with the native
 * coordinator handling each eligible friend once. Chrome follows {@link MapTheme}; polling and the
 * dialog stay scoped through {@link DialogLifecycle}, refreshing only the visible dialog once a second.
 */
public final class GiftBatchDialog {
    private GiftBatchDialog() {}

    public static void show(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        Context ui = MapTheme.wrap(activity);
        LinearLayout body = new LinearLayout(ui); body.setOrientation(LinearLayout.VERTICAL);
        int pad = MapTheme.dp(ui, 16); body.setPadding(pad, pad, pad, pad);

        TextView description = new TextView(ui);
        description.setText(I18n.t("Sends your available gifts to eligible friends, then opens the gifts you have received. "
            + "Each friend is handled once. The game's own daily limits for sending and opening still apply, so some "
            + "may be skipped. A single pass runs now — there is no recurring schedule."));
        body.addView(description);

        CheckBox fullBag = new CheckBox(ui);
        fullBag.setText(I18n.t("Open even when item bag is full"));
        fullBag.setChecked(GiftBatchSettings.fullBagDefault());
        body.addView(fullBag);
        TextView fullBagCaption = new TextView(ui);
        fullBagCaption.setText(I18n.t("Uses the game's full-bag reward setting. Full-bag opening may award fewer rewards."));
        body.addView(fullBagCaption);
        CheckBox pin=new CheckBox(ui);
        pin.setText(I18n.t("Pin postcards for Vivillon medal"));
        pin.setChecked(GiftBatchSettings.pinPostcardsDefault());
        body.addView(pin);
        TextView pinCaption=new TextView(ui);
        pinCaption.setText(I18n.t("Pins each gift's postcard, then deletes it so your book stays free."));
        body.addView(pinCaption);

        TextView status = new TextView(ui); status.setText(GiftBatchSettings.status(I18n::t)); body.addView(status);
        Button start = new Button(ui); start.setAllCaps(false); start.setText(I18n.t("Start")); body.addView(start);
        Button stop = new Button(ui); stop.setAllCaps(false); stop.setText(I18n.t("Stop")); body.addView(stop);

        ScrollView scroll = new ScrollView(ui); scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(ui).setTitle(I18n.t("Send & Open Gifts")).setView(scroll)
            .setPositiveButton(I18n.t("Close"), null).create();
        Handler handler = new Handler(Looper.getMainLooper());
        Runnable update = () -> {
            boolean busy = GiftBatchSettings.running();
            SettingsUi.enabled(fullBag, !busy);
            SettingsUi.enabled(pin,!busy);
            start.setEnabled(!busy);
            stop.setEnabled(busy && !GiftBatchSettings.stopPending());
            status.setText(GiftBatchSettings.status(I18n::t));
        };
        fullBag.setOnClickListener(v -> GiftBatchSettings.setChoices(fullBag.isChecked(),pin.isChecked()));
        pin.setOnClickListener(v -> GiftBatchSettings.setChoices(fullBag.isChecked(),pin.isChecked()));
        Runnable refresh = new Runnable() {
            public void run() { if (dialog.isShowing()) { update.run(); handler.postDelayed(this, 1000); } }
        };
        start.setOnClickListener(v -> {
            try { GiftBatchSettings.start(fullBag.isChecked(),pin.isChecked()); }
            catch (IllegalArgumentException | IllegalStateException refused) { toast(activity, refused.getMessage()); }
            update.run();
        });
        stop.setOnClickListener(v -> { GiftBatchSettings.stop(); update.run(); });
        DialogLifecycle.bind(activity, dialog, () -> handler.removeCallbacks(refresh));
        dialog.setOnShowListener(d -> {
            MapTheme.style(body); MapTheme.styleButtons(dialog);
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(MapTheme.surface()));
            handler.post(refresh);
        });
        dialog.show();
    }

    private static void toast(Activity activity, String message) {
        Toast.makeText(activity, message == null || message.isEmpty() ? I18n.t("Could not start.") : message,
            Toast.LENGTH_SHORT).show();
    }
}
