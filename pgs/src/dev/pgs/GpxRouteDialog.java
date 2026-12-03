package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;

/**
 * Shared GPX route manager that the Auto-walk and World-map dialogs delegate to. It owns the small
 * dialogs for importing a {@code .gpx} file, listing/selecting/deleting saved routes, saving the
 * current route under a name, and exporting it.
 *
 * <p>It never moves the avatar: a chosen route is handed to the caller's {@link Selection}, which
 * decides when (if ever) to Start. File I/O ({@link GpxCodec} and {@link GpxStore}, both bounded by
 * {@link GpxCodec#MAX_POINTS}) runs off the main thread and only touches the UI again while the host
 * Activity is alive. Importing/exporting uses {@link GpxDocuments}; its picker round-trip may dismiss
 * the calling dialog, so the chosen route is also passed to the caller's own holder and restored when
 * the dialog is reopened.</p>
 */
public final class GpxRouteDialog {
    private GpxRouteDialog() {}

    /** Receives a route the user imported or picked. Always main-thread; must be lifecycle-safe (no-op if closed). */
    public interface Selection { void onRoute(GpxRoute route); }
    /** Supplies the route currently built by the caller, for Save/Export; null when there is nothing to save. */
    public interface Source { GpxRoute route(); }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int NAME_LIMIT = GpxRoute.NAME_LIMIT;

    // ---- entry points --------------------------------------------------------------------

    /** Import a {@code .gpx} via the system picker; {@code where} names the caller for the confirmation toast. */
    public static void importGpx(Activity activity, String where, Selection selection) {
        if (!alive(activity) || selection == null) return;
        GpxDocuments.open(activity, new GpxDocuments.Callback() {
            public void onPicked(Uri uri) { whenResumed(activity, () -> readImport(activity, uri, where, selection)); }
            public void onCancelled() { }
        });
    }

    /** List saved routes; selecting one loads and delivers it. The list also offers delete. */
    public static void chooseSaved(Activity activity, Selection selection) {
        if (!alive(activity) || selection == null) return;
        loadList(activity, selection);
    }

    /** Explicit review of selected points. No movement or automatic writes, and demo data is not exported. */
    static void reviewBatch(Activity activity,GpxRoute route,boolean demo){
        if(!alive(activity)||route==null)return;
        String summary=route.size()+" "+tr("stops","paradas")+" · "+RoutePlanner.duplicates(route)+" "+tr("repeated positions","posições repetidas")+"\n"+
            tr("Straight-line distance: ","Distância em linha reta: ")+RouteStart.distance(RoutePlanner.distance(route,false))+"\n"+
            tr("Preserves the selected list order; no movement starts.","Mantém a ordem selecionada da lista; nenhum movimento será iniciado.");
        AlertDialog.Builder builder=new AlertDialog.Builder(MapTheme.wrap(activity))
            .setTitle(tr("Review selected route","Revisar rota selecionada"))
            .setMessage(demo?summary+"\n"+tr("Fictional demo points: preview only.","Pontos fictícios da demonstração: apenas prévia."):summary)
            .setNegativeButton(I18n.t("Close"),null);
        if(!demo)builder.setPositiveButton(I18n.t("Save route"),(d,w)->saveRoute(activity,()->route))
            .setNeutralButton(I18n.t("Export route"),(d,w)->exportRoute(activity,()->route));
        present(activity,builder.create());
    }

    /** Save the caller's current route under a user-entered name. */
    public static void saveRoute(Activity activity, Source source) {
        if (!alive(activity)) return;
        GpxRoute current = source == null ? null : source.route();
        if (current == null) { note(activity, I18n.t("Build a route with at least one stop before saving.")); return; }
        promptSave(activity, current);
    }

    /** Export the caller's current route to a {@code .gpx} the user chooses. */
    public static void exportRoute(Activity activity, Source source) {
        if (!alive(activity)) return;
        final GpxRoute current = source == null ? null : source.route();
        if (current == null) { note(activity, I18n.t("Build a route with at least one stop before exporting.")); return; }
        String[] formats={"GPX (.gpx)",tr("CSV table (.csv)","Tabela CSV (.csv)"),"JSON (.json)",tr("Coordinate list (.txt)","Lista de coordenadas (.txt)")};
        AlertDialog choice=ChoiceList.attach(new AlertDialog.Builder(MapTheme.wrap(activity))
            .setTitle(tr("Export route format","Formato de exportação da rota"))
            .setMessage(tr("Export only the selected route and its points. Review the destination before sharing coordinates.",
                "Exporte apenas a rota selecionada e seus pontos. Confira o destino antes de compartilhar coordenadas."))
            .setNegativeButton(I18n.t("Cancel"),null).create(),formats,which->{
                RouteExport.Format format=RouteExport.Format.values()[which];
                GpxDocuments.create(activity,fileName(current.name,format),format.mime,new GpxDocuments.Callback(){
                    public void onPicked(Uri uri){writeExport(activity,uri,current,format);}
                    public void onCancelled(){}
                });
            });
        present(activity,choice);
    }

