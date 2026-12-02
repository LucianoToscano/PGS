package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

final class PgsHundoDialog {
    private static final String TITLE = "Hundos PGS";
    private final Activity activity;
    private final Context ui;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AlertDialog dialog;
    private final EditText search;
    private final TextView status;
    private final ArrayAdapter<PgsHundoFeed.Encounter> adapter;
    private final List<PgsHundoFeed.Encounter> encounters = new ArrayList<>();
    private JSONObject names;
    private AlertDialog detail;
    private AlertDialog map;
    private long fetchedAt;
    private boolean loaded;
    private boolean unavailable;
    private boolean closed;

    static void show(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        new PgsHundoDialog(activity).dialog.show();
    }

    private PgsHundoDialog(Activity activity) {
        this.activity = activity;
        ui = FeedTheme.wrap(activity);
        LinearLayout root = new LinearLayout(ui);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = MapTheme.dp(ui, 16);
        root.setPadding(padding, 0, padding, 0);
        search = new EditText(ui);
        search.setSingleLine(true);
        search.setHint(I18n.t("Pokémon name or Pokédex number"));
        root.addView(search);
        status = new TextView(ui);
        status.setText(I18n.format("Loading %1$s options…", TITLE));
        root.addView(status);
        ListView list = new ListView(ui);
        adapter = new ArrayAdapter<PgsHundoFeed.Encounter>(ui, android.R.layout.simple_list_item_2, android.R.id.text1) {
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                View row = super.getView(position, recycled, parent);
                PgsHundoFeed.Encounter entry = getItem(position);
                ((TextView) row.findViewById(android.R.id.text1)).setText(name(entry));
                ((TextView) row.findViewById(android.R.id.text2)).setText(summary(entry));
                return row;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> showDetail(adapter.getItem(position)));
        root.addView(list, new LinearLayout.LayoutParams(-1, MapTheme.dp(ui, 320)));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            public void onTextChanged(CharSequence text, int start, int before, int count) { render(); }
            public void afterTextChanged(Editable text) {}
        });
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        dialog = new AlertDialog.Builder(ui).setTitle(TITLE).setView(root)
            .setNegativeButton(I18n.t("Close"), null).create();
        DialogLifecycle.bind(activity, dialog, this::close);
        dialog.setOnShowListener(ignored -> {
            MapTheme.styleButtons(dialog);
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            refresh();
            handler.postDelayed(clock, 5_000L);
        });
    }

    private final Runnable clock = new Runnable() {
        @Override public void run() {
            render();
            handler.postDelayed(this, 5_000L);
        }
    };

    private void refresh() {
        worker.execute(() -> {
            JSONObject labels = PokemonSpeciesDialog.readNames(activity.getApplicationContext());
            PgsHundoFeed.Snapshot result;
            try { result = PgsHundoFeed.read(); }
            catch (Exception ignored) { result = null; }
            PgsHundoFeed.Snapshot snapshot = result;
            handler.post(() -> {
                if (closed) return;
                if (labels != null) names = labels;
                unavailable = snapshot == null;
                if (snapshot != null) {
                    loaded = true;
                    fetchedAt = snapshot.fetchedAt;
                    encounters.clear();
                    encounters.addAll(snapshot.encounters);
                    encounters.sort(Comparator.comparingLong(entry -> entry.expiresAt));
                }
                render();
                handler.postDelayed(this::refresh, PgsHundoFeed.POLL_MS);
            });
        });
    }

    private void render() {
        String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        List<PgsHundoFeed.Encounter> matches = new ArrayList<>();
        for (PgsHundoFeed.Encounter entry : encounters) {
            if (entry.expiresAt > now && (query.isEmpty() || name(entry).toLowerCase(Locale.ROOT).contains(query)
                || ("#" + entry.dex).equals(query) || String.valueOf(entry.dex).equals(query))) matches.add(entry);
        }
        adapter.setNotifyOnChange(false);
        adapter.clear();
        adapter.addAll(matches);
        adapter.notifyDataSetChanged();
        if (unavailable) status.setText(I18n.t("Could not refresh the feed.") + " · " + I18n.t("Results") + " " + matches.size());
        else if (fetchedAt > 0) status.setText(I18n.format("%1$d results · feed age %2$d min",
            matches.size(), Math.max(0L, (now - fetchedAt) / 60_000L)));
        else if (loaded) status.setText(I18n.t("Results") + " " + matches.size());
    }

    private String name(PgsHundoFeed.Encounter entry) {
        String fallback = "#" + entry.dex;
        return names == null ? fallback : names.optString(String.valueOf(entry.dex), fallback);
    }

    private String summary(PgsHundoFeed.Encounter entry) {
        long seconds = Math.max(0, (entry.expiresAt - System.currentTimeMillis()) / 1000L);
        String text = "100% IV · " + String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
        if (entry.cp > 0) text += " · CP " + entry.cp;
        if (entry.level > 0) text += " · " + I18n.format("Level %1$d", entry.level);
        return text;
    }

    private void showDetail(PgsHundoFeed.Encounter entry) {
        if (!stillActive(entry)) return;
        String coords = CoordinateClipboard.text(entry.lat, entry.lon);
        detail = new AlertDialog.Builder(ui).setTitle(name(entry))
            .setMessage(summary(entry) + "\n" + coords)
            .setNegativeButton(I18n.t("Close"), null)
            .setNeutralButton(I18n.t("Copy"), (d, which) -> {
                if (stillActive(entry)) CoordinateClipboard.copy(activity, entry.lat, entry.lon, I18n.t("Coordinates copied"));
            })
            .setPositiveButton(I18n.t("Map"), (d, which) -> {
                if (stillActive(entry)) map = WorldMapDialog.show(activity, entry.lat, entry.lon, (lat, lon) -> {
                    if (!stillActive(entry) || !Control.canEnable()) return false;
                    Control.teleport(lat, lon);
                    return true;
                });
            }).show();
    }

    private boolean stillActive(PgsHundoFeed.Encounter entry) {
        if (entry != null && entry.expiresAt > System.currentTimeMillis()) return true;
        Toast.makeText(ui, I18n.t("That result just expired."), Toast.LENGTH_SHORT).show();
        return false;
    }

    private void close() {
        closed = true;
        handler.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        if (detail != null) detail.dismiss();
        if (map != null) map.dismiss();
    }
}
