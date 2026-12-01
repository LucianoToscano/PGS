package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.InputStream;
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
    /** Set while the Research dialog is open, so the preview is only tracked with its own UI on. */
    private static volatile boolean previewVisible;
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
            if (!previewVisible || account==null || account.isEmpty()) {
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
        synchronized (LOCK) { previewData.reset(); previewAt = 0; previewSession=""; previewAccount=""; }
    }
    static QuestPreviewData previewData() { return previewData; }
    private static String previewDiagnostics = "";
    static boolean previewEnabled() { return preferences.preview(); }
    static void setPreview(boolean on) { preferences.setPreview(on); resetPreview(); Control.saveSettings(); }

    /** Native "quest-preview": one bounded frame. Ephemeral; never logged, persisted or shared. */
    public static void publishPreview(String detail) {
        synchronized (LOCK) {
            if (!preferences.preview() || !previewVisible || !Control.questPreviewAllowed() ||
                !QuestPreviewData.sameAccount(previewAccount,Control.accountId())) { resetPreview(); return; }
            long now = android.os.SystemClock.elapsedRealtime();
            QuestPreviewData.Frame frame = QuestPreviewCollector.parse(detail,previewAccount,previewSession,previewAt,now);
            if (frame == null) return;
            previewData.apply(frame);
            previewAt = frame.at;
        }
    }

    /**
     * Native "quest-preview-diagnostics": why the last scan produced what it produced. Counters and a
     * reason only — no quest id, species or task text. Shown in the panel so an empty preview can be
     * explained instead of guessed at.
     */
    public static void publishPreviewDiagnostics(String detail) {
        synchronized (LOCK) {
            if (!preferences.preview()) { previewDiagnostics = ""; return; }
            QuestPreviewData.Diagnostics d = QuestPreviewCollector.parseDiagnostics(detail);
            previewDiagnostics = d == null ? "" : d.text();
        }
    }

    static String previewDiagnostics() { return previewDiagnostics; }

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

        body.addView(cardPreview(ui, activity));
        body.addView(limboPreview(ui, activity));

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
        Runnable refreshCards = refreshable(ui, activity);
        Runnable refresh = new Runnable() {
            public void run() { if (dialog.isShowing()) {
                status.setText(status());
                // The cards follow the native frames; the countdown only refreshes what changed.
                refreshCards.run();
                handler.postDelayed(this, 1000);
            } }
        };
        DialogLifecycle.bind(activity, dialog, () -> {
            previewVisible = false;
            resetPreview();  // closing the dialog drops every label and the manual selection
            cardRows=null; limboRows=null; cardWaiting=null; limboWaiting=null;
            handler.removeCallbacks(refresh);
        });
        dialog.setOnShowListener(d -> {
            resetPreview();
            previewVisible = true;
            MapTheme.style(body); MapTheme.styleButtons(dialog);
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(MapTheme.surface()));
            // First fill after the theme is applied, so the rows are styled once and stay styled.
            refreshCards(cardRows, cardWaiting, ui, activity);
            refreshLimbo(limboRows, limboWaiting, ui);
            handler.post(refresh);
        });
        dialog.show();
    }

    // ---- card preview (PGS #525 / issue #124) ------------------------------------------------------
    /**
     * The read-only card preview: one row per current quest, with the Pokemon sprite and name the
     * native frame read for that quest instance. A quest whose species was not read keeps the game's
     * question mark: no row is completed from the task template, and a frame that has not arrived yet
     * is shown as "waiting", never as "no rewards".
     *
     * <p>Sprites come from the sprites this app already ships ({@code pgs/feed-icons/pokemon}) through
     * the same bounded {@link LruCache} the map feed uses, so no network, no new asset and no extra
     * permission is involved. Form, gender, shiny, IVs and CP are printed only when the frame carried
     * them; otherwise the label ends at the name.
     */
    private static LinearLayout cardPreview(Context ui, Activity activity) {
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
        LinearLayout rows = new LinearLayout(ui);
        rows.setOrientation(LinearLayout.VERTICAL);
        box.addView(rows);
        TextView waiting = new TextView(ui);
        waiting.setTextSize(12f);
        box.addView(waiting);
        cardRows=rows; cardWaiting=waiting;
        toggle.setOnCheckedChangeListener((v, on) -> {
            setPreview(on);
            refreshCards(rows, waiting, ui, activity);
            if(limboRows!=null) refreshLimbo(limboRows,limboWaiting,ui);
        });
        return box;
    }

    /** A runnable that redraws both preview lists from the current frame (no-op while the switch is off). */
    private static Runnable refreshable(Context ui, Activity activity) {
        return new Runnable() {
            long lastRevision=-1; boolean lastFresh,lastEnabled,lastAllowed;
            public void run() {
                boolean fresh=currentPreview(), enabled=preferences.preview(), allowed=Control.questPreviewAllowed();
                long revision=previewData.revision();
                if (revision==lastRevision && fresh==lastFresh && enabled==lastEnabled && allowed==lastAllowed) return;
                lastRevision=revision; lastFresh=fresh; lastEnabled=enabled; lastAllowed=allowed;
                if (cardRows != null) refreshCards(cardRows, cardWaiting, ui, activity);
                if (limboRows != null) refreshLimbo(limboRows, limboWaiting, ui);
            }
        };
    }
    // Only referenced from the UI thread that built the dialog; cleared on dismiss with the labels.
    private static LinearLayout cardRows, limboRows;
    private static TextView cardWaiting, limboWaiting;

    /**
     * Rebuilds the card rows in place. A destroyed activity, a hidden overlay set or a stale frame all
     * mean "show nothing and say why", never a card filled from a guess.
     */
    private static void refreshCards(LinearLayout rows, TextView waiting, Context ui, Activity activity) {
        cardRows = rows;
        cardWaiting = waiting;
        if (rows == null) return;
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        rows.removeAllViews();
        if (!preferences.preview()) { waiting.setText(""); return; }
        if (!Control.questPreviewAllowed()) {
            waiting.setText(I18n.t("Preview paused: the PGS panel is not in the foreground."));
            return;
        }
        // One row per listed quest. A quest whose species was not read is drawn with the question mark
        // where its sprite would be: absence is shown as "unknown", never filled from the task template.
        if (!currentPreview()) { waiting.setText(I18n.t("Waiting for the current research data…")); return; }
        java.util.List<String> keys = previewData.questKeys();
        int revealed = 0;
        for (String key : keys) {
            for (QuestPreviewData.Row row : previewData.rowsFor(key)) {
                boolean shown=QuestPreviewData.revealed(row);
                if (shown) revealed++;
                rows.addView(cardRow(ui,row,shown));
            }
        }
        String message = previewData.waiting()
            ? I18n.t("Waiting for the current research data…")
            : keys.isEmpty() ? I18n.t("No field research listed right now.")
            : revealed == 0 ? I18n.t("No reward could be identified; those cards keep the question mark.")
            : previewData.truncated() ? I18n.t("Some rewards could not be read; those cards keep the question mark.") : "";
        // When nothing could be identified, the reason belongs on screen, not in a support thread: it is
        // what tells the user whether the game sent no reward, the scan failed, or the panel was paused.
        String diagnostics = previewDiagnostics;
        waiting.setText(message.isEmpty() || diagnostics.isEmpty() ? message
            : message + "\n" + I18n.t("Diagnostics") + ": " + diagnostics);
        MapTheme.style(rows);
    }

    /** One card: the sprite (or the question mark), the card's task text and the reward line. */
    private static LinearLayout cardRow(Context ui, QuestPreviewData.Row row, boolean shown) {
        LinearLayout line = new LinearLayout(ui);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, MapTheme.dp(ui, 4), 0, MapTheme.dp(ui, 4));
        ImageView icon = new ImageView(ui);
        int size = MapTheme.dp(ui, 40);
        icon.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        Bitmap sprite = shown ? sprite(ui, row.species) : null;
        if (sprite != null) icon.setImageBitmap(sprite);
        else icon.setImageDrawable(questionMark(ui, size));
        line.addView(icon);
        LinearLayout text = new LinearLayout(ui);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPadding(MapTheme.dp(ui, 8), 0, 0, 0);
        TextView task = new TextView(ui);
        task.setText(row.task.isEmpty() ? I18n.t("Field research") : row.task);
        task.setTextSize(12f);
        TextView reward = new TextView(ui);
        reward.setText(shown ? QuestPreviewData.label(row) : I18n.t("Reward not identified"));
        reward.setTypeface(reward.getTypeface(), Typeface.BOLD);
        text.addView(task);
        text.addView(reward);
        line.addView(text, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return line;
    }

    /** A drawn "?" for rows that keep the game's unknown state, so the list is still readable. */
    private static android.graphics.drawable.Drawable questionMark(Context ui, int size) {
        android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable();
        dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dot.setColor(MapTheme.dark() ? 0x33ffffff : 0x22000000);
        dot.setSize(size, size);
        return dot;
    }

    // Bundled sprite cache: the same bounded budget and asset path the map feed rows use.
    private static final LruCache<String, Bitmap> sprites = new LruCache<String, Bitmap>(2 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getAllocationByteCount(); }
    };
    private static Bitmap sprite(Context ui, int species) {
        if (species < 1 || species > QuestPreviewData.MAX_SPECIES) return null;
        final String path = "pgs/feed-icons/pokemon/" + species + ".png";
        Bitmap cached = sprites.get(path);
        if (cached != null) return cached;
        Bitmap bitmap = null;
        try (InputStream in = PgAssets.open(ui, path)) {
            bitmap = android.graphics.BitmapFactory.decodeStream(in);
        } catch (Throwable missing) { bitmap = null; }
        if (bitmap != null) sprites.put(path, bitmap);
        return bitmap;
    }

    /**
     * The accumulated ("limbo") encounters the game already lists, with a manual tick per entry by its
     * own quest id. Nothing here starts, claims or discards one; the list is a view of what is waiting.
     */
    private static LinearLayout limboPreview(Context ui, Activity activity) {
        LinearLayout box = new LinearLayout(ui);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(ui);
        title.setText(I18n.t("Accumulated encounters (Limbo)"));
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        box.addView(title);
        LinearLayout rows = new LinearLayout(ui);
        rows.setOrientation(LinearLayout.VERTICAL);
        box.addView(rows);
        TextView waiting = new TextView(ui);
        waiting.setTextSize(12f);
        box.addView(waiting);
        limboRows = rows;
        limboWaiting = waiting;
        return box;
    }

    private static void refreshLimbo(LinearLayout rows, TextView waiting, Context ui) {
        if (rows == null) return;
        rows.removeAllViews();
        if (!preferences.preview()) { waiting.setText(""); return; }
        if (!currentPreview()) { waiting.setText(I18n.t("Waiting for the current research data…")); return; }
        java.util.List<QuestPreviewData.Row> entries = previewData.accumulated();
        waiting.setText(previewData.waiting()
            ? I18n.t("Waiting for the current research data…")
            : entries.isEmpty() ? I18n.t("No accumulated encounters listed.") : "");
        for (QuestPreviewData.Row entry : entries) {
            LinearLayout line = new LinearLayout(ui);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            ImageView image=new ImageView(ui);
            int size=MapTheme.dp(ui,40);
            image.setLayoutParams(new LinearLayout.LayoutParams(size,size));
            Bitmap bitmap=sprite(ui,entry.species);
            if(bitmap!=null)image.setImageBitmap(bitmap);else image.setImageDrawable(questionMark(ui,size));
            line.addView(image);
            CheckBox box = new CheckBox(ui);
            String name = entry.species > 0
                ? limboName(entry) + (entry.fieldResearch ? "" : " · " + I18n.t("Other encounter"))
                : I18n.t("Unknown Pokémon");
            box.setText(name);
            box.setChecked(previewData.selected(entry.limboId));
            box.setTag(entry.limboId);
            box.setOnCheckedChangeListener((v, on) -> {
                // Selection is by the entry's own id, never by its position in the list.
                if (!currentPreview() || !previewData.select(entry.limboId, on)) v.setChecked(false);
            });
            line.addView(box);
            rows.addView(line);
        }
        MapTheme.style(rows);
    }

    /** The name to print for an accumulated entry: the game's own, else the bundled dex number. */
    private static String limboName(QuestPreviewData.Row entry) {
        return QuestPreviewData.displayName(entry);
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
