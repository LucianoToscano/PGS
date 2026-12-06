package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Properties;

/** Account settings are persisted by Control alongside its other properties. */
public final class SmartCatchSettings {
    private SmartCatchSettings() {}
    private static final SmartCatchPreferences preferences=new SmartCatchPreferences();
    private static final VgpTriggerPreferences triggers=new VgpTriggerPreferences();
    /** Auto off/on state: re-checked at most every CHECK_MS, and only while VGP is on with VGP+ and the trigger. */
    private static final Object TRIGGER_LOCK=new Object();
    private static final long CHECK_MS=2000, FRESH_MS=120_000;
    private static boolean held;
    private static long checkedAt;
    private static String checkedKey="",heldStatus="";
    private static final BerryPriorityPicker.Source BERRIES=new BerryPriorityPicker.Source("Standard berry",
        new int[]{0,701,703,705,706,708},new String[]{"Off","Razz Berry","Nanab Berry","Pinap Berry","Golden Razz Berry","Silver Pinap Berry"},
        preferences::berries,BerryPriority::validVgpId,id->set("Berry",BerryPriority.select(preferences.berries(),id,BerryPriority::validVgpId)));
    private static final String[] SPEED_NAMES={"Normal (about 1.5 s)","Fast (about 1 s)","Fastest (about 0.5 s)","≈ 3 s","≈ 5 s"};
    public static void init(Context context) {}
    public static void read(Properties p){preferences.read(p);triggers.read(p);synchronized(TRIGGER_LOCK){held=false;heldStatus="";checkedAt=0;checkedKey="";}}
    public static void write(Properties p){preferences.write(p);triggers.write(p);}
    public static String config(){return preferences.config();}
    /** Gym-disc spinning follows VGP's actual run/cooldown gate, not catch availability. */
    public static boolean gymSpinActive(){return preferences.enabled()&&preferences.spinGyms()&&Control.vgpEnabled()&&!vgpHeld()&&!Control.gameRoutesSpinProtected();}
    public static String normalizeSpecies(String value){return SmartCatchPreferences.normalizeSpecies(value);}
    static int speed(){return preferences.speed();}
    static boolean shinyOnly(){return preferences.shinyOnly();}
    static void setShinyOnly(boolean value){if(value!=preferences.shinyOnly())set("ShinyOnly",value);}
    static boolean backgroundOnly(){return preferences.backgroundOnly();}
    static boolean premiumIv(){return preferences.premiumIv();}
    static String candySpecies(){return preferences.candySpecies();}
    static void setCandySpecies(String value){set("CandySpecies",value);}
    static String catchSpecies(){return preferences.catchSpecies();}
    static void setCatchSpecies(String value){set("CatchSpecies",value);}
    /**
     * Whether the auto off trigger holds VGP off now. Until a recent Session stats reading exists (the
     * game reports its counters about every 10 s) VGP is held off too, so it never runs on a stale count.
     */
    static boolean vgpHeld(){
        if(!preferences.enabled()||!triggers.enabled()){synchronized(TRIGGER_LOCK){held=false;heldStatus="";checkedKey="";}return false;}
        long now=android.os.SystemClock.elapsedRealtime();String key=triggers.key();
        synchronized(TRIGGER_LOCK){if(key.equals(checkedKey)&&checkedAt>0&&now-checkedAt>=0&&now-checkedAt<CHECK_MS)return held;}
        SessionStatsHistory.Change change=SessionStats.change(triggers.windowMs());
        long wall=System.currentTimeMillis();
        boolean fresh=change!=null&&wall-change.updatedAt>=-FRESH_MS&&wall-change.updatedAt<=FRESH_MS;
        long count=fresh?Math.round(change.get(triggers.counter())):-1;
        String logged=null;boolean result;
        synchronized(TRIGGER_LOCK){
            boolean previous=held,before=key.equals(checkedKey)&&held;  // new settings start the off/on decision again
            if(!fresh){held=true;heldStatus="Auto off: waiting for the game's counts";}
            else{held=triggers.holds(before,count);heldStatus=held?localizedHeldStatus(count):"";}
            if(fresh&&held!=previous)logged=(held?"OFF: ":"ON: ")+triggers.describe(count)+" (off at "+triggers.off()+", on below "+triggers.on()+")";
            checkedKey=key;checkedAt=now;result=held;
        }
        if(logged!=null)Control.event("vgp-trigger",logged);
        return result;
    }
    /** The VGP status while the trigger holds it off, otherwise empty. */
    static String vgpHeldStatus(){synchronized(TRIGGER_LOCK){return held?("Auto off: waiting for the game's counts".equals(heldStatus)?I18n.t(heldStatus):heldStatus):"";}}
    private static String triggerNow(){
        SessionStatsHistory.Change change=SessionStats.change(triggers.windowMs());
        if(change==null)return I18n.t("Now: no Session stats reading yet.");
        String now=I18n.format("Now: %1$s.",localizedCount(Math.round(change.get(triggers.counter())))+" · "+I18n.t(VgpTriggerPreferences.WINDOW_NAMES[triggers.window()]));
        if(change.coveredMs+120_000<triggers.windowMs())now+=" "+I18n.format("PGS has readings for only %1$s h of that, so the real figure may be higher.",Math.max(1,Math.round(change.coveredMs/3600_000.0)));
        return now;
    }
    private static String localizedCount(long count) {
        return String.format(java.util.Locale.ROOT,"%,d",count)+" "+I18n.t(VgpTriggerPreferences.METRIC_NAMES[triggers.metric()]);
    }
    private static String localizedHeldStatus(long count) {
        String value=localizedCount(count), window=I18n.t(VgpTriggerPreferences.WINDOW_NAMES[triggers.window()]);
        int on=triggers.on();
        return on>0?I18n.format("Auto off: %1$s · %2$s · on below %3$s",value,window,on)
            :I18n.format("Auto off: %1$s · %2$s · stays off",value,window);
    }
    private static void setTrigger(String key,Object value){triggers.set(key,String.valueOf(value));synchronized(TRIGGER_LOCK){checkedKey="";}persist();}
    private static String count(String ids,String none){return ids.isEmpty()?I18n.t(none):I18n.format("%1$s selected",ids.split(",").length);}
    private static void set(String key,Object value){preferences.set(key,String.valueOf(value));persist();}
    private static void persist(){Control.saveSettings();}
    public static Runnable populate(Activity activity,LinearLayout body){
        Context ui=body.getContext();
        CheckBox mode=new CheckBox(ui);mode.setText(I18n.t("VGP+"));mode.setChecked(preferences.enabled());body.addView(mode);
        LinearLayout options=new LinearLayout(ui);options.setOrientation(LinearLayout.VERTICAL);body.addView(options);
        TextView description=new TextView(ui);description.setText(I18n.t("Use the VGP overlay to start or stop. VGP+ adds ball, berry and throw choices. High CP/level targets use Ultra Balls; set a threshold to 0 to disable it."));options.addView(description);
        TextView standard=row(activity,options,I18n.t("Standard ball"),new String[]{I18n.t("Poké Ball"),I18n.t("Great Ball"),I18n.t("Ultra Ball")},preferences.ball()-1,index->{set("Ball",index+1);});
        CheckBox auto=new CheckBox(ui);auto.setText(I18n.t("VGP+ auto ball"));auto.setChecked(preferences.autoBall());options.addView(auto);
        TextView autoTarget=button(options,I18n.format("VGP+ auto ball target: %1$s%%", String.valueOf((Object)(preferences.autoBallTarget()))));
        TextView autoHelp=new TextView(ui);autoHelp.setText(I18n.t("Replaces the standard ball: throws the cheapest ball whose catch chance reaches the target, from the server's catch rate with your berry, throw rating and curveball. The Ultra Ball rules below still apply, and a Master Ball is never used."));options.addView(autoHelp);
        autoTarget.setOnClickListener(v->{
            int[] targets=Control.AUTO_BALL_TARGETS;int next=targets[0];
            for(int i=0;i<targets.length;i++)if(targets[i]==preferences.autoBallTarget()){next=targets[(i+1)%targets.length];break;}
            set("AutoBallTarget",next);autoTarget.setText(I18n.format("VGP+ auto ball target: %1$s%%", String.valueOf((Object)(next))));});
        TextView berries=button(options,I18n.format("Standard berry: %1$s",BERRIES.summary()));
        BerryPriorityPicker berryPicker=new BerryPriorityPicker(activity,()->berries.setText(I18n.format("Standard berry: %1$s",BERRIES.summary())),BERRIES);
        berries.setOnClickListener(v->berryPicker.show());
        TextView berriesHelp=new TextView(ui);berriesHelp.setText(I18n.t("Choose up to 3 berries in order. VGP+ uses the first one you have in stock."));options.addView(berriesHelp);
        CheckBox special=new CheckBox(ui);special.setText(I18n.t("Shiny: Ultra Ball + Golden Razz"));special.setChecked(preferences.premium());options.addView(special);
        special.setOnCheckedChangeListener((v,on)->{set("Premium",on);});
        CheckBox highIv=new CheckBox(ui);highIv.setText(I18n.t("IV ≥90%: Ultra Ball + Golden Razz"));highIv.setChecked(preferences.premiumIv());options.addView(highIv);
        highIv.setOnCheckedChangeListener((v,on)->{set("PremiumIv",on);});
        input(activity,options,I18n.t("High CP threshold (0–10000)"),String.valueOf(preferences.highCp()),value->{int n=bounded(value,10000);set("HighCp",n);},true);
        input(activity,options,I18n.t("High level threshold (0–50)"),String.valueOf(preferences.highLevel()),value->{int n=bounded(value,50);set("HighLevel",n);},true);
        TextView rating=row(activity,options,I18n.t("Throw rating"),new String[]{I18n.t("Default"),I18n.t("Nice"),I18n.t("Great"),I18n.t("Excellent")},preferences.grade(),index->{set("Grade",index);});
        Runnable[] afterVariety={null};
        row(activity,options,I18n.t("Throw variety"),I18n.options(Control.THROW_VARIETY_LABELS),preferences.variety(),index->{set("Variety",index);if(afterVariety[0]!=null)afterVariety[0].run();});
        TextView varietyHelp=new TextView(ui);varietyHelp.setText(I18n.t("Throw variety picks a rating at random for each throw, with even odds. All includes a plain throw. It replaces the throw rating while on."));options.addView(varietyHelp);
        CheckBox curved=new CheckBox(ui);curved.setText(I18n.t("Curveball"));curved.setChecked(preferences.curve());options.addView(curved);
        curved.setOnCheckedChangeListener((v,on)->{set("Curve",on);});
        row(activity,options,I18n.t("Catch speed"),I18n.options(SPEED_NAMES),preferences.speed(),index->{set("Speed",index);});
        TextView speedHelp=new TextView(ui);speedHelp.setText(I18n.t("How long VGP+ waits before each throw and before looking for the next Pokémon. Faster catching is less like normal play."));options.addView(speedHelp);
        CheckBox gymSpin=new CheckBox(ui);gymSpin.setText(I18n.t("Auto-spin Gym discs"));gymSpin.setChecked(preferences.spinGyms());options.addView(gymSpin);
        TextView gymSpinHelp=new TextView(ui);gymSpinHelp.setText(I18n.t("While VGP is running on the map, spin nearby Gym discs of any team within 80 m when the item bag has room."));options.addView(gymSpinHelp);
        gymSpin.setOnCheckedChangeListener((v,on)->{if(on!=preferences.spinGyms())set("SpinGyms",on);});
        TextView candy=button(options,I18n.format("Candy species (Pinap): %1$s", String.valueOf((Object)(count(preferences.candySpecies(),"None")))));
        candy.setOnClickListener(v->SmartCatchSpeciesDialog.show(activity,()->candy.setText(I18n.format("Candy species (Pinap): %1$s", String.valueOf((Object)(count(preferences.candySpecies(),"None")))))));
        CheckBox shinyOnly=new CheckBox(ui);shinyOnly.setText(I18n.t("Catch only shinies"));shinyOnly.setChecked(preferences.shinyOnly());options.addView(shinyOnly);
        TextView shinyOnlyHelp=new TextView(ui);shinyOnlyHelp.setText(I18n.t("VGP+ still opens every Pokémon to see whether it is shiny, but throws only at shinies and leaves the rest on the map. Each one it opens counts as an encounter."));options.addView(shinyOnlyHelp);
        shinyOnly.setOnCheckedChangeListener((v,on)->{if(on!=preferences.shinyOnly())set("ShinyOnly",on);});
        CheckBox backgroundOnly=new CheckBox(ui);backgroundOnly.setText(I18n.t("Catch only backgrounds"));backgroundOnly.setChecked(preferences.backgroundOnly());options.addView(backgroundOnly);
        TextView backgroundOnlyHelp=new TextView(ui);backgroundOnlyHelp.setText(I18n.t("Throws only at Pokémon with a location or special background. With both on, catches shinies and backgrounds."));options.addView(backgroundOnlyHelp);
        backgroundOnly.setOnCheckedChangeListener((v,on)->{if(on!=preferences.backgroundOnly())set("BackgroundOnly",on);});
        TextView only=button(options,I18n.format("Catch only: %1$s", String.valueOf((Object)(count(preferences.catchSpecies(),"All species")))));
        TextView onlyHelp=new TextView(ui);onlyHelp.setText(I18n.t("When species are selected, VGP+ catches only those species. Shiny and background filters also apply to the selected species."));options.addView(onlyHelp);
        only.setOnClickListener(v->SmartCatchSpeciesDialog.showCatchOnly(activity,()->only.setText(I18n.format("Catch only: %1$s", String.valueOf((Object)(count(preferences.catchSpecies(),"All species")))))));
        CheckBox trigger=new CheckBox(ui);trigger.setText(I18n.t("Auto off/on triggers"));trigger.setChecked(triggers.enabled());options.addView(trigger);
        LinearLayout triggerOptions=new LinearLayout(ui);triggerOptions.setOrientation(LinearLayout.VERTICAL);options.addView(triggerOptions);
        TextView triggerHelp=new TextView(ui);triggerHelp.setText(I18n.t("Turns VGP off once the count below reaches the off value, and back on once it falls below the on value. The counts are the game's own, the same as Session stats, so they include raids, research, Rocket battles and play on other devices. The counts update about once a minute, so VGP can go slightly past the off value. An on value of 0 keeps VGP off until you change the trigger. You choose the limits; PGS does not know the game's caps."));triggerOptions.addView(triggerHelp);
        row(activity,triggerOptions,I18n.t("Count"),I18n.options(VgpTriggerPreferences.METRIC_NAMES),triggers.metric(),index->setTrigger("Metric",index));
        row(activity,triggerOptions,I18n.t("Over"),I18n.options(VgpTriggerPreferences.WINDOW_NAMES),triggers.window(),index->setTrigger("Window",index));
        TextView[] limits={null,null};Runnable showLimits=()->{limits[0].setText(I18n.t("Turn off at")+": "+triggers.off());limits[1].setText(I18n.t("Turn back on below")+": "+(triggers.on()==0?I18n.t("0 (stays off)"):String.valueOf(triggers.on())));};
        limits[0]=number(activity,triggerOptions,I18n.format("Turn off at (1–%1$s)", VgpTriggerPreferences.MAX),triggers::off,value->setTrigger("Off",value),showLimits);
        limits[1]=number(activity,triggerOptions,I18n.t("Turn back on below (0 to the off value)"),triggers::on,value->setTrigger("On",value),showLimits);
        showLimits.run();
        TextView triggerNow=new TextView(ui);triggerOptions.addView(triggerNow);
        Runnable refresh=()->{mode.setChecked(preferences.enabled());trigger.setChecked(triggers.enabled());triggerNow.setText(triggerNow());showLimits.run();gymSpin.setChecked(preferences.spinGyms());auto.setChecked(preferences.autoBall());shinyOnly.setChecked(preferences.shinyOnly());SettingsUi.enabled(mode,Control.vgpOverlay());SettingsUi.enabled(options,Control.vgpOverlay()&&preferences.enabled());if(Control.vgpOverlay()&&preferences.enabled()){SettingsUi.enabled(autoTarget,preferences.autoBall());SettingsUi.enabled(standard,!preferences.autoBall());SettingsUi.enabled(rating,preferences.variety()==0);SettingsUi.enabled(triggerOptions,triggers.enabled());}};
        afterVariety[0]=refresh;
        auto.setOnCheckedChangeListener((v,on)->{if(on!=preferences.autoBall())set("AutoBall",on);refresh.run();});
        mode.setOnCheckedChangeListener((v,on)->{if(on!=preferences.enabled())set("Enabled",on);refresh.run();});
        trigger.setOnCheckedChangeListener((v,on)->{if(on!=triggers.enabled())setTrigger("Enabled",on);refresh.run();});
        refresh.run();return refresh;
    }
    public static void show(Activity activity){
        if(activity==null||activity.isFinishing()||activity.isDestroyed())return;
        Context ui=MapTheme.wrap(activity);LinearLayout body=new LinearLayout(ui);body.setOrientation(LinearLayout.VERTICAL);
        int pad=MapTheme.dp(ui,16);body.setPadding(pad,pad,pad,pad);Runnable refresh=populate(activity,body);
        ScrollView scroll=new ScrollView(ui);scroll.addView(body);
        AlertDialog dialog=new AlertDialog.Builder(ui).setTitle(I18n.t("VGP+")).setView(scroll).setPositiveButton(I18n.t("Done"),null).create();
        DialogLifecycle.bind(activity,dialog,null);dialog.setOnShowListener(d->{MapTheme.style(body);MapTheme.styleButtons(dialog);refresh.run();});dialog.show();
    }
    private interface Choice {void set(int index);}
    private interface Value {void set(String value);}
    private static int bounded(String value,int max){
        try{int n=Integer.parseInt(value.trim());if(n>=0&&n<=max)return n;}catch(NumberFormatException ignored){}
        throw new IllegalArgumentException("Enter a whole number from 0 to "+max+".");
    }
    private static TextView button(LinearLayout body,String text){
        android.widget.Button b=new android.widget.Button(body.getContext());b.setText(text);b.setAllCaps(false);body.addView(b);return b;
    }
    private static TextView row(Activity a,LinearLayout body,String title,String[] names,int selected,Choice save){
        TextView button=button(body,title+": "+names[selected]);final int[] current={selected};
        button.setOnClickListener(v->{
            AlertDialog d=new AlertDialog.Builder(MapTheme.wrap(a)).setTitle(title).setSingleChoiceItems(names,current[0],(dialog,index)->{save.set(index);current[0]=index;button.setText(title+": "+names[index]);dialog.dismiss();}).setNegativeButton(I18n.t("Cancel"),null).create();
            DialogLifecycle.bind(a,d,null);d.setOnShowListener(x->MapTheme.styleButtons(d));d.show();
        });
        return button;
    }
    /** A number button whose text {@code show} keeps up to date, since one value can change another. */
    private static TextView number(Activity a,LinearLayout body,String title,java.util.function.IntSupplier get,Value save,Runnable show){
        TextView button=button(body,"");
        button.setOnClickListener(v->{
            Context ui=MapTheme.wrap(a);EditText edit=new EditText(ui);edit.setSingleLine(true);edit.setText(String.valueOf(get.getAsInt()));
            edit.setInputType(InputType.TYPE_CLASS_NUMBER);
            AlertDialog d=new AlertDialog.Builder(ui).setTitle(title).setView(edit).setPositiveButton(I18n.t("Save"),null).setNegativeButton(I18n.t("Cancel"),null).create();
            DialogLifecycle.bind(a,d,null);d.setOnShowListener(x->{MapTheme.style(edit);MapTheme.styleButtons(d);d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{
                try{save.set(edit.getText().toString());show.run();d.dismiss();}
                catch(IllegalArgumentException e){edit.setError(e.getMessage());}
            });});d.show();
        });
        return button;
    }
    private static void input(Activity a,LinearLayout body,String title,String initial,Value save,boolean numeric){
        TextView button=button(body,title+": "+(initial.isEmpty()?I18n.t("None"):initial));final String[] current={initial};
        button.setOnClickListener(v->{
            Context ui=MapTheme.wrap(a);EditText edit=new EditText(ui);edit.setSingleLine(true);edit.setText(current[0]);
            edit.setInputType(numeric?InputType.TYPE_CLASS_NUMBER:InputType.TYPE_CLASS_TEXT);
            AlertDialog d=new AlertDialog.Builder(ui).setTitle(title).setView(edit).setPositiveButton(I18n.t("Save"),null).setNegativeButton(I18n.t("Cancel"),null).create();
            DialogLifecycle.bind(a,d,null);d.setOnShowListener(x->{MapTheme.style(edit);MapTheme.styleButtons(d);d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{
                try{String value=edit.getText().toString();save.set(value);current[0]=numeric?value.trim():normalizeSpecies(value);button.setText(title+": "+(current[0].isEmpty()?I18n.t("None"):current[0]));d.dismiss();}
                catch(IllegalArgumentException e){edit.setError(e.getMessage());}
            });});d.show();
        });
    }
}

/** Feature-specific entry points; all species lists share PokemonSpeciesDialog. */
final class SmartCatchSpeciesDialog {
    private SmartCatchSpeciesDialog() {}
    static void show(Activity activity, Runnable onSaved) {
        PokemonSpeciesDialog.show(activity, I18n.t("Candy species (Pinap)"), I18n.t("species"), 200,
            SmartCatchSettings::candySpecies, SmartCatchSettings::setCandySpecies, onSaved,
            I18n.t("None (no candy species selected)"), null);
    }
    static void showCatchOnly(Activity activity, Runnable onSaved) {
        PokemonSpeciesDialog.show(activity, I18n.t("Catch only these species"), I18n.t("species"), 200,
            SmartCatchSettings::catchSpecies, SmartCatchSettings::setCatchSpecies, onSaved,
            I18n.t("All species (no selection)"), null);
    }
    static void show(Activity activity, String title, String noun, int max,
                     java.util.function.Supplier<String> load, java.util.function.Consumer<String> save, Runnable onSaved) {
        PokemonSpeciesDialog.show(activity, title, noun, max, load, save, onSaved, I18n.t("All species (no selection)"), null);
    }
}
