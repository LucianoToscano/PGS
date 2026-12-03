package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import java.util.List;
import dev.pgs.PlaceSearchClient.Place;
import android.view.inputmethod.InputMethodManager;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * A place lookup dialog for the world map. The user types a place name or coordinates and taps Search
 * (or the keyboard's Search action); matches are shown as a scrollable list (coordinates as a single
 * row, with no lookup) and selecting one reports its
 * coordinates back through {@link Selection}. Selecting a result never moves anything on its own —
 * the caller decides what to do with the coordinates (the world-map integration centres the map).
 *
 * <p>Networking is owned by a per-dialog {@link PlaceSearchClient} called on a background thread. Each
 * dialog owns its own client and single-thread executor, both torn down when the dialog closes or
 * the activity leaves the foreground, so a slow lookup cannot leak past the UI that started it.
 */
public final class MapSearchDialog {
    private MapSearchDialog() {}

    /** Reports a chosen result's coordinates; the caller decides how to use them. */
    public interface Selection { void select(double latitude, double longitude); }

    private static final int QUERY_LIMIT = 512;
    private static String tr(String en, String pt) { return "pt-BR".equals(I18n.language()) ? pt : en; }
    private static String sourceBadge(String kind) {
        if ("geo".equals(kind)) return tr("Extracted offline from geo: URI", "Extraído offline de URI geo:");
        if ("google_maps".equals(kind)) return tr("Extracted offline from Google Maps link", "Extraído offline de link do Google Maps");
        if ("osm".equals(kind)) return tr("Extracted offline from OpenStreetMap link", "Extraído offline de link do OpenStreetMap");
        if ("apple_maps".equals(kind)) return tr("Extracted offline from Apple Maps link", "Extraído offline de link do Apple Maps");
        if ("waze".equals(kind)) return tr("Extracted offline from Waze link", "Extraído offline de link do Waze");
        if ("map_url".equals(kind)) return tr("Extracted offline from map link", "Extraído offline de link de mapa");
        return null;
    }

    public static AlertDialog show(Activity activity, double biasLat, double biasLon, Selection callback) {
        if (callback == null) throw new IllegalArgumentException("callback required");
        // The bias only ranks results, so an out-of-range value falls back to the prime meridian
        // rather than refusing to open the search dialog.
        double lat = (Double.isFinite(biasLat) && Math.abs(biasLat) <= 90) ? biasLat : 0;
        double lon = (Double.isFinite(biasLon) && Math.abs(biasLon) <= 180) ? biasLon : 0;

        Context ui = MapTheme.wrap(activity);
        LinearLayout layout = new LinearLayout(ui);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 12);
        layout.setPadding(pad, pad, pad, pad);

        layout.addView(label(ui, I18n.t("Search near the map area, or enter coordinates (latitude, longitude). Add a city for places farther away."), 13));

        EditText input = new EditText(ui);
        input.setHint(I18n.t("Place, address or coordinates"));
        input.setSingleLine(true);
        // Offline suggestions while typing; Photon receives only explicit Search requests.
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setFilters(new InputFilter[] { new InputFilter.LengthFilter(QUERY_LIMIT) });

        Button pasteButton = button(ui, tr("Paste", "Colar"));
        Button searchButton = button(ui, I18n.t("Search"));
        LinearLayout inputRow = new LinearLayout(ui);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams pasteLp = new LinearLayout.LayoutParams(dp(activity, 68), dp(activity, 48));
        pasteLp.rightMargin = dp(activity, 4);
        inputRow.addView(pasteButton, pasteLp);
        inputRow.addView(searchButton, new LinearLayout.LayoutParams(dp(activity, 88), dp(activity, 48)));
        layout.addView(inputRow);

        TextView status = label(ui, "", 12);
        status.setPadding(0, dp(activity, 6), 0, dp(activity, 6));
        layout.addView(status);

        ScrollView scroller = new ScrollView(ui);
        LinearLayout resultList = new LinearLayout(ui);
        resultList.setOrientation(LinearLayout.VERTICAL);
        scroller.addView(resultList);
        layout.addView(scroller, new LinearLayout.LayoutParams(-1, 0, 1));

        TextView attribution = label(ui, I18n.t("Search: Photon / OpenStreetMap contributors"), 11);
        attribution.setPadding(0, dp(activity, 6), 0, 0);
        layout.addView(attribution);
        layout.addView(label(ui, I18n.t("Results may be incomplete."), 11));

        Controller controller = new Controller(activity, lat, lon, input, searchButton, status, resultList, callback);

