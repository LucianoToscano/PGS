package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Field research automation: auto-claim completed field research and auto-remove selected tasks.
 * Preferences persist with Control's other settings; the native coordinator reads {@link #config()}
 * on its transport loop and reports the observed task catalog and request results to
 * {@link #publish(String)}.
 *
 * <p>The read-only card preview (PGS #525 / issue #124) lives here too. Native publishes a bounded
 * frame of the current quests' encounter rewards as the ephemeral "quest-preview" event; Control keeps
 * it out of the log and out of LiveShare, and this class applies it to {@link QuestPreviewData}, which
 * places the Pokemon sprite and name on the reward card. The preview shares no switch with
 * claim/remove/catch: with only the preview on, the native side publishes labels and takes no action.
 */
public final class ResearchSettings {
    private ResearchSettings() {}
    private static final ResearchPreferences preferences = new ResearchPreferences();
    private static final Object LOCK = new Object();
    private static String message = "";
    private static int claimed, removed, caught;
    /** What the cards show. Rebuilt from scratch on every account/session change; never persisted. */
    private static final QuestPreviewData previewData = new QuestPreviewData();
    /** Last applied frame's clock, so a delayed callback cannot replace a newer one. */
    private static long previewAt;
    private static String previewSession="", previewAccount="";
    /** Dialog-only cache visibility. The native reward preview follows the saved switch and verified account. */
    private static volatile boolean previewVisible;
    private static volatile String questCardStatus="";
    static String cardStatus() { return preferences.preview() && Control.questPreviewAllowed() ? questCardStatus : ""; }
    static void publishCardStatus(String detail) {
        if (!preferences.preview() || !Control.questPreviewAllowed() || detail==null || detail.length()>512) return;
        try { questCardStatus=new org.json.JSONObject(detail).optString("message",""); } catch(Exception ignored) {}
    }
    // Categories the player opened in the Research dialog (UI thread only); closed until opened, and
    // remembered until the game restarts.
    private static final java.util.Set<String> expanded = new java.util.HashSet<>();

    public static void read(Properties p) { preferences.read(p); resetPreview(); }
    public static void write(Properties p) { preferences.write(p); }
    public static String config() {
        String base=preferences.config();
        if (!base.startsWith("R3|1|")) return base;
        String account=Control.questPreviewAllowed() ? Control.accountId() : "";
        synchronized (LOCK) {
            if (account==null || account.isEmpty()) {
                if (!previewSession.isEmpty()) resetPreview();
                return "R2|"+base.substring(5);
            }
            if (previewSession.isEmpty() || !account.equals(previewAccount)) {
                resetPreview();
                previewAccount=account;
                previewSession=java.util.UUID.randomUUID().toString().replace("-","").substring(0,16);
            }
            return "R4|"+previewSession+"|"+base.substring(5);
        }
    }

    /**
     * Drops every card label, accumulated-encounter entry and manual selection. Called on an account
     * switch, a logout, a dialog close, a settings reload and a host stop: a reward read under one
     * account is never shown under another, and a stale id is never actioned.
     */
    static void resetPreview() {
        synchronized (LOCK) { previewData.reset(); previewAt = 0; previewSession=""; previewAccount=""; questCardStatus=""; }
    }
    static QuestPreviewData previewData() { return previewData; }
    static boolean previewEnabled() { return preferences.preview(); }
    static void setPreview(boolean on) { if (preferences.preview()==on) return; preferences.setPreview(on); resetPreview(); Control.saveSettings(); }

    /** Native "quest-preview": one bounded frame. Ephemeral; never logged, persisted or shared. */
    public static void publishPreview(String detail) {
        synchronized (LOCK) {
            if (!preferences.preview() || !Control.questPreviewAllowed() ||
                !QuestPreviewData.sameAccount(previewAccount,Control.accountId())) { resetPreview(); return; }
            if (!previewVisible) return; // native card remains enabled, no dialog cache
            long now = android.os.SystemClock.elapsedRealtime();
            QuestPreviewData.Frame frame = QuestPreviewCollector.parse(detail,previewAccount,previewSession,previewAt,now);
            if (frame == null) return;
            previewData.apply(frame);
            previewAt = frame.at;
        }
    }

    /** A card label for this quest instance's first revealed reward, or "" to keep the game's "?". */
    public static String cardLabel(String questId) {
        if (!currentPreview()) return "";
        List<QuestPreviewData.Row> rows=previewData.rowsFor("q:"+questId);
        return rows.size()==1?QuestPreviewData.label(rows.get(0)):"";
    }

    private static boolean currentPreview() {
        return previewVisible && preferences.preview() && Control.questPreviewAllowed()
            && QuestPreviewData.sameAccount(previewData.account(),Control.accountId())
            && previewData.fresh(android.os.SystemClock.elapsedRealtime());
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

        body.addView(cardPreview(ui));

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
            java.util.List<String[]> tasks = preferences.tasks(query);
            empty.setVisibility(tasks.isEmpty() && query.isEmpty() ? android.view.View.VISIBLE : android.view.View.GONE);
            // Different tasks can share their text and reward (an event and a season "Win a raid");
            // the game's task ID tells those rows apart.
            java.util.Map<String, Integer> same = new java.util.HashMap<>();
            for (String[] task : tasks) same.merge(task[1] + "\n" + task[2], 1, Integer::sum);
            for (String category : ResearchPreferences.CATEGORIES) {
                java.util.List<String> templates = new java.util.ArrayList<>();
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
                if(cardDiagnostic!=null)cardDiagnostic.setText(cardStatus());
                handler.postDelayed(this, 1000);
            } }
        };
        DialogLifecycle.bind(activity, dialog, () -> {
            previewVisible = false;
            synchronized (LOCK) { previewData.reset(); previewAt=0; } // clear only dialog rows and selection
            cardDiagnostic=null;
            handler.removeCallbacks(refresh);
        });
        dialog.setOnShowListener(d -> {
            synchronized (LOCK) { previewData.reset(); previewAt=0; previewVisible = true; }
            MapTheme.style(body); MapTheme.styleButtons(dialog);
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(MapTheme.surface()));
            if(cardDiagnostic!=null)cardDiagnostic.setText(cardStatus());
            handler.post(refresh);
        });
        dialog.show();
    }

    // ---- Native quest preview (PGS #525) ---------------------------------------------------------
    // Only the preference, help and technical status are displayed here.
    private static TextView cardDiagnostic;
    private static LinearLayout cardPreview(Context ui) {
        LinearLayout box = new LinearLayout(ui);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, MapTheme.dp(ui, 8), 0, MapTheme.dp(ui, 8));
        CheckBox toggle = new CheckBox(ui);
        toggle.setText(I18n.t("Show reward Pokemon on research cards"));
        toggle.setChecked(preferences.preview());
        box.addView(toggle);
        TextView help = new TextView(ui);
        help.setText(I18n.t("Read-only. Shows the Pokemon a current field research card will reward, with its sprite, before you claim it. Shows form, gender, shiny, IVs and CP only when the game sends them. Unknown or ambiguous rewards keep the game's question mark. It never claims, deletes, starts or catches anything."));
        help.setTextSize(12f);
        box.addView(help);
        TextView nativeStatus = new TextView(ui);
        nativeStatus.setTextSize(12f);
        nativeStatus.setText(cardStatus());
        box.addView(nativeStatus);
        cardDiagnostic=nativeStatus;
        toggle.setOnCheckedChangeListener((v, on) -> {
            setPreview(on);
            nativeStatus.setText(cardStatus());
        });
        return box;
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
    private static LinearLayout categoryHeader(Context ui, Activity activity, String category, java.util.List<String> templates,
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