    /** The World-map GPX menu: Save route, Import GPX, Saved routes, Export route. */
    public static void menu(Activity activity, Source source, Selection selection) {
        if (!alive(activity)) return;
        String[] items = {I18n.t("Save route"), I18n.t("Import GPX"), I18n.t("Saved routes"), I18n.t("Export route"),
            tr("Paste coordinate list","Colar lista de coordenadas"),tr("Optimize a separate copy","Otimizar uma cópia separada"),
            tr("Reorder stops","Reordenar paradas")};
        AlertDialog dialog = ChoiceList.attach(new AlertDialog.Builder(MapTheme.wrap(activity)).setTitle(I18n.t("GPX routes"))
            .setNegativeButton(I18n.t("Close"), null).create(), items, which -> {
                switch (which) {
                    case 0: saveRoute(activity, source); break;
                    case 1: importGpx(activity, "the route builder", selection); break;
                    case 2: chooseSaved(activity, selection); break;
                    case 3: exportRoute(activity, source); break;
                    case 4: pasteCoordinates(activity,selection); break;
                    case 5: chooseOptimization(activity,source); break;
                    case 6: editOrder(activity,source==null?null:source.route()); break;
                }
            });
        present(activity, dialog);
    }

    private static String tr(String en,String pt){return "pt-BR".equals(I18n.language())?pt:I18n.t(en);}

