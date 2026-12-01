package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;
import java.util.Properties;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Field research automation: auto-claim completed field research and auto-remove selected tasks.
 * Preferences persist with Control's other settings; the native coordinator reads {@link #config()}
 * on its transport loop and reports the observed task catalog and request results to
 * {@link #publish(String)}.
 */
public final class ResearchSettings {
    private ResearchSettings() {}
    private static final ResearchPreferences preferences = new ResearchPreferences();
    private static final Object LOCK = new Object();
    private static String message = "";
    private static int claimed, removed, caught;
    // Session-only opt-in; no quest IDs, snapshot or preview preferences are written to disk.
    private static volatile boolean previewRequested;
    private static String previewText = "";
    private static long previewAt;
    private static String tr(String en, String pt) { return "pt-BR".equals(I18n.language()) ? pt : I18n.t(en); }
    private static void setPreview(boolean on) {
        synchronized (LOCK) { previewRequested = on; previewText = ""; previewAt = 0; }
    }
    public static void publishPreview(String detail) {
        synchronized (LOCK) {
            if (!previewRequested || !Control.questPreviewAllowed()) return;
            try {
                JSONObject o = new JSONObject(detail);
                JSONArray rows = o.getJSONArray("rows");
                if (rows.length() > 82 || detail.length() > 16000) throw new IllegalArgumentException("Preview bounds");
                StringBuilder out = new StringBuilder();
                boolean limboHeading = false;
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.getJSONObject(i);
                    String task = row.getString("d"), reward = row.getString("r");
                    String kind = row.optString("k", ""); int slot = row.optInt("slot", 0), species = row.optInt("species", -1);
                    boolean limbo = "limbo".equals(kind);
                    if ((!limbo && !"reward".equals(kind)) || slot < 1 || slot > (limbo ? 200 : 16) ||
                        species < 0 || task.length() > 512 || reward.length() > 512 ||
                        (species > 0 && reward.isEmpty()) || (limboHeading && !limbo))
                        throw new IllegalArgumentException("Preview row");
                    if (out.length() > 0) out.append("\n\n");
                    if (limbo && !limboHeading) {
                        out.append(tr("Accumulated encounters (Limbo)", "Encontros acumulados (Limbo)")).append("\n");
                        limboHeading = true;
                    }
                    if (limbo) out.append('#').append(slot).append(" · ");
                    else out.append(row.optBoolean("ready") ? "✓ " : "• ").append(task).append("\n")
                        .append(tr("Reward ", "Recompensa ")).append(slot).append(" · ");
                    out.append(species == 0 ? tr("Unknown Pokémon", "Pokémon desconhecido") : reward);
                }
                if (out.length() == 0) out.append(tr("No active encounter rewards found.", "Nenhuma recompensa de encontro ativa encontrada."));
                if (o.optBoolean("truncated")) out.append("\n").append(tr("Some rewards could not be read.", "Algumas recompensas não puderam ser lidas."));
                previewText = out.toString(); previewAt = android.os.SystemClock.elapsedRealtime();
            } catch (Exception invalid) { previewText = ""; previewAt = 0; }
        }
    }
    private static String currentPreview() {
        synchronized (LOCK) {
            if (!previewRequested || !Control.questPreviewAllowed()) { previewText = ""; previewAt = 0; return ""; }
            if (previewAt == 0 || android.os.SystemClock.elapsedRealtime() - previewAt > 6000)
                return tr("Waiting for current research data…", "Aguardando dados das pesquisas atuais…");
            return previewText;
        }
    }
    // Categories the player opened in the Research dialog (UI thread only); closed until opened, and
    // remembered until the game restarts.
    private static final java.util.Set<String> expanded = new java.util.HashSet<>();

    public static void read(Properties p) { setPreview(false); preferences.read(p); }
    public static void write(Properties p) { preferences.write(p); }
    public static String config() {
        String base = preferences.config();
        return previewRequested && Control.questPreviewAllowed() ? "R3|1|" + base.substring(3) : base;
    }

    /** Native "research" events: the observed catalog, or one request result. */
    public static void publish(String detail) {
        try {
            JSONObject o = new JSONObject(detail);
            String phase = o.optString("phase", "");
            if ("catalog".equals(phase)) {
                JSONArray tasks = o.optJSONArray("tasks");
                boolean changed = false;
                for (int i = 0; tasks != null && i < tasks.length(); i++) {
                    JSONObject t = tasks.optJSONObject(i);
                    if (t != null) changed |= preferences.observe(t.optString("t"), t.optString("d"), t.optString("r"), t.optString("c"));
                }
                if (changed) Control.saveSettings();
                return;
            }
            synchronized (LOCK) {
                if ("claimed".equals(phase)) claimed++;
                if ("removed".equals(phase)) removed++;
                if ("caught".equals(phase)) caught++;
                message = o.optString("message", "");
            }
        } catch (Exception ignored) {}
    }

    static String status() {
        synchronized (LOCK) {
            String counts = "This session: claimed " + claimed + ", removed " + removed + ", caught " + caught;
            return message.isEmpty() ? counts : counts + "\nLast: " + message;
        }
    }

    public static void show(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        Context ui = MapTheme.wrap(activity);
        LinearLayout body = new LinearLayout(ui); body.setOrientation(LinearLayout.VERTICAL);
        int pad = MapTheme.dp(ui, 16); body.setPadding(pad, pad, pad, pad);

        setPreview(false);
        CheckBox preview = new CheckBox(ui);
        preview.setText(tr("Quest Preview (experimental)", "Prévia de recompensas (experimental)"));
        preview.setChecked(false); body.addView(preview);
        TextView previewHelp = new TextView(ui);
        previewHelp.setText(tr("Shows current field rewards and accumulated encounters when known. Read-only: no claim or encounter. The game's button is unchanged.",
            "Mostra recompensas de campo e encontros acumulados quando conhecidos. Somente leitura: não resgata nem inicia encontros. O botão do jogo não é alterado."));
        body.addView(previewHelp);
        TextView previewResult = new TextView(ui); previewResult.setVisibility(android.view.View.GONE); body.addView(previewResult);
        preview.setOnCheckedChangeListener((v, on) -> {
            setPreview(on);
            previewResult.setVisibility(on ? android.view.View.VISIBLE : android.view.View.GONE);
            previewResult.setText(currentPreview());
        });
        CheckBox claim = new CheckBox(ui); claim.setText(I18n.t("Auto-claim completed field research"));
        claim.setChecked(preferences.claim()); body.addView(claim);
        TextView claimHelp = new TextView(ui);
        claimHelp.setText(I18n.t("Claims field research once its goal is met. Pokémon encounter rewards wait in the game's research view for you to catch. Special, timed and story research stay manual."));
        body.addView(claimHelp);

        CheckBox remove = new CheckBox(ui); remove.setText(I18n.t("Auto-delete selected tasks"));
        remove.setChecked(preferences.remove()); body.addView(remove);
        TextView removeHelp = new TextView(ui);
        removeHelp.setText(I18n.t("Deletes unfinished field research whose task is ticked below. Gym bonus tasks are never deleted."));
        body.addView(removeHelp);

        CheckBox catchEncounters = new CheckBox(ui); catchEncounters.setText(I18n.t("Auto-catch research encounters"));
        catchEncounters.setChecked(preferences.catchEncounters()); body.addView(catchEncounters);
        TextView catchHelp = new TextView(ui);
        catchHelp.setText(I18n.t("Catches waiting field research encounters without the encounter screen, using your VGP+ ball and throw settings. Each throw uses a ball. Caught Pokémon follow your transfer rules, including Keep All. Works alongside VGP."));
        body.addView(catchHelp);

        EditText search = new EditText(ui); search.setHint(I18n.t("Search tasks or rewards")); search.setSingleLine(true);
        body.addView(search);
        TextView empty = new TextView(ui);
        empty.setText(I18n.t("No field research seen yet. Tasks appear here as the game gives them to you while PGS runs."));
        body.addView(empty);
        LinearLayout list = new LinearLayout(ui); list.setOrientation(LinearLayout.VERTICAL); body.addView(list);
        TextView status = new TextView(ui); status.setText(status()); body.addView(status);

        Runnable[] fill = new Runnable[1];
        Runnable refill = () -> list.post(fill[0]);
        fill[0] = () -> {
            list.removeAllViews();
            String query = search.getText().toString().trim();
            List<String[]> tasks = preferences.tasks(query);
            empty.setVisibility(tasks.isEmpty() && query.isEmpty() ? android.view.View.VISIBLE : android.view.View.GONE);
            // Different tasks can share their text and reward (an event and a season "Win a raid");
            // the game's task ID tells those rows apart.
            java.util.Map<String, Integer> same = new java.util.HashMap<>();
            for (String[] task : tasks) same.merge(task[1] + "\n" + task[2], 1, Integer::sum);
            for (String category : ResearchPreferences.CATEGORIES) {
                List<String> templates = new java.util.ArrayList<>();
                int picked = 0;
                for (String[] task : tasks) if (task[3].equals(category)) {
                    templates.add(task[0]);
                    if (preferences.selected(task[0])) picked++;
                }
                if (templates.isEmpty()) continue;
                // A search opens every category with a match; otherwise the player's choice holds.
                boolean open = !query.isEmpty() || expanded.contains(category);
                list.addView(categoryHeader(ui, activity, category, templates, picked, open, query.isEmpty(), refill));
                if (open) for (String[] task : tasks) if (task[3].equals(category)) list.addView(taskRow(ui, activity, task, same, refill));
            }
            MapTheme.style(list);
        };
        claim.setOnCheckedChangeListener((v, on) -> { preferences.setClaim(on); Control.saveSettings(); });
        remove.setOnCheckedChangeListener((v, on) -> { preferences.setRemove(on); Control.saveSettings(); });
        catchEncounters.setOnCheckedChangeListener((v, on) -> { preferences.setCatchEncounters(on); Control.saveSettings(); });
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { fill[0].run(); }
        });
        fill[0].run();

        ScrollView scroll = new ScrollView(ui); scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(ui).setTitle(I18n.t("Research")).setView(scroll)
            .setPositiveButton(I18n.t("Done"), null).create();
        Handler handler = new Handler(Looper.getMainLooper());
        Runnable refresh = new Runnable() {
            public void run() { if (dialog.isShowing()) {
                status.setText(status());
                if (preview.isChecked()) previewResult.setText(currentPreview());
                handler.postDelayed(this, 1000);
            } }
        };
        DialogLifecycle.bind(activity, dialog, () -> { setPreview(false); handler.removeCallbacks(refresh); });
        dialog.setOnShowListener(d -> {
            MapTheme.style(body); MapTheme.styleButtons(dialog);
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(MapTheme.surface()));
            handler.post(refresh);
        });
        dialog.show();
    }

    private static String categoryName(String category) {
        if (ResearchPreferences.ENCOUNTER.equals(category)) return "Encounter";
        if (ResearchPreferences.EVENT.equals(category)) return "Event";
        return "Item";
    }

    /**
     * A category's header: tapping its name opens or closes it, and its All box ticks or clears every
     * task it lists (only the search matches while a search is typed).
     */
    private static LinearLayout categoryHeader(Context ui, Activity activity, String category, List<String> templates,
                                               int picked, boolean open, boolean collapsible, Runnable refill) {
        LinearLayout row = new LinearLayout(ui);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(0, MapTheme.dp(ui, 12), 0, MapTheme.dp(ui, 4));
        TextView title = new TextView(ui);
        String text = (collapsible ? (open ? "▾ " : "▸ ") : "") + categoryName(category) + " (" + templates.size() + ")";
        if (picked > 0) text += " · " + picked + " ticked";
        title.setText(text);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setPadding(0, MapTheme.dp(ui, 8), 0, MapTheme.dp(ui, 8));
        if (collapsible) title.setOnClickListener(v -> {
            if (!expanded.remove(category)) expanded.add(category);
            refill.run();
        });
        row.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        CheckBox all = new CheckBox(ui);
        all.setText(I18n.t("All"));
        all.setChecked(picked == templates.size());
        all.setOnCheckedChangeListener((v, on) -> {
            try { preferences.selectAll(templates, on); Control.saveSettings(); }
            catch (IllegalArgumentException refused) { toast(activity, refused.getMessage()); }
            refill.run();
        });
        row.addView(all);
        return row;
    }

    private static CheckBox taskRow(Context ui, Activity activity, String[] task, java.util.Map<String, Integer> same,
                                    Runnable refill) {
        CheckBox box = new CheckBox(ui);
        String label = task[2].isEmpty() ? task[1] : task[1] + "\n" + task[2];
        if (same.get(task[1] + "\n" + task[2]) > 1) label += "\n" + task[0];
        box.setText(label);
        box.setChecked(preferences.selected(task[0]));
        box.setOnCheckedChangeListener((v, on) -> {
            try { preferences.select(task[0], on); Control.saveSettings(); }
            catch (IllegalArgumentException refused) { toast(activity, refused.getMessage()); }
            refill.run();
        });
        return box;
    }

    private static void toast(Activity activity, String text) {
        Toast.makeText(activity, text == null || text.isEmpty() ? I18n.t("Not saved.") : text, Toast.LENGTH_SHORT).show();
    }
}
