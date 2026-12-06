package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PorterDuff;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Automation hub (Shundo Sniper and one-shot tasks), opened from the quick menu and mirrored in the settings panel's
 * "Automation" section. Shundo Sniper runs until stopped; every other task runs once when the user starts it, with no recurring
 * toggles. The Daily Incense Session and Remote Gym Feeding dialogs drive the coordinator-owned
 * {@link OneShotAutomation} runtime; Mass Evolve reuses the existing {@link BatchEvolutionSettings}.
 * Chrome follows {@link MapTheme}; polling and dialogs stay scoped through {@link DialogLifecycle}.
 */
public final class AutomationPanel {
    private AutomationPanel() {}

    /**
     * The Automation list: tasks grouped by category, the way the settings home groups its pages. Each row
     * carries the game's own icon for the task (bundled PokeMiners art, see assets/map-icons/NOTICE.txt),
     * a line on what it does, and "Running" while it runs.
     */
    public static void show(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        Context ui = MapTheme.wrap(activity);
        LinearLayout body = new LinearLayout(ui); body.setOrientation(LinearLayout.VERTICAL);
        int pad = MapTheme.dp(ui, 16); body.setPadding(pad, MapTheme.dp(ui, 4), pad, pad);
        final AlertDialog[] holder = new AlertDialog[1];
        final java.util.List<Runnable> recolor = new java.util.ArrayList<>();
        category(ui, body, "Daily", recolor);
        task(ui, body, holder, recolor, null, false, "EZ Button Dailies", "Runs your daily tasks in one go",
            false, EzDailies.running(), () -> EzDailiesDialog.show(activity));
        category(ui, body, "Catching", recolor);
        task(ui, body, holder, recolor, "auto-shundo.png", true, "Shundo Sniper", "Experimental · teleports to 100% IV spawns and catches the shiny ones",
            true, ShundoSniper.active(), () -> ShundoSniper.show(activity));
        task(ui, body, holder, recolor, "auto-shiny-scan.png", true, "Shiny Scanner", "Experimental · checks wild Pokémon within 80 m for shinies",
            false, ShinyScanner.enabled(), () -> ShinyScanner.show(activity));
        category(ui, body, "Battles", recolor);
        task(ui, body, holder, recolor, "auto-raid.png", false, "Auto-Raid", "Joins nearby raids of the tiers and bosses you pick",
            true, AutoRaid.running(), () -> AutoRaidDialog.show(activity));
        task(ui, body, holder, recolor, "auto-rocket.png", false, "Auto Rocket", "Battles Team GO Rocket at nearby PokéStops",
            true, AutoRocket.running(), () -> AutoRocketDialog.show(activity));
        task(ui, body, holder, recolor, "auto-max.png", false, "Auto Max", "Joins Max Battles at nearby Power Spots",
            true, AutoMax.running(), () -> AutoMaxDialog.show(activity));
        category(ui, body, "Exploring", recolor);
        task(ui, body, holder, recolor, "auto-tour.png", false, "PokéStop Tour", "Visits a GPX list of PokéStops to stamp or spin them",
            true, StampRally.running(), () -> StampRallyDialog.show(activity));
        task(ui, body, holder, recolor, "auto-incense.png", false, "Daily Incense Session", "Walks a straight line while Daily Adventure Incense is active",
            true, OneShotAutomation.incenseRunning(), () -> showIncense(activity));
        category(ui, body, "Gyms, Friends & Pokémon", recolor);
        task(ui, body, holder, recolor, "auto-gym-feed.png", false, "Remote Gym Feeding", "Feeds the gyms you defend with surplus berries",
            false, OneShotAutomation.remoteFeedRunning(), () -> showRemoteFeed(activity));
        task(ui, body, holder, recolor, "auto-gifts.png", false, "Send & Open Gifts", "Sends gifts to friends, then opens the ones you received",
            false, GiftBatchSettings.running(), () -> GiftBatchDialog.show(activity));
        task(ui, body, holder, recolor, "auto-evolve.png", false, "Mass Evolve", "Evolves a tagged group of Pokémon",
            false, BatchEvolutionSettings.enabled(), () -> BatchEvolutionSettings.show(activity));
        TextView footnote = new TextView(ui); footnote.setText("* " + I18n.t("Needs Location spoofing")); footnote.setTextSize(12);
        footnote.setPadding(MapTheme.dp(ui, 10), MapTheme.dp(ui, 8), 0, 0); body.addView(footnote);
        recolor.add(() -> footnote.setTextColor(SettingsUi.muted()));
        ScrollView scroll = new ScrollView(ui); scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(ui).setTitle(I18n.t("Automation")).setView(scroll)
            .setPositiveButton(I18n.t("Close"), null).create();
        holder[0] = dialog;
        DialogLifecycle.bind(activity, dialog, null);
        dialog.setOnShowListener(d -> {
            MapTheme.style(body); MapTheme.styleButtons(dialog);
            for (Runnable r : recolor) r.run();  // after style(), which inks every label alike
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(MapTheme.surface()));
        });
        dialog.show();
    }

    private static void category(Context ui, LinearLayout body, String label, java.util.List<Runnable> recolor) {
        TextView t = new TextView(ui); t.setText(I18n.t(label)); t.setTextSize(13); t.setTypeface(SettingsUi.medium());
        t.setPadding(MapTheme.dp(ui, 4), MapTheme.dp(ui, body.getChildCount() == 0 ? 4 : 16), 0, MapTheme.dp(ui, 6));
        body.addView(t); recolor.add(() -> t.setTextColor(SettingsUi.accent()));
    }

    /** One task row: icon tile, name, a line about it (or "Running"), chevron; tapping opens its dialog. */
    private static void task(Context ui, LinearLayout body, AlertDialog[] holder, java.util.List<Runnable> recolor, String icon, boolean tint,
                             String name, String about, boolean travels, boolean running, Runnable open) {
        LinearLayout row = new LinearLayout(ui); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(MapTheme.dp(ui, 60)); row.setPadding(MapTheme.dp(ui, 10), MapTheme.dp(ui, 8), MapTheme.dp(ui, 8), MapTheme.dp(ui, 8));
        row.setClickable(true); row.setFocusable(true); row.setContentDescription(I18n.t(name));
        LinearLayout tile = new LinearLayout(ui); tile.setGravity(Gravity.CENTER);
        ImageView image = new ImageView(ui); image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Bitmap bitmap = PgsAssetManager.mapIcon(ui,icon);
        if (bitmap != null) {
            image.setImageBitmap(bitmap); tile.addView(image, new LinearLayout.LayoutParams(MapTheme.dp(ui, 28), MapTheme.dp(ui, 28)));
            if (tint) recolor.add(() -> image.setColorFilter(SettingsUi.accent(), PorterDuff.Mode.SRC_IN));  // white art: theme accent
        } else {
            MenuIcon glyph = new MenuIcon(ui, MenuIcon.AUTOMATION); glyph.accent = true;
            tile.addView(glyph, new LinearLayout.LayoutParams(MapTheme.dp(ui, 20), MapTheme.dp(ui, 20)));
        }
        row.addView(tile, new LinearLayout.LayoutParams(MapTheme.dp(ui, 40), MapTheme.dp(ui, 40)));
        LinearLayout texts = new LinearLayout(ui); texts.setOrientation(LinearLayout.VERTICAL); texts.setPadding(MapTheme.dp(ui, 12), 0, 0, 0);
        TextView title = new TextView(ui); title.setText(I18n.t(name) + (travels ? " *" : "")); title.setTextSize(15); title.setTypeface(SettingsUi.medium()); texts.addView(title);
        boolean spoofingOff = travels && !Control.desiredEnabled();
        TextView line = new TextView(ui); line.setText(running ? I18n.t("Running") : spoofingOff ? I18n.t("Needs Location spoofing") : I18n.t(about)); line.setTextSize(12); line.setMaxLines(2);
        if (spoofingOff) row.setAlpha(0.45f);
        line.setEllipsize(android.text.TextUtils.TruncateAt.END); texts.addView(line);
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(new SettingsUi.Chevron(ui), new LinearLayout.LayoutParams(MapTheme.dp(ui, 24), MapTheme.dp(ui, 24)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = MapTheme.dp(ui, 6); body.addView(row, params);
        recolor.add(() -> {
            row.setBackground(SettingsUi.ripple(SettingsUi.cardBackground(ui)));
            tile.setBackground(SettingsUi.rounded(ui, SettingsUi.accentSoft(), 10));
            line.setTextColor(running ? SettingsUi.accent() : SettingsUi.muted());
        });
        row.setOnClickListener(v -> { if (holder[0] != null) holder[0].dismiss(); open.run(); });
    }

    /** The status overlay's tap: the dialog of the automation it is showing, else this panel. */
    public static void showRunning(Activity activity) {
        if (EzDailies.running()) EzDailiesDialog.show(activity);
        else if (AutoRaid.running()) AutoRaidDialog.show(activity);
        else if (AutoRocket.running()) AutoRocketDialog.show(activity);
        else if (AutoMax.running()) AutoMaxDialog.show(activity);
        else if (StampRally.running()) StampRallyDialog.show(activity);
        else if (OneShotAutomation.remoteFeedRunning()) showRemoteFeed(activity);
        else if (OneShotAutomation.overlayVisible()) showIncense(activity);  // a session, or the hold after one
        else show(activity);
    }

    /** Daily Adventure Incense geodesic session: a single manual run, stopped by the user. */
    public static void showIncense(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        Context ui = MapTheme.wrap(activity);
        LinearLayout body = new LinearLayout(ui); body.setOrientation(LinearLayout.VERTICAL);
        int pad = MapTheme.dp(ui, 16); body.setPadding(pad, pad, pad, pad);
        TextView description = new TextView(ui);
        description.setText(I18n.t("Activate Daily Adventure Incense in the game first. This steers a straight line at 10.5 km/h "
            + "for up to 15 minutes, or 30 during events that double its duration. Stop any time. "
            + "Galarian birds open automatically for you to handle. Walking and VGP stop. Move the joystick to resume idle walking."));
        body.addView(description);
        TextView headingLabel = new TextView(ui); headingLabel.setText(I18n.t("Heading (0–359°)")); body.addView(headingLabel);
        EditText headingInput = new EditText(ui); headingInput.setSingleLine(true);
        headingInput.setInputType(InputType.TYPE_CLASS_NUMBER); headingInput.setText(defaultHeading());
        body.addView(headingInput);
        CheckBox longSession=new CheckBox(ui);longSession.setText(I18n.t("30 minutes"));
        longSession.setChecked(OneShotAutomation.incenseRunning()&&OneShotAutomation.incenseMinutes()==30);
        body.addView(longSession);
        TextView status = new TextView(ui); status.setText(OneShotAutomation.incenseStatus()); body.addView(status);
        Button start = new Button(ui); start.setAllCaps(false); start.setText(I18n.t("Start session")); body.addView(start);
        Button stop = new Button(ui); stop.setAllCaps(false); stop.setText(I18n.t("Stop session")); body.addView(stop);
        ScrollView scroll = new ScrollView(ui); scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(ui).setTitle(I18n.t("Daily Incense Session")).setView(scroll)
            .setPositiveButton(I18n.t("Close"), null).create();
        Handler handler = new Handler(Looper.getMainLooper());
        Runnable update = () -> {
            boolean running = OneShotAutomation.incenseRunning();
            SettingsUi.enabled(headingInput, !running);SettingsUi.enabled(longSession,!running);
            start.setEnabled(!running); stop.setEnabled(running||OneShotAutomation.idleBlocked());
            status.setText(OneShotAutomation.incenseStatus());
        };
        Runnable refresh = new Runnable() { public void run() { if (dialog.isShowing()) { update.run(); handler.postDelayed(this, 1000); } } };
        start.setOnClickListener(v -> {
            int heading;
            try { heading = parseHeading(headingInput.getText().toString()); }
            catch (IllegalArgumentException invalid) { headingInput.setError(invalid.getMessage()); return; }
            try { OneShotAutomation.startIncense(heading,longSession.isChecked()?30:15); }
            catch (IllegalArgumentException | IllegalStateException refused) { toast(activity, refused.getMessage()); }
            update.run();
        });
        stop.setOnClickListener(v -> { OneShotAutomation.stopIncense(); update.run(); });
        DialogLifecycle.bind(activity, dialog, () -> handler.removeCallbacks(refresh));
        dialog.setOnShowListener(d -> {
            MapTheme.style(body); MapTheme.styleButtons(dialog);
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(MapTheme.surface()));
            handler.post(refresh);
        });
        dialog.show();
    }

    /** Remote Gym Feeding: one batch across currently defended gyms, using surplus berries. */
    public static void showRemoteFeed(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        Context ui = MapTheme.wrap(activity);
        LinearLayout body = new LinearLayout(ui); body.setOrientation(LinearLayout.VERTICAL);
        int pad = MapTheme.dp(ui, 16); body.setPadding(pad, pad, pad, pad);
        TextView description = new TextView(ui);
        description.setText(I18n.t("Feeds the gyms you currently defend once, using surplus berries. Nanab is fed down to its "
            + "reserve, then surplus Razz. Pinap is optional and off by default. A single batch runs now — there is no "
            + "recurring schedule. The game's own server limits still apply, so some feeds may be declined. No dust or "
            + "candy payout is promised."));
        body.addView(description);
        EditText nanab = numberField(ui, "0");
        TextView nanabLabel = new TextView(ui); nanabLabel.setText(I18n.t("Nanab Berry reserve (0–1000)")); body.addView(nanabLabel); body.addView(nanab);
        EditText razz = numberField(ui, "20");
        TextView razzLabel = new TextView(ui); razzLabel.setText(I18n.t("Razz Berry reserve (0–1000)")); body.addView(razzLabel); body.addView(razz);
        CheckBox pinap = new CheckBox(ui); pinap.setText(I18n.t("Also feed surplus Pinap berries")); pinap.setChecked(false); body.addView(pinap);
        EditText pinapReserve = numberField(ui, "50");
        TextView pinapLabel = new TextView(ui); pinapLabel.setText(I18n.t("Pinap Berry reserve (0–1000)")); body.addView(pinapLabel); body.addView(pinapReserve);
        TextView status = new TextView(ui); status.setText(OneShotAutomation.remoteFeedStatus()); body.addView(status);
        Button start = new Button(ui); start.setAllCaps(false); start.setText(I18n.t("Start feed")); body.addView(start);
        Button stop = new Button(ui); stop.setAllCaps(false); stop.setText(I18n.t("Stop feed")); body.addView(stop);
        ScrollView scroll = new ScrollView(ui); scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(ui).setTitle(I18n.t("Remote Gym Feeding")).setView(scroll)
            .setPositiveButton(I18n.t("Close"), null).create();
        Handler handler = new Handler(Looper.getMainLooper());
        Runnable update = () -> {
            boolean running = OneShotAutomation.remoteFeedRunning();
            SettingsUi.enabled(nanab, !running); SettingsUi.enabled(razz, !running); pinap.setEnabled(!running);
            SettingsUi.enabled(pinapReserve, !running && pinap.isChecked());
            start.setEnabled(!running); stop.setEnabled(running);
            status.setText(OneShotAutomation.remoteFeedStatus());
        };
        Runnable refresh = new Runnable() { public void run() { if (dialog.isShowing()) { update.run(); handler.postDelayed(this, 1000); } } };
        pinap.setOnCheckedChangeListener((v, on) -> update.run());
        start.setOnClickListener(v -> {
            int nanabReserve, razzReserve;
            try { nanabReserve = parseReserve(nanab.getText().toString()); }
            catch (IllegalArgumentException invalid) { nanab.setError(invalid.getMessage()); return; }
            try { razzReserve = parseReserve(razz.getText().toString()); }
            catch (IllegalArgumentException invalid) { razz.setError(invalid.getMessage()); return; }
            boolean feedPinap = pinap.isChecked();
            int pinapReserveValue;
            if (feedPinap) {
                try { pinapReserveValue = parseReserve(pinapReserve.getText().toString()); }
                catch (IllegalArgumentException invalid) { pinapReserve.setError(invalid.getMessage()); return; }
            } else {
                pinapReserveValue = reserveOr(pinapReserve.getText().toString(), 50);
            }
            try { OneShotAutomation.startRemoteFeed(nanabReserve, razzReserve, feedPinap, pinapReserveValue); }
            catch (IllegalArgumentException | IllegalStateException refused) { toast(activity, refused.getMessage()); }
            update.run();
        });
        stop.setOnClickListener(v -> { OneShotAutomation.stopRemoteFeed(); update.run(); });
        DialogLifecycle.bind(activity, dialog, () -> handler.removeCallbacks(refresh));
        dialog.setOnShowListener(d -> {
            MapTheme.style(body); MapTheme.styleButtons(dialog);
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(MapTheme.surface()));
            handler.post(refresh);
        });
        dialog.show();
    }

    private static EditText numberField(Context ui, String initial) {
        EditText field = new EditText(ui); field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER); field.setText(initial); return field;
    }

    /** The current engine bearing is the sensible default, falling back to due north if non-finite. */
    private static String defaultHeading() {
        double bearing = Control.engine.bearing;
        if (!Double.isFinite(bearing)) return "0";
        int heading = (((int) Math.round(bearing)) % 360 + 360) % 360;
        return String.valueOf(heading);
    }

    private static int parseHeading(String value) {
        try { int n = Integer.parseInt(value.trim()); if (n >= 0 && n <= 359) return n; }
        catch (NumberFormatException ignored) {}
        throw new IllegalArgumentException("Enter a heading from 0 to 359.");
    }

    private static int parseReserve(String value) {
        try { int n = Integer.parseInt(value.trim()); if (n >= 0 && n <= 1000) return n; }
        catch (NumberFormatException ignored) {}
        throw new IllegalArgumentException("Enter a whole number from 0 to 1000.");
    }

    private static int reserveOr(String value, int fallback) {
        try { int n = Integer.parseInt(value.trim()); if (n >= 0 && n <= 1000) return n; }
        catch (NumberFormatException ignored) {}
        return fallback;
    }

    private static void toast(Activity activity, String message) {
        Toast.makeText(activity, message == null || message.isEmpty() ? I18n.t("Could not start.") : message, Toast.LENGTH_SHORT).show();
    }
}