    /** Plain-text import uses the same coordinate validator and GPX model. Confirm before replacing a draft. */
    private static void pasteCoordinates(Activity activity,Selection selection){
        if(!alive(activity)||selection==null)return;
        Context ui=MapTheme.wrap(activity);
        LinearLayout form=new LinearLayout(ui);form.setOrientation(LinearLayout.VERTICAL);
        int pad=MapTheme.dp(ui,16);form.setPadding(pad,pad,pad,pad);
        form.addView(label(ui,tr("One latitude, longitude pair per line. Decimal point; original order and repeated stops are preserved.",
            "Uma latitude, longitude por linha. Use ponto decimal; a ordem e as paradas repetidas são preservadas."),13));
        EditText input=new EditText(ui);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(4);input.setMaxLines(7);input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(RoutePlanner.MAX_TEXT)});
        input.setHint("0.000000, 0.000000");form.addView(input);
        AlertDialog dialog=new AlertDialog.Builder(ui).setTitle(tr("Paste coordinates","Colar coordenadas")).setView(form)
            .setNegativeButton(I18n.t("Cancel"),null).setPositiveButton(tr("Review","Revisar"),null).create();
        final Thread[] worker={null};
        dialog.setOnCancelListener(d->{if(worker[0]!=null)worker[0].interrupt();});
        dialog.setOnShowListener(d->{
            MapTheme.style(form);MapTheme.styleButtons(dialog);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                String text=input.getText().toString();
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                worker[0]=run(()->{
                    GpxRoute parsed=null;String error=null;
                    try{parsed=RoutePlanner.parse(tr("Pasted route","Rota colada"),text);}
                    catch(IOException|IllegalArgumentException e){error=message(e,tr("Invalid coordinate list.","Lista de coordenadas inválida."));}
                    final GpxRoute result=parsed;final String err=error;
                    MAIN.post(()->{
                        if(!alive(activity)||!dialog.isShowing())return;
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                        if(result==null){input.setError(err);return;}
                        String summary=result.size()+" "+tr("stops","paradas")+" · "+RoutePlanner.duplicates(result)+" "+tr("repeated","repetidas")+"\n"+
                            tr("Straight-line distance: ","Distância em linha reta: ")+RouteStart.distance(RoutePlanner.distance(result,false))+"\n"+
                            tr("Load as draft? This replaces the current draft, not saved routes. No movement starts.",
                                "Carregar como rascunho? Substitui o rascunho atual, não as rotas salvas. Nenhum movimento será iniciado.");
                        AlertDialog confirm=new AlertDialog.Builder(ui).setTitle(tr("Review imported points","Revisar pontos importados")).setMessage(summary)
                            .setNegativeButton(I18n.t("Cancel"),null).setPositiveButton(tr("Load draft","Carregar rascunho"),(c,w)->{
                                if(!dialog.isShowing())return;dialog.dismiss();deliverImported(activity,result,tr("the route builder","o editor de rotas"),selection);
                            }).create();
                        present(activity,confirm);
                    });
                });
            });
        });
        present(activity,dialog);
    }

    /** Explicitly reorder a working copy; closing never changes the current or stored route. */
    private static void editOrder(Activity activity,GpxRoute original){
        if(!alive(activity))return;
        if(original==null){note(activity,tr("Build or select a route first.","Crie ou selecione uma rota primeiro."));return;}
        final RoutePlanner.Editor editor=new RoutePlanner.Editor(original);
        final Context ui=MapTheme.wrap(activity);
        final LinearLayout form=new LinearLayout(ui);form.setOrientation(LinearLayout.VERTICAL);
        int pad=MapTheme.dp(ui,12),touch=MapTheme.dp(ui,48);form.setPadding(pad,0,pad,pad);
        TextView summary=label(ui,"",13);form.addView(summary);
        final android.widget.ListView list=new android.widget.ListView(ui);
        list.setChoiceMode(android.widget.ListView.CHOICE_MODE_SINGLE);
        final int[] selected={0};
        android.widget.BaseAdapter rows=new android.widget.BaseAdapter(){
            public int getCount(){return editor.size();}
            public Object getItem(int position){return editor.point(position);}
            public long getItemId(int position){return position;}
            public android.view.View getView(int position,android.view.View recycled,android.view.ViewGroup parent){
                android.widget.CheckedTextView row=(android.widget.CheckedTextView)(recycled!=null?recycled:
                    android.view.LayoutInflater.from(ui).inflate(android.R.layout.simple_list_item_single_choice,parent,false));
                double[] p=editor.point(position);
                String edge=position==0?tr("Start","Início"):position==editor.size()-1?tr("End","Fim"):tr("Stop","Parada");
                if(editor.size()==1)edge=tr("Start / end","Início / fim");
                row.setText((position+1)+". "+edge+" · "+CoordinateClipboard.text(p[0],p[1])+"\n"+
                    tr("Accumulated: ","Acumulada: ")+RouteStart.distance(editor.cumulative(position)));
                row.setMinHeight(touch);row.setChecked(position==selected[0]);return row;
            }
        };
        list.setAdapter(rows);
        int height=Math.max(MapTheme.dp(ui,96),Math.min(MapTheme.dp(ui,240),activity.getResources().getDisplayMetrics().heightPixels/3));
        form.addView(list,new LinearLayout.LayoutParams(-1,height));
        LinearLayout actions=new LinearLayout(ui);
        android.widget.Button up=new android.widget.Button(ui),down=new android.widget.Button(ui),reset=new android.widget.Button(ui);
        up.setText(tr("Up","Subir"));down.setText(tr("Down","Descer"));reset.setText(tr("Reset","Restaurar"));
        for(android.widget.Button b:new android.widget.Button[]{up,down,reset}){b.setAllCaps(false);actions.addView(b,new LinearLayout.LayoutParams(0,touch,1));}
        form.addView(actions);
        LinearLayout jump=new LinearLayout(ui);EditText target=new EditText(ui);
        target.setSingleLine(true);target.setInputType(InputType.TYPE_CLASS_NUMBER);
        target.setHint(tr("Position","Posição"));target.setContentDescription(tr("Target stop position","Posição de destino da parada"));
        target.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        android.widget.Button move=new android.widget.Button(ui);move.setAllCaps(false);move.setText(tr("Move to","Mover para"));
        jump.addView(target,new LinearLayout.LayoutParams(0,touch,1));jump.addView(move,new LinearLayout.LayoutParams(0,touch,1));form.addView(jump);
        form.addView(label(ui,tr("Only the separate copy is saved. Distances are straight-line estimates.",
            "Somente a cópia separada será salva. As distâncias são estimadas em linha reta."),12));
        AlertDialog dialog=new AlertDialog.Builder(ui).setTitle(tr("Reorder route stops","Reordenar paradas da rota")).setView(form)
            .setNegativeButton(I18n.t("Cancel"),null).setPositiveButton(tr("Save copy","Salvar cópia"),null).create();
        Runnable update=()->{
            rows.notifyDataSetChanged();list.setItemChecked(selected[0],true);list.setSelection(selected[0]);
            target.setText(String.valueOf(selected[0]+1));target.setError(null);
            up.setEnabled(selected[0]>0);down.setEnabled(selected[0]<editor.size()-1);
            reset.setEnabled(editor.changed());move.setEnabled(editor.size()>1);
            summary.setText(editor.size()+" "+tr("stops","paradas")+" · "+tr("Straight-line total: ","Total em linha reta: ")+RouteStart.distance(editor.total()));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(editor.changed());
        };
        java.util.function.IntConsumer moveTo=position->{
            if(position<0||position>=editor.size()){target.setError(tr("Choose a valid position.","Escolha uma posição válida."));return;}
            editor.move(selected[0],position);selected[0]=position;update.run();
        };
        dialog.setOnShowListener(d->{
            MapTheme.style(form);MapTheme.styleButtons(dialog);
            list.setOnItemClickListener((parent,row,position,id)->{selected[0]=position;update.run();});
            up.setOnClickListener(v->moveTo.accept(selected[0]-1));down.setOnClickListener(v->moveTo.accept(selected[0]+1));
            reset.setOnClickListener(v->{editor.reset();selected[0]=0;update.run();});
            move.setOnClickListener(v->{try{moveTo.accept(Integer.parseInt(target.getText().toString().trim())-1);}
                catch(NumberFormatException invalid){target.setError(tr("Choose a valid position.","Escolha uma posição válida."));}});
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                if(!editor.changed())return;
                String suffix=tr(" (reordered)"," (reordenada)");
                int end=Math.min(original.name.length(),GpxRoute.NAME_LIMIT-suffix.length());
                if(end>0&&Character.isHighSurrogate(original.name.charAt(end-1)))end--;
                GpxRoute copy=editor.copy(original.name.substring(0,end)+suffix);
                dialog.dismiss();promptSave(activity,copy);
            });update.run();
        });
        present(activity,dialog);
    }

    /** Plan offline; only the explicitly named separate copy can be saved. */
    private static void chooseOptimization(Activity activity,Source source){
        if(!alive(activity))return;
        GpxRoute original=source==null?null:source.route();
        if(original==null){note(activity,tr("Build or select a route first.","Crie ou selecione uma rota primeiro."));return;}
        if(original.size()>RoutePlanner.MAX_OPTIMIZE){
            note(activity,tr("Optimization limit: ","Limite de otimização: ")+RoutePlanner.MAX_OPTIMIZE+" "+tr("stops","paradas"));return;
        }
        String[] options={tr("Open route","Percurso aberto"),tr("Circular route (includes return to start)","Percurso circular (inclui retorno ao início)")};
        AlertDialog chooser=ChoiceList.attach(new AlertDialog.Builder(MapTheme.wrap(activity))
            .setTitle(tr("Optimize a separate copy","Otimizar uma cópia separada")).setNegativeButton(I18n.t("Cancel"),null).create(),
            options,which->optimizeCopy(activity,original,which==1));
        present(activity,chooser);
    }

    private static void optimizeCopy(Activity activity,GpxRoute original,boolean loop){
        if(!alive(activity))return;
        java.util.concurrent.atomic.AtomicBoolean cancelled=new java.util.concurrent.atomic.AtomicBoolean();
        Thread[] task={null};Runnable cancel=()->{cancelled.set(true);if(task[0]!=null)task[0].interrupt();};
        AlertDialog progress=new AlertDialog.Builder(MapTheme.wrap(activity)).setTitle(tr("Optimizing route","Otimizando rota"))
            .setMessage(tr("Comparing straight-line distances…","Comparando distâncias em linha reta…"))
            .setNegativeButton(I18n.t("Cancel"),(d,w)->cancel.run()).create();
        progress.setOnCancelListener(d->cancel.run());DialogLifecycle.bind(activity,progress,cancel);progress.show();
        task[0]=run(()->{
            RoutePlanner.Plan plan=null;String error=null;
            try{plan=RoutePlanner.optimize(original,loop);}
            catch(IOException|IllegalArgumentException e){error=message(e,tr("Could not optimize the route.","Não foi possível otimizar a rota."));}
            final RoutePlanner.Plan result=plan;final String err=error;
            MAIN.post(()->{
                if(!alive(activity)||cancelled.get()||!progress.isShowing())return;
                progress.dismiss();
                if(result==null){note(activity,err);return;}
                String summary=tr("Original: ","Original: ")+RouteStart.distance(result.beforeMeters)+"\n"+
                    tr("Candidate: ","Candidata: ")+RouteStart.distance(result.afterMeters)+"\n"+
                    original.size()+" "+tr("stops retained; ","paradas preservadas; ")+result.duplicates+" "+tr("repeated","repetidas")+"\n"+
                    tr("Straight-line estimate, not street routing or a guaranteed global optimum. The original remains unchanged.",
                        "Estimativa em linha reta, não rota viária nem ótimo global garantido. A original permanece intacta.")+
                    (loop?"\n"+tr("Enable loop when using this saved route.","Ative a repetição ao utilizar esta rota salva."):"");
                AlertDialog.Builder review=new AlertDialog.Builder(MapTheme.wrap(activity))
                    .setTitle(tr("Optimization result","Resultado da otimização")).setMessage(summary).setNegativeButton(I18n.t("Close"),null);
                if(result.afterMeters<result.beforeMeters)review.setPositiveButton(tr("Save copy","Salvar cópia"),(d,w)->{
                    String suffix=tr(" (optimized)"," (otimizada)");
                    int end=Math.min(original.name.length(),GpxRoute.NAME_LIMIT-suffix.length());
                    if(end>0&&Character.isHighSurrogate(original.name.charAt(end-1)))end--;
                    promptSave(activity,new GpxRoute(original.name.substring(0,end)+suffix,result.route.points()));
                });
                present(activity,review.create());
            });
        });
    }

    // ---- import --------------------------------------------------------------------------

    private static void readImport(Activity activity, Uri uri, String where, Selection selection) {
        if (!alive(activity)) return;
        java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean();
        Thread[] task = new Thread[1];
        Runnable cancel = () -> {
            cancelled.set(true);
            if (task[0] != null) task[0].interrupt();
        };
        AlertDialog progress = new AlertDialog.Builder(MapTheme.wrap(activity))
            .setTitle(I18n.t("Import GPX")).setMessage(I18n.t("Collecting…"))
            .setNegativeButton(I18n.t("Cancel"), (dialog, which) -> cancel.run()).create();
        progress.setOnCancelListener(dialog -> cancel.run());
        DialogLifecycle.bind(activity, progress, cancel);
        progress.show();
        task[0] = run(() -> {
            List<GpxRoute> routes = null;
            String error = null;
            try {
                String fallback = displayName(activity, uri);
                InputStream in = activity.getContentResolver().openInputStream(uri);
                if (in == null) throw new IOException("Could not open the selected file.");
                try { routes = GpxCodec.read(in, fallback); }
                finally { in.close(); }
            } catch (IOException | RuntimeException e) { error = message(e, I18n.t("Could not read that GPX file.")); }
            final List<GpxRoute> result = routes;
            final String err = error;
            MAIN.post(() -> {
                if (!alive(activity) || cancelled.get() || !progress.isShowing()) return;
                progress.dismiss();
                if (result == null) { note(activity, err); return; }
                if (result.isEmpty()) { note(activity, I18n.t("No routes were found in that GPX file.")); return; }
                if (result.size() == 1) deliverImported(activity, result.get(0), where, selection);
                else chooseImported(activity, result, where, selection);
            });
        });
    }

    private static void chooseImported(Activity activity, List<GpxRoute> routes, String where, Selection selection) {
        String[] names = new String[routes.size()];
        for (int i = 0; i < names.length; i++) {
            GpxRoute r = routes.get(i);
            names[i] = String.format(Locale.US, "%s\n%d stops", title(r.name, i), r.points().length);
        }
        AlertDialog dialog = ChoiceList.attach(new AlertDialog.Builder(MapTheme.wrap(activity)).setTitle(I18n.format("Choose a route (%1$s)", String.valueOf((Object)(routes.size()))))
            .setNegativeButton(I18n.t("Cancel"), null).create(), names, which -> deliverImported(activity, routes.get(which), where, selection));
        present(activity, dialog);
    }

    private static void deliverImported(Activity activity, GpxRoute route, String where, Selection selection) {
        int count = route.points().length;
        selection.onRoute(route); // never auto-starts; only hands the route to the caller
        note(activity, I18n.format("Imported “%s” (%d %s). Ready in %s.", route.name, count, count == 1 ? I18n.t("stop") : I18n.t("stops"), where));
    }

    // ---- export --------------------------------------------------------------------------

    private static void writeExport(Activity activity, Uri uri, GpxRoute route, RouteExport.Format format) {
        if (!alive(activity)) return;
        run(() -> {
            String error = null;
            try {
                byte[] encoded = RouteExport.encode(route,format);
                LogExport.writeVerifiedDocument(activity, uri, out -> out.write(encoded));
            } catch (IOException | RuntimeException e) { error = message(e, I18n.t("Could not export that route.")); }
            final String err = error;
            MAIN.post(() -> { if (alive(activity)) note(activity, err == null ? "Exported “" + route.name + "”." : err); });
        });
    }

    // ---- saved routes --------------------------------------------------------------------

    private static void loadList(Activity activity, Selection selection) {
        run(() -> {
            List<GpxStore.Entry> entries = null;
            String error = null;
            try { entries = new GpxStore(activity).list(); }
            catch (IOException | RuntimeException e) { error = message(e, I18n.t("Could not open saved routes.")); }
            final List<GpxStore.Entry> result = entries;
            final String err = error;
            MAIN.post(() -> {
                if (!alive(activity)) return;
                if (result == null) { note(activity, err); return; }
                showList(activity, result, selection);
            });
        });
    }

    static String metadataSummary(GpxStore.Entry e,long now){
        GpxStore.Metadata m=e.metadata;
        if(m==null)return tr("Route metadata unavailable","Metadados da rota indisponíveis");
        java.util.ArrayList<String> details=new java.util.ArrayList<>();
        for(String v:new String[]{m.city,m.country,m.event,m.purpose,m.source})if(!v.isEmpty())details.add(v);
        if(!m.validThrough.isEmpty())details.add((m.expired(now)?tr("Expired: ","Expirada: "):tr("Valid through: ","Válida até: "))+m.validThrough+" UTC");
        return String.join(" · ",details);
    }
    private static void showList(Activity activity, List<GpxStore.Entry> entries, Selection selection) {
        Context ui=MapTheme.wrap(activity);
        AlertDialog.Builder builder = new AlertDialog.Builder(ui)
            .setTitle(I18n.format("Saved routes (%1$s)", String.valueOf((Object)(entries.size())))).setNegativeButton(I18n.t("Close"), null);
        if(entries.isEmpty()){builder.setMessage(I18n.t("No saved routes yet. Import a GPX file, or save a route you build on the map."));present(activity,builder.create());return;}
        LinearLayout panel=new LinearLayout(ui);panel.setOrientation(LinearLayout.VERTICAL);
        int pad=MapTheme.dp(ui,12);panel.setPadding(pad,0,pad,0);
        EditText search=new EditText(ui);search.setSingleLine(true);search.setHint(tr("Search name, city, event or purpose","Buscar nome, cidade, evento ou finalidade"));panel.addView(search);
        android.widget.Spinner order=new android.widget.Spinner(ui);
        String[] options={tr("Name","Nome"),tr("Country / city","País / cidade"),tr("Event / purpose","Evento / finalidade"),tr("Validity","Validade")};
        android.widget.ArrayAdapter<String> sorts=new android.widget.ArrayAdapter<>(ui,android.R.layout.simple_spinner_item,options);
        sorts.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);order.setAdapter(sorts);panel.addView(order);
        android.widget.CheckBox hide=new android.widget.CheckBox(ui);hide.setText(tr("Hide expired routes","Ocultar rotas expiradas"));panel.addView(hide);
        TextView count=label(ui,"",12);panel.addView(count);
        android.widget.ListView list=new android.widget.ListView(ui);
        panel.addView(list,new LinearLayout.LayoutParams(-1,Math.max(MapTheme.dp(ui,100),Math.min(MapTheme.dp(ui,260),activity.getResources().getDisplayMetrics().heightPixels/3))));
        java.util.ArrayList<GpxStore.Entry> visible=new java.util.ArrayList<>();
        android.widget.ArrayAdapter<String> rows=new android.widget.ArrayAdapter<>(ui,android.R.layout.simple_list_item_1,new java.util.ArrayList<String>());
        list.setAdapter(rows);
        Runnable rebuild=()->{
            visible.clear();String needle=search.getText().toString().trim().toLowerCase(Locale.ROOT);long now=System.currentTimeMillis();
            for(GpxStore.Entry e:entries){
                GpxStore.Metadata m=e.metadata;
                if(hide.isChecked()&&m!=null&&m.expired(now))continue;
                if((e.name+" "+(m==null?"":m.searchable())).toLowerCase(Locale.ROOT).contains(needle))visible.add(e);
            }
            java.util.Comparator<GpxStore.Entry> sorter;
            switch(order.getSelectedItemPosition()){
                case 1:sorter=java.util.Comparator.comparing(e->e.metadata==null||e.metadata.country.isEmpty()&&e.metadata.city.isEmpty()?"\uffff":e.metadata.country+" "+e.metadata.city,String.CASE_INSENSITIVE_ORDER);break;
                case 2:sorter=java.util.Comparator.comparing(e->e.metadata==null||e.metadata.event.isEmpty()&&e.metadata.purpose.isEmpty()?"\uffff":e.metadata.event+" "+e.metadata.purpose,String.CASE_INSENSITIVE_ORDER);break;
                case 3:sorter=java.util.Comparator.comparing(e->e.metadata==null||e.metadata.validThrough.isEmpty()?"\uffff":e.metadata.validThrough);break;
                default:sorter=java.util.Comparator.comparing(e->e.name,String.CASE_INSENSITIVE_ORDER);
            }
            visible.sort(sorter.thenComparing(e->e.name,String.CASE_INSENSITIVE_ORDER).thenComparing(e->e.id));
            rows.clear();
            for(GpxStore.Entry e:visible){String meta=metadataSummary(e,now);rows.add(e.name+"\n"+e.count+" "+tr("stops","paradas")+(meta.isEmpty()?"":" · "+meta));}
            count.setText(visible.size()+" "+tr("results","resultados"));
        };
        AlertDialog dialog=builder.setView(panel).create();
        list.setOnItemClickListener((parent,v,pos,id)->{if(pos>=0&&pos<visible.size()){GpxStore.Entry e=visible.get(pos);dialog.dismiss();showEntry(activity,e,selection);}});
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){rebuild.run();}
            public void afterTextChanged(android.text.Editable s){}
        });
        hide.setOnCheckedChangeListener((v,on)->rebuild.run());
        order.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(android.widget.AdapterView<?> p,android.view.View v,int pos,long id){rebuild.run();}
            public void onNothingSelected(android.widget.AdapterView<?> p){}
        });
        present(activity,dialog);MapTheme.style(panel);rebuild.run();
    }

    static void showEntry(Activity activity,GpxStore.Entry entry,Selection selection) {
        if(!alive(activity)||selection==null)return;
        Context ui=MapTheme.wrap(activity);
        LinearLayout tools=new LinearLayout(ui);tools.setOrientation(LinearLayout.VERTICAL);
        android.widget.Button rename=new android.widget.Button(ui),export=new android.widget.Button(ui),reorder=new android.widget.Button(ui),organize=new android.widget.Button(ui);
        rename.setText("pt-BR".equals(I18n.language())?"Renomear rota":I18n.t("Rename route"));
        export.setText(I18n.t("Export route"));rename.setAllCaps(false);export.setAllCaps(false);
        tools.addView(rename,new LinearLayout.LayoutParams(-1,MapTheme.dp(ui,48)));
        tools.addView(export,new LinearLayout.LayoutParams(-1,MapTheme.dp(ui,48)));
        reorder.setText(tr("Reorder a copy","Reordenar uma cópia"));reorder.setAllCaps(false);
        tools.addView(reorder,new LinearLayout.LayoutParams(-1,MapTheme.dp(ui,48)));
        organize.setText(tr("Organization & validity","Organização e validade"));organize.setAllCaps(false);
        tools.addView(organize,new LinearLayout.LayoutParams(-1,MapTheme.dp(ui,48)));
        MapTheme.style(tools);
        AlertDialog dialog = new AlertDialog.Builder(MapTheme.wrap(activity)).setTitle(entry.name)
            .setMessage(I18n.format("%d stops.\n\nUse this route loads it as a draft; Start it yourself afterwards.", entry.count)+"\n"+metadataSummary(entry,System.currentTimeMillis())).setView(tools)
            .setNegativeButton(I18n.t("Cancel"), null)
            .setPositiveButton(I18n.t("Use this route"), null)
            .setNeutralButton(I18n.t("Delete"), null).create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if(entry.metadata!=null&&entry.metadata.expired(System.currentTimeMillis())){
                    AlertDialog warning=new AlertDialog.Builder(ui).setTitle(tr("Expired route","Rota expirada"))
                        .setMessage(tr("The user-entered validity date has passed. Load as a draft anyway?","A data de validade informada já passou. Carregar como rascunho mesmo assim?"))
                        .setNegativeButton(I18n.t("Cancel"),null).setPositiveButton(tr("Load draft","Carregar rascunho"),(w,i)->loadRoute(activity,entry,selection,dialog)).create();
                    present(activity,warning);
                }else loadRoute(activity,entry,selection,dialog);
            });
            organize.setOnClickListener(v->editMetadata(activity,entry,dialog,selection));
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> confirmDelete(activity, entry, dialog, selection));
            rename.setOnClickListener(v->promptRename(activity,entry,dialog,selection));
            reorder.setOnClickListener(v->{reorder.setEnabled(false);run(()->{
                GpxRoute loaded=null;String error=null;
                try{loaded=new GpxStore(activity).load(entry.id);}catch(IOException|RuntimeException e){error=message(e,I18n.t("Could not open that route."));}
                final GpxRoute result=loaded;final String err=error;
                MAIN.post(()->{if(!alive(activity)||!dialog.isShowing())return;reorder.setEnabled(true);
                    if(result==null){note(activity,err);return;}dialog.dismiss();editOrder(activity,result);});
            });});
            export.setOnClickListener(v->{export.setEnabled(false);run(()->{
                GpxRoute loaded=null;String error=null;
                try{loaded=new GpxStore(activity).load(entry.id);}catch(IOException|RuntimeException e){error=message(e,I18n.t("Could not open that route."));}
                final GpxRoute result=loaded;final String err=error;
                MAIN.post(()->{if(!alive(activity)||!dialog.isShowing())return;export.setEnabled(true);
                    if(result==null){note(activity,err);return;}dialog.dismiss();exportRoute(activity,()->result);});
            });});
        });
        present(activity, dialog);
    }

    private static void editMetadata(Activity activity,GpxStore.Entry entry,AlertDialog detail,Selection selection){
        Context ui=MapTheme.wrap(activity);LinearLayout form=new LinearLayout(ui);form.setOrientation(LinearLayout.VERTICAL);
        int pad=MapTheme.dp(ui,16);form.setPadding(pad,0,pad,pad);
        GpxStore.Metadata m=entry.metadata==null?GpxStore.Metadata.empty():entry.metadata;
        form.addView(label(ui,tr("Optional, user-entered data only. Validity uses the UTC date and never implies live availability.","Dados opcionais informados por você. Validade usa a data UTC e não garante disponibilidade em tempo real."),12));
        if(entry.metadata==null)form.addView(label(ui,tr("Previous metadata is unreadable. Saving replaces it.","Metadados anteriores ilegíveis. Salvar os substitui."),12));
        String[] labels={tr("City","Cidade"),tr("Country","País"),tr("Event","Evento"),tr("Purpose","Finalidade"),tr("Source","Origem"),tr("Valid through (YYYY-MM-DD, UTC)","Válida até (AAAA-MM-DD, UTC)")};
        String[] values={m.city,m.country,m.event,m.purpose,m.source,m.validThrough};EditText[] fields=new EditText[labels.length];
        for(int i=0;i<labels.length;i++){
            form.addView(label(ui,labels[i],13));EditText field=new EditText(ui);fields[i]=field;
            field.setSingleLine(true);field.setText(values[i]);field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(i==5?10:GpxStore.Metadata.TEXT_LIMIT)});
            field.setContentDescription(labels[i]);form.addView(field);
        }
        android.widget.ScrollView scroll=new android.widget.ScrollView(ui);scroll.addView(form);
        AlertDialog editor=new AlertDialog.Builder(ui).setTitle(tr("Route organization","Organização da rota"))
            .setView(scroll).setNegativeButton(I18n.t("Cancel"),null).setPositiveButton(I18n.t("Save"),null).create();
        editor.setOnShowListener(d->editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            final GpxStore.Metadata value;
            try{value=new GpxStore.Metadata(fields[0].getText().toString(),fields[1].getText().toString(),fields[2].getText().toString(),fields[3].getText().toString(),fields[4].getText().toString(),fields[5].getText().toString());}
            catch(IllegalArgumentException invalid){note(activity,tr("Check the fields and the validity date.","Confira os campos e a data de validade."));return;}
            editor.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            run(()->{
                GpxStore.Entry updated=null;String error=null;
                try{updated=new GpxStore(activity).saveMetadata(entry.id,value);}catch(IOException|RuntimeException e){error=message(e,tr("Could not save metadata.","Não foi possível salvar os metadados."));}
                final GpxStore.Entry result=updated;final String err=error;
                MAIN.post(()->{
                    if(!alive(activity)||!editor.isShowing())return;
                    if(result==null){editor.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);note(activity,err);return;}
                    editor.dismiss();if(detail.isShowing())detail.dismiss();showEntry(activity,result,selection);
                });
            });
        }));
        present(activity,editor);MapTheme.style(form);
    }

    private static void promptRename(Activity activity,GpxStore.Entry entry,AlertDialog detail,Selection selection){
        Context ui=MapTheme.wrap(activity);LinearLayout form=new LinearLayout(ui);form.setOrientation(LinearLayout.VERTICAL);
        EditText name=new EditText(ui);name.setSingleLine(true);name.setText(entry.name);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(NAME_LIMIT)});form.addView(name);
        AlertDialog dialog=new AlertDialog.Builder(ui).setTitle("pt-BR".equals(I18n.language())?"Renomear rota":I18n.t("Rename route"))
            .setView(form).setNegativeButton(I18n.t("Cancel"),null).setPositiveButton(I18n.t("Save"),null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            final String value=name.getText().toString();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            run(()->{
                String error=null;try{new GpxStore(activity).rename(entry.id,value);}
                catch(IOException|RuntimeException e){error=message(e,I18n.t("Could not save the route."));}
                final String err=error;
                MAIN.post(()->{if(!alive(activity)||!dialog.isShowing())return;
                    if(err!=null){name.setError(err);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);return;}
                    dialog.dismiss();if(detail.isShowing())detail.dismiss();loadList(activity,selection);
                });
            });
        }));
        present(activity,dialog);
    }

    private static void loadRoute(Activity activity, GpxStore.Entry entry, Selection selection, AlertDialog detail) {
        detail.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        run(() -> {
            GpxRoute route = null;
            String error = null;
            try { route = new GpxStore(activity).load(entry.id); }
            catch (IOException | RuntimeException e) { error = message(e, I18n.t("Could not open that route.")); }
            final GpxRoute result = route;
            final String err = error;
            MAIN.post(() -> {
                if (!alive(activity)) return;
                if (result == null) {
                    if (detail.isShowing()) detail.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                    note(activity, err);
                    return;
                }
                selection.onRoute(result);
                if (detail.isShowing()) detail.dismiss();
                note(activity, I18n.format("Selected “%s” (%d stops).", result.name, result.points().length));
            });
        });
    }

    private static void confirmDelete(Activity activity, GpxStore.Entry entry, AlertDialog detail, Selection selection) {
        AlertDialog confirm = new AlertDialog.Builder(MapTheme.wrap(activity)).setTitle(I18n.t("Delete saved route?"))
            .setMessage(I18n.format("“%1$s” will be removed. Any active walk is unaffected.", String.valueOf((Object)(entry.name))))
            .setNegativeButton(I18n.t("Cancel"), null).setPositiveButton(I18n.t("Delete"), null).create();
        confirm.setOnShowListener(d -> confirm.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            confirm.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            run(() -> {
                String error = null;
                try { new GpxStore(activity).delete(entry.id); }
                catch (IOException | RuntimeException e) { error = message(e, I18n.t("Could not delete that route.")); }
                final String err = error;
                MAIN.post(() -> {
                    if (!alive(activity)) return;
                    if (err != null) {
                        if (confirm.isShowing()) confirm.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                        note(activity, err);
                        return;
                    }
                    if (confirm.isShowing()) confirm.dismiss();
                    if (detail.isShowing()) detail.dismiss();
                    note(activity, I18n.format("Deleted “%1$s”.", String.valueOf((Object)(entry.name))));
                    loadList(activity, selection); // reopen the refreshed list
                });
            });
        }));
        present(activity, confirm);
    }

    // ---- save ----------------------------------------------------------------------------

    private static void promptSave(Activity activity, GpxRoute current) {
        Context ui = MapTheme.wrap(activity);
        LinearLayout form = new LinearLayout(ui);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = MapTheme.dp(ui, 20);
        form.setPadding(pad, 0, pad, 0);
        int count = current.points().length;
        form.addView(label(ui, I18n.format("%1$s will be saved.", String.valueOf((Object)(count + (count == 1 ? I18n.t(" stop") : I18n.t(" stops"))))), 14));
        EditText name = new EditText(ui);
        name.setHint(I18n.t("Route name"));
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(NAME_LIMIT)});
        name.setText(current.name);
        form.addView(name);
        AlertDialog dialog = new AlertDialog.Builder(ui).setTitle(I18n.t("Save route")).setView(form)
            .setNegativeButton(I18n.t("Cancel"), null).setPositiveButton(I18n.t("Save"), null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final GpxRoute toSave;
            try { toSave = new GpxRoute(name.getText().toString(), current.points()); }
            catch (IllegalArgumentException e) { name.setError(message(e, I18n.t("Enter a route name."))); return; }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            run(() -> {
                String error = null;
                try { new GpxStore(activity).save(toSave); }
                catch (IOException | RuntimeException e) { error = message(e, I18n.t("Could not save the route.")); }
                final String err = error;
                MAIN.post(() -> {
                    if (!alive(activity)) return;
                    if (err != null) {
                        if (dialog.isShowing()) dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                        name.setError(err);
                        return;
                    }
                    if (dialog.isShowing()) dialog.dismiss();
                    note(activity, I18n.format("Saved “%1$s”.", String.valueOf((Object)(toSave.name))));
                });
            });
        }));
        present(activity, dialog);
    }

    /** File results arrive before resume; reopen only after this activity has focus. */
    static void whenResumed(Activity activity,Runnable action) {
        final long until=android.os.SystemClock.uptimeMillis()+5000;
        MAIN.post(new Runnable(){public void run(){
            if(!alive(activity))return;
            if(activity.hasWindowFocus()){action.run();return;}
            if(android.os.SystemClock.uptimeMillis()<until)MAIN.postDelayed(this,100);
        }});
    }

    // ---- helpers -------------------------------------------------------------------------

    private static boolean alive(Activity a) { return a != null && !a.isFinishing() && !a.isDestroyed(); }

    /** One bounded off-main worker per operation; the codec/store cap the stream, so each run is short. */
    private static Thread run(Runnable io) {
        Thread thread = new Thread(io, "pgs-gpx-io");
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private static void present(Activity activity, AlertDialog dialog) {
        if (!alive(activity)) return;
        DialogLifecycle.bind(activity, dialog, null); // scoped to the foreground activity like the other map dialogs
        dialog.show();
    }

    /** Resolves a readable name from the content URI (off-main); extension stripped. */
    private static String displayName(Activity activity, Uri uri) {
        String name = null;
        Cursor cursor = null;
        try {
            cursor = activity.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
        } catch (RuntimeException ignored) {
        } finally { if (cursor != null) cursor.close(); }
        if (name == null) name = uri.getLastPathSegment();
        if (name == null) return I18n.t("Imported route");
        int slash = name.lastIndexOf('/');
        if (slash >= 0) name = name.substring(slash + 1);
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        name = name.trim();
        return name.isEmpty() ? I18n.t("Imported route") : name;
    }

    /** A safe, bounded {@code .gpx} file name suggestion for the create picker. */
    private static String fileName(String name,RouteExport.Format format) {
        String base = name == null ? "route" : name.trim();
        if (base.isEmpty()) base = "route";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < base.length() && out.length() < 40; i++) {
            char ch = base.charAt(i);
            out.append(Character.isLetterOrDigit(ch) || ch == '-' || ch == '_' ? ch : '-');
        }
        return out + format.extension;
    }

    private static String title(String name, int index) {
        return name == null || name.trim().isEmpty() ? "Route " + (index + 1) : name.trim();
    }

    private static String message(Throwable e, String fallback) {
        String m = e == null ? null : e.getMessage();
        return m == null || m.trim().isEmpty() ? fallback : m;
    }

    private static void note(Activity a, String m) {
        if (alive(a) && m != null) Toast.makeText(a, m, Toast.LENGTH_LONG).show();
    }

    private static TextView label(Context c, String text, int size) {
        TextView v = new TextView(c);
        v.setText(text);
        v.setTextSize(size);
        return v;
    }
}