        input.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){controller.inputChanged();}
            public void afterTextChanged(android.text.Editable s){}
        });
        pasteButton.setOnClickListener(v -> controller.pasteAndPreview());
        searchButton.setOnClickListener(v -> controller.runSearch());
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) { controller.runSearch(); return true; }
            return false;
        });

        AlertDialog dialog = new AlertDialog.Builder(ui).setTitle(I18n.t("Find a place")).setView(layout)
            .setNegativeButton(I18n.t("Close"), null).create();
        controller.dialog = dialog;
        DialogLifecycle.bind(activity, dialog, controller::close);
        dialog.setOnShowListener(d -> {
            MapTheme.fullScreen(dialog); MapTheme.style(layout); MapTheme.styleButtons(dialog);
            if (controller.client == null) {
                searchButton.setEnabled(false);
                status.setText(I18n.t("Place search is unavailable right now."));
            } else {
                status.setText(I18n.t("Type a place or coordinates and tap Search."));
            }
            input.requestFocus();controller.loadLocalSuggestions();
        });
        dialog.show();
        return dialog;
    }

    /** Owns the per-dialog client, executor and result rendering; nothing here touches teleport/walk/control. */
    private static final class Controller {
        final Activity activity;
        final Context ui;
        final double biasLat, biasLon;
        final EditText input;
        final Button searchButton;
        final TextView status;
        final LinearLayout resultList;
        final Selection callback;
        final Handler main = new Handler(Looper.getMainLooper());
        final ThreadPoolExecutor executor =
            new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<Runnable>(2));
        final PlaceSearchClient client;
        AlertDialog dialog;
        /** Bumped on each new search and on close so stale background completions are ignored. */
        int generation;
        boolean closed,explicitSearch;
        List<SavedPlaces.Entry> favorites=java.util.Collections.emptyList();

        Controller(Activity activity, double biasLat, double biasLon, EditText input, Button searchButton,
                   TextView status, LinearLayout resultList, Selection callback) {
            this.activity = activity; this.ui = MapTheme.wrap(activity);
            this.biasLat = biasLat; this.biasLon = biasLon;
            this.input = input; this.searchButton = searchButton; this.status = status;
            this.resultList = resultList; this.callback = callback;
            this.client = new PlaceSearchClient();
        }

        void loadLocalSuggestions(){
            try{executor.execute(()->{
                List<SavedPlaces.Entry> loaded=java.util.Collections.emptyList();
                try{loaded=new SavedPlaces(activity).read().entries;}catch(RuntimeException unavailable){}
                final List<SavedPlaces.Entry> result=loaded;
                main.post(()->{if(closed)return;favorites=result;if(!explicitSearch)showLocalSuggestions();});
            });}catch(java.util.concurrent.RejectedExecutionException unavailable){}
        }
        void inputChanged(){
            if(closed)return;
            ++generation;explicitSearch=false;searchButton.setEnabled(client!=null);showLocalSuggestions();
        }
        /** No network, clipboard reads or automatic location changes in this method. */
        private void showLocalSuggestions(){
            if(closed)return;
            resultList.removeAllViews();
            String query=input.getText().toString().trim(),needle=query.toLowerCase(java.util.Locale.ROOT);
            double[] point=CoordinateInput.find(query);
            if(point!=null){
                status.setText(tr("Coordinate preview — select to show on map","Prévia de coordenadas — selecione para mostrar no mapa"));
                resultList.addView(resultRow(new Place(CoordinateClipboard.text(point[0],point[1]),tr("Local preview","Prévia local"),point[0],point[1])));
                return;
            }
            if(CoordinateInput.containsLink(query)||CoordinateInput.shortLink(query)){
                status.setText(tr("Use a full supported map link or coordinates","Use um link completo compatível ou coordenadas"));return;
            }
            if(needle.length()<2){status.setText(I18n.t("Type a place or coordinates and tap Search."));return;}
            int count=0;
            for(SavedPlaces.Entry e:favorites){
                if(count>=12)break;
                if(e.name.toLowerCase(java.util.Locale.ROOT).contains(needle)){
                    resultList.addView(resultRow(new Place(e.name,tr("Favorite — offline","Favorito — offline"),e.latitude,e.longitude)));count++;
                }
            }
            for(Hotspots.Spot e:Hotspots.ALL){
                if(count>=12)break;
                if((e.name+" "+e.city+" "+e.country).toLowerCase(java.util.Locale.ROOT).contains(needle)){
                    resultList.addView(resultRow(new Place(e.name,e.city+", "+e.country,e.latitude,e.longitude)));count++;
                }
            }
            status.setText(count+" "+tr("local suggestions. Tap Search for online results.","sugestões locais. Toque em Buscar para resultados online."));
        }

        void pasteAndPreview() {
            if (closed) return;
            ClipboardManager cb = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip = cb == null ? null : cb.getPrimaryClip();
            CharSequence raw = (clip != null && clip.getItemCount() > 0) ? clip.getItemAt(0).coerceToText(activity) : null;
            if (raw == null || raw.toString().trim().isEmpty()) {
                status.setText(tr("Clipboard is empty.", "A área de transferência está vazia."));
                return;
            }
            String text = raw.toString().trim();
            if (text.length() > QUERY_LIMIT) text = text.substring(0, QUERY_LIMIT);
            input.setText(text);
            input.setSelection(input.getText().length());
            runSearch();
        }

        void runSearch() {
            if (closed) return;
            explicitSearch=true;
            String query = input.getText().toString().trim();
            // Coordinates and explicit map/geo links need no network lookup: preview them immediately.
            double[] point = CoordinateInput.find(query);
            if (point != null) {
                ++generation;  // a lookup still in flight must not replace this row
                searchButton.setEnabled(client != null);
                InputMethodManager typed=(InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE);
                if(typed!=null)typed.hideSoftInputFromWindow(input.getWindowToken(),0);
                resultList.removeAllViews();
                String badge = sourceBadge(CoordinateInput.sourceKind(query));
                status.setText(badge != null ? badge : I18n.t("Coordinates"));
                String detail = tr("Select to place the destination pin here, then choose Teleport or Walk here.",
                    "Selecione para posicionar o pino de destino aqui e depois escolha Teleportar ou Caminhar.");
                resultList.addView(resultRow(new Place(String.format(java.util.Locale.US, "%.6f, %.6f", point[0], point[1]),
                    detail, point[0], point[1])));
                return;
            }
            if (CoordinateInput.shortLink(query)) {
                ++generation;
                resultList.removeAllViews();
                status.setText(tr("Shortened map link contains no coordinates offline. Paste the full map URL or lat, lon.",
                    "Link curto não contém coordenadas offline. Cole a URL completa do mapa ou lat, lon."));
                return;
            }
            if (CoordinateInput.containsLink(query)) {
                ++generation;
                resultList.removeAllViews();
                status.setText(tr("Map link has no supported explicit coordinates. No online lookup was made.",
                    "Link sem coordenadas explícitas compatíveis. Nenhuma consulta online foi feita."));
                return;
            }
            if (client == null || !searchButton.isEnabled()) return;
            if (query.length() < 2) { status.setText(I18n.t("Enter at least two characters to search.")); return; }
            InputMethodManager keyboard=(InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if(keyboard!=null)keyboard.hideSoftInputFromWindow(input.getWindowToken(),0);
            // A new query supersedes any in-flight lookup and clears the previous matches immediately.
            final int gen = ++generation;
            resultList.removeAllViews();
            status.setText(I18n.t("Searching…"));
            searchButton.setEnabled(false);
            final PlaceSearchClient c = client;
            final double lat = biasLat, lon = biasLon;
            try {
                executor.execute(() -> {
                    try {
                        List<Place> found = c.search(query, lat, lon);
                        main.post(() -> deliver(gen, found, null));
                    } catch (IOException e) {
                        main.post(() -> deliver(gen, null, "Search is unavailable or busy. Wait a moment, check your connection, and try again."));
                    } catch (RuntimeException e) {
                        main.post(() -> deliver(gen, null, "Search could not be completed. Please try again."));
                    }
                });
            } catch (java.util.concurrent.RejectedExecutionException shuttingDown) {
                if(!closed){searchButton.setEnabled(client!=null);status.setText(tr("Search busy. Try again.","Busca ocupada. Tente novamente."));}
            }
        }

        private void deliver(int gen, List<Place> found, String error) {
            if (closed || gen != generation) return; // superseded or torn down
            searchButton.setEnabled(true);
            resultList.removeAllViews();
            if (error != null) { status.setText(error); return; }
            if (found == null || found.isEmpty()) {
                status.setText(I18n.t("No matching places found. Try a broader name or add a city."));
                return;
            }
            status.setText(found.size() == 1 ? I18n.t("1 match") : found.size() + " matches");
            for (Place place : found) {
                if (place == null) continue;
                resultList.addView(resultRow(place));
            }
        }

        private View resultRow(Place place) {
            LinearLayout row = new LinearLayout(ui);
            row.setOrientation(LinearLayout.VERTICAL);
            int v = dp(activity, 10), h = dp(activity, 6);
            row.setPadding(h, v, h, v);
            row.setClickable(true); row.setFocusable(true);
            row.addView(label(ui, place.name == null ? "" : place.name, 15));
            if (place.detail != null && !place.detail.isEmpty()) {
                TextView detail = label(ui, place.detail, 12);
                row.addView(detail);
            }
            final double lat = place.latitude, lon = place.longitude;
            row.setContentDescription(I18n.format("Show %1$s on the map", String.valueOf((Object)((place.name == null ? I18n.t("place") : place.name)))));
            // Selecting only reports coordinates; the world-map integration decides to centre the map.
            row.setOnClickListener(w -> { if(closed)return; callback.select(lat, lon); if (dialog != null) dialog.dismiss(); });
            return row;
        }

        void close() {
            if (closed) return;
            closed = true;
            generation++; // invalidate any pending completion
            main.removeCallbacksAndMessages(null);
            executor.shutdownNow(); // interrupt an in-flight lookup
            final PlaceSearchClient c = client;
            if (c != null) {
                // close() may touch network/IO, so keep it off the main thread.
                new Thread(() -> { try { c.close(); } catch (Throwable ignored) {} }, "pgs-place-search-close").start();
            }
        }
    }

    private static int dp(Context c, float value) { return Math.round(value * c.getResources().getDisplayMetrics().density); }
    private static TextView label(Context c, String text, int size) { TextView v = new TextView(c); v.setText(text); v.setTextSize(size); return v; }
    private static Button button(Context c, String text) { Button b = new Button(c); b.setText(text); b.setAllCaps(false); b.setTextSize(13); b.setPadding(0, 0, 0, 0); return b; }
}
