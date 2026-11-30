package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * "Auto Max" dialog in Automation. Edits a detached {@link AutoMaxPreferences} draft; every change is
 * saved through {@link AutoMax#configure}, and Start freezes it for the session. Settings are locked
 * while a session runs.
 */
public final class AutoMaxDialog {
    private AutoMaxDialog() {}

    public static void show(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        Context ui = MapTheme.wrap(activity);
        LinearLayout body = new LinearLayout(ui); body.setOrientation(LinearLayout.VERTICAL);
        int pad = MapTheme.dp(ui, 16); body.setPadding(pad, pad, pad, pad);

        final AutoMaxPreferences draft = AutoMax.preferences();
        final org.json.JSONObject[] names = {null};

        TextView status = new TextView(ui); body.addView(status);

        final TextView tiers = button(body, "");
        final TextView bosses = button(body, "");
        final TextView maxBattles = button(body, "");
        final TextView minPlayers = button(body, "");
        final TextView travel = button(body, "");
        final TextView distance = button(body, "");
        final CheckBox station = new CheckBox(ui);
        station.setText(I18n.t("Add a Pokémon to the Power Spot")); body.addView(station);
        final CheckBox collect = new CheckBox(ui);
        collect.setText(I18n.t("Collect Max Particles")); body.addView(collect);

        final Button start = new Button(ui); start.setAllCaps(false); start.setText(I18n.t("Start")); body.addView(start);
        final Button stop = new Button(ui); stop.setAllCaps(false); stop.setText(I18n.t("Stop")); body.addView(stop);

        final boolean[] refreshing = {false};
        final View[] config = {tiers, bosses, maxBattles, minPlayers, travel, distance, station, collect};
        final Runnable update = () -> {
            refreshing[0] = true;
            boolean running = AutoMax.running();
            status.setText(AutoMax.status());
            tiers.setText(I18n.t("Battles") + ": " + localizedTiers(draft.tierMask));
            bosses.setText(I18n.t("Bosses") + ": " + bossSummary(draft.bosses, names[0]));
            maxBattles.setText(I18n.t("Maximum battles") + ": " + draft.maxBattles);
            minPlayers.setText(I18n.t("Minimum trainers") + ": " + draft.minPlayers);
            travel.setText(I18n.t("Travel to Power Spots") + ": " + I18n.t(draft.walk ? "Walk" : "Teleport"));
            distance.setText(I18n.t("Stay within") + ": " + I18n.t(AutoMaxPreferences.distanceSummary(draft.maxDistanceKm)));
            station.setChecked(draft.station);
            collect.setChecked(draft.collect);
            for (View v : config) SettingsUi.enabled(v, !running);
            start.setEnabled(!running);
            stop.setEnabled(running);
            refreshing[0] = false;
        };

        tiers.setOnClickListener(v -> tierPicker(activity, draft, update));
        bosses.setOnClickListener(v -> PokemonSpeciesDialog.showRaid(activity, I18n.t("Max Battle bosses"), I18n.t("bosses"),
            AutoRaidPreferences.MAX_BOSSES, () -> draft.bosses, value -> {
                draft.bosses = AutoRaidPreferences.normalizeBosses(value);
                apply(activity, draft, update);
            }, null, I18n.t("Any boss (no selection)")));
        maxBattles.setOnClickListener(v -> intInput(activity, draft, update, I18n.format("Maximum battles (%1$s-%2$s)", AutoMaxPreferences.MAX_BATTLES_MIN, AutoMaxPreferences.MAX_BATTLES_MAX),
            AutoMaxPreferences.MAX_BATTLES_MIN, AutoMaxPreferences.MAX_BATTLES_MAX, draft.maxBattles, n -> draft.maxBattles = n));
        minPlayers.setOnClickListener(v -> intInput(activity, draft, update, I18n.format("Minimum trainers in the lobby, including you (%1$s-%2$s)", AutoMaxPreferences.MIN_PLAYERS_MIN, AutoMaxPreferences.MIN_PLAYERS_MAX),
            AutoMaxPreferences.MIN_PLAYERS_MIN, AutoMaxPreferences.MIN_PLAYERS_MAX, draft.minPlayers, n -> draft.minPlayers = n));
        travel.setOnClickListener(v -> choose(activity, I18n.t("Travel to Power Spots"), new String[]{
            I18n.t("Walk\nMove there at walking speed"),
            I18n.t("Teleport\nJump straight to the Power Spot (waits for cooldown before battling)")
        }, i -> { draft.walk = i == 0; apply(activity, draft, update); }));
        distance.setOnClickListener(v -> {
            final int[] choices = AutoMaxPreferences.DISTANCE_CHOICES_KM;
            String[] labels = new String[choices.length];
            for (int i = 0; i < choices.length; i++)
                labels[i] = choices[i] == 0 ? I18n.t("No limit\nGo to the nearest Power Spot wherever it is")
                    : I18n.format("%1$s km\nOnly Power Spots within %1$s km of where you press Start", choices[i]);
            choose(activity, I18n.t("Stay within"), labels, i -> { draft.maxDistanceKm = choices[i]; apply(activity, draft, update); });
        });
        station.setOnCheckedChangeListener((v, on) -> { if (!refreshing[0]) { draft.station = on; apply(activity, draft, update); } });
        collect.setOnCheckedChangeListener((v, on) -> { if (!refreshing[0]) { draft.collect = on; apply(activity, draft, update); } });

        start.setOnClickListener(v -> {
            try { AutoMax.start(draft); }
            catch (IllegalArgumentException | IllegalStateException refused) { toast(activity, refused.getMessage()); }
            update.run();
        });
        stop.setOnClickListener(v -> { AutoMax.stop(); update.run(); });

        update.run();
        ScrollView scroll = new ScrollView(ui); scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(ui).setTitle(I18n.t("Auto Max")).setView(scroll)
            .setPositiveButton(I18n.t("Done"), null).create();
        Handler handler = new Handler(Looper.getMainLooper());
        Runnable refresh = new Runnable() {
            public void run() { if (dialog.isShowing()) { update.run(); handler.postDelayed(this, 1000); } }
        };
        DialogLifecycle.bind(activity, dialog, () -> handler.removeCallbacks(refresh));
        dialog.setOnShowListener(d -> {
            MapTheme.style(body); MapTheme.styleButtons(dialog);
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(MapTheme.surface()));
            handler.post(refresh);
        });
        dialog.show();
        new Thread(() -> {
            org.json.JSONObject loaded = PokemonSpeciesDialog.readNames(activity);
            activity.runOnUiThread(() -> {
                if (!dialog.isShowing() || activity.isFinishing() || activity.isDestroyed()) return;
                names[0] = loaded;
                update.run();
            });
        }, "pgs-max-names").start();
    }

    /** Saves the draft through the controller, reverting it and reporting any rejection. */
    private static void apply(Activity activity, AutoMaxPreferences draft, Runnable update) {
        try { AutoMax.configure(draft); }
        catch (IllegalArgumentException | IllegalStateException refused) {
            java.util.Properties saved = new java.util.Properties();
            AutoMax.preferences().write(saved); draft.read(saved);
            toast(activity, refused.getMessage());
        }
        update.run();
    }

    private static String localizedTiers(int mask) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < AutoMaxPreferences.TIER_LABELS.length; i++)
            if ((mask & (1 << i)) != 0) { if (out.length() > 0) out.append(", "); out.append(I18n.t(AutoMaxPreferences.TIER_LABELS[i])); }
        return out.length() == 0 ? I18n.t("None") : out.toString();
    }

    private static String bossSummary(String bosses, org.json.JSONObject names) {
        if (bosses == null || bosses.isEmpty()) return I18n.t("Any");
        String[] ids = bosses.split(",");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < Math.min(3, ids.length); i++) {
            if (i > 0) out.append(", ");
            String name = names == null ? "" : names.optString(ids[i], "");
            out.append(name.isEmpty() ? "#" + ids[i] : name);
        }
        if (ids.length > 3) out.append(I18n.format(" +%1$s more", ids.length - 3));
        return out.toString();
    }

    private static void tierPicker(Activity a, AutoMaxPreferences draft, Runnable update) {
        Context ui = MapTheme.wrap(a);
        LinearLayout body = new LinearLayout(ui); body.setOrientation(LinearLayout.VERTICAL);
        final int[] mask = {draft.tierMask};
        for (int i = 0; i < AutoMaxPreferences.TIER_LABELS.length; i++) {
            final int bit = 1 << i;
            CheckBox row = new CheckBox(ui); row.setText(I18n.t(AutoMaxPreferences.TIER_LABELS[i]));
            row.setChecked((mask[0] & bit) != 0);
            row.setOnCheckedChangeListener((v, on) -> { if (on) mask[0] |= bit; else mask[0] &= ~bit; });
            body.addView(row);
        }
        ScrollView scroll = new ScrollView(ui); scroll.addView(body);
        AlertDialog d = new AlertDialog.Builder(ui).setTitle(I18n.t("Max Battles")).setView(scroll)
            .setPositiveButton(I18n.t("Save"), null).setNegativeButton(I18n.t("Cancel"), null).create();
        DialogLifecycle.bind(a, d, null);
        d.setOnShowListener(x -> { MapTheme.style(body); MapTheme.styleButtons(d);
            d.getWindow().setBackgroundDrawable(new ColorDrawable(MapTheme.surface()));
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (mask[0] == 0) { toast(a, I18n.t("Choose at least one kind of Max Battle.")); return; }
                draft.tierMask = mask[0]; apply(a, draft, update); d.dismiss();
            });
        });
        d.show();
    }

    private interface Chosen { void pick(int index); }

    private static void choose(Activity a, String title, String[] labels, Chosen chosen) {
        Context ui = MapTheme.wrap(a);
        AlertDialog d = new AlertDialog.Builder(ui).setTitle(title).setNegativeButton(I18n.t("Cancel"), null).create();
        ChoiceList.attach(d, labels, chosen::pick);
        DialogLifecycle.bind(a, d, null);
        d.setOnShowListener(x -> { MapTheme.styleButtons(d);
            d.getWindow().setBackgroundDrawable(new ColorDrawable(MapTheme.surface()));
        });
        d.show();
    }

    private interface IntSetter { void set(int value); }

    private static void intInput(Activity a, AutoMaxPreferences draft, Runnable update, String title, int min, int max,
                                 int current, IntSetter save) {
        Context ui = MapTheme.wrap(a);
        EditText edit = new EditText(ui); edit.setSingleLine(true); edit.setText(String.valueOf(current));
        edit.setInputType(InputType.TYPE_CLASS_NUMBER);
        AlertDialog d = new AlertDialog.Builder(ui).setTitle(title).setView(edit)
            .setPositiveButton(I18n.t("Save"), null).setNegativeButton(I18n.t("Cancel"), null).create();
        DialogLifecycle.bind(a, d, null);
        d.setOnShowListener(x -> { MapTheme.style(edit); MapTheme.styleButtons(d);
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w -> {
                try {
                    int n = Integer.parseInt(edit.getText().toString().trim());
                    if (n < min || n > max) throw new NumberFormatException();
                    save.set(n); apply(a, draft, update); d.dismiss();
                } catch (NumberFormatException e) { edit.setError(I18n.format("Enter a whole number from %1$s to %2$s.", min, max)); }
            });
        });
        d.show();
    }

    private static TextView button(LinearLayout body, String text) {
        Button b = new Button(body.getContext()); b.setText(I18n.t(text)); b.setAllCaps(false); body.addView(b); return b;
    }

    private static void toast(Activity activity, String message) {
        Toast.makeText(activity, message == null || message.isEmpty() ? I18n.t("Could not update Auto Max.") : I18n.t(message),
            Toast.LENGTH_SHORT).show();
    }
}
