package dev.pgs;

import android.app.*;
import android.widget.*;
import android.view.Gravity;
import java.util.Locale;

/** Account chooser; authentication remains in the game's Google/PTC sign-in flow. */
final class AccountsDialog {
    static void show(Activity activity) {
        android.content.Context ui=MapTheme.wrap(activity);
        final TrainerPrivacyPolicy.State privacy=Control.trainerPrivacy();
        final java.util.ArrayList<AlertDialog> children=new java.util.ArrayList<>();
        LinearLayout body=new LinearLayout(ui);body.setOrientation(1);int pad=MapTheme.dp(activity,16);body.setPadding(pad,pad,pad,pad);
        TextView status=new TextView(ui);status.setText(AccountProfiles.status());status.setTextSize(16);body.addView(status);
        TextView explanation=new TextView(ui);
        explanation.setText(I18n.t("Each account keeps its settings, location and saved sign-in. Switching restarts the game. Sign in once per account; expired sessions may require sign-in again."));
        explanation.setPadding(0,pad,0,pad);body.addView(explanation);
        // Global settings: every account uses the main account's settings; each keeps its own for later.
        LinearLayout globalRow=new LinearLayout(ui);globalRow.setOrientation(0);globalRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView globalLabel=new TextView(ui);globalLabel.setText(I18n.t("Global settings"));globalLabel.setTextSize(16);globalRow.addView(globalLabel,new LinearLayout.LayoutParams(0,-2,1));
        Switch global=new Switch(ui);global.setContentDescription(I18n.t("Global settings"));global.setChecked(AccountProfiles.globalSettings());globalRow.addView(global);body.addView(globalRow);
        TextView globalNote=new TextView(ui);globalNote.setText(I18n.t("Every account uses the main account’s settings and favorites. Turn this off to use each account’s own lists."));
        globalNote.setPadding(0,0,0,pad/2);body.addView(globalNote);
        CheckBox syncLocation=new CheckBox(ui);syncLocation.setText(I18n.t("Sync location across accounts"));
        syncLocation.setContentDescription(I18n.t("Sync location across accounts"));syncLocation.setChecked(AccountProfiles.globalLocation());
        body.addView(syncLocation);
        TextView syncLocationNote=new TextView(ui);syncLocationNote.setText(I18n.t("Every account uses the main account's spoofed location. Each account's own saved location comes back when this is off."));
        syncLocationNote.setPadding(0,0,0,pad/2);body.addView(syncLocationNote);
        ScrollView scroll=new ScrollView(ui);LinearLayout rows=new LinearLayout(ui);rows.setOrientation(1);scroll.addView(rows);body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        AccountProfileStore store=AccountProfiles.store();
        java.util.ArrayList<Button> switches=new java.util.ArrayList<>();
        java.util.LinkedHashMap<Button,String> deletions=new java.util.LinkedHashMap<>();
        java.util.LinkedHashMap<String,TextView> labels=new java.util.LinkedHashMap<>();
        java.util.LinkedHashMap<String,TextView> coordsMap=new java.util.LinkedHashMap<>();
        java.util.LinkedHashMap<String,Button> mains=new java.util.LinkedHashMap<>();
        java.util.LinkedHashMap<String,String> names=new java.util.LinkedHashMap<>();
        java.util.LinkedHashMap<String,Integer> ordinals=new java.util.LinkedHashMap<>();
        java.util.function.Function<String,String> display=id->privacy.display(names.get(id),ordinals.getOrDefault(id,0));
        Runnable marks=()->{if(Control.trainerPrivacy()!=privacy)return;for(java.util.Map.Entry<String,TextView> e:labels.entrySet())e.getValue().setText(title(e.getKey(),display.apply(e.getKey())));
            for(java.util.Map.Entry<String,TextView> e:coordsMap.entrySet())bindCoords(store,privacy,e.getKey(),e.getValue());
            for(java.util.Map.Entry<String,Button> e:mains.entrySet())e.getValue().setVisibility(e.getKey().equals(AccountProfiles.mainId())?android.view.View.GONE:android.view.View.VISIBLE);};
        if(store!=null)for(AccountProfileStore.Profile profile:store.list()){
            LinearLayout row=new LinearLayout(ui);row.setOrientation(1);row.setPadding(0,pad/2,0,pad/2);
            names.put(profile.id,profile.label);ordinals.put(profile.id,ordinals.size()+1);
            TextView label=new TextView(ui);label.setText(title(profile.id,display.apply(profile.id)));label.setTextSize(17);row.addView(label);
            labels.put(profile.id,label);
            TextView coords=new TextView(ui);bindCoords(store,privacy,profile.id,coords);row.addView(coords);coordsMap.put(profile.id,coords);
            LinearLayout actions=new LinearLayout(ui);actions.setGravity(Gravity.END);row.addView(actions);
            Button rename=new Button(ui);rename.setText(I18n.t("Rename"));actions.addView(rename);
            rename.setOnClickListener(v->{
                if(Control.trainerPrivacy()!=privacy)return;
                EditText name=new EditText(ui);name.setSingleLine(true);
                if(!privacy.privateMode())name.setText(names.get(profile.id));else name.setHint(I18n.t("New account label"));
                showChild(activity,children,new AlertDialog.Builder(ui).setTitle(I18n.t("Account name")).setView(name)
                    .setNegativeButton(I18n.t("Cancel"),null).setPositiveButton(I18n.t("Save"),(d,w)->{
                        if(Control.trainerPrivacy()!=privacy)return;
                        String value=name.getText().toString();
                        AccountProfiles.rename(profile.id,value,()->{names.put(profile.id,value);if(Control.trainerPrivacy()==privacy)label.setText(title(profile.id,display.apply(profile.id)));});
                    }).create());
            });
            Button makeMain=new Button(ui);makeMain.setText(I18n.t("Make main"));actions.addView(makeMain);mains.put(profile.id,makeMain);
            makeMain.setVisibility(profile.id.equals(AccountProfiles.mainId())?android.view.View.GONE:android.view.View.VISIBLE);
            makeMain.setOnClickListener(v->{if(Control.trainerPrivacy()==privacy)apply(activity,children,privacy,AccountProfiles.globalSettings(),AccountProfiles.globalLocation(),profile.id,display.apply(profile.id),marks,null);});
            Button change=new Button(ui);change.setText(I18n.t("Switch"));change.setEnabled(AccountProfiles.canSwitch()&&!profile.id.equals(AccountProfiles.currentId()));actions.addView(change);
            if(!profile.id.equals(AccountProfiles.currentId()))switches.add(change);
            change.setOnClickListener(v->{if(Control.trainerPrivacy()==privacy)confirm(activity,children,privacy,profile.id,display.apply(profile.id));});rows.addView(row);
            Button delete=new Button(ui);delete.setText(I18n.t("Delete"));delete.setEnabled(AccountProfiles.canDelete(profile.id));actions.addView(delete);deletions.put(delete,profile.id);
            delete.setContentDescription(profile.id.equals(AccountProfiles.currentId())?I18n.t("Switch accounts before deleting the current account"):I18n.t("Delete saved account"));
            delete.setOnClickListener(v->{
                if(Control.trainerPrivacy()!=privacy)return;
                showChild(activity,children,new AlertDialog.Builder(ui).setTitle(I18n.format("Delete %1$s?",display.apply(profile.id)))
                    .setMessage(I18n.format("Remove this saved sign-in, settings, location, favorites and routes from this device? Your Pokémon GO account will not be deleted.%1$s",
                        deleteSharedNote(profile.id,display.apply(AccountProfiles.currentId()))))
                    .setNegativeButton(I18n.t("Cancel"),null).setPositiveButton(I18n.t("Delete"),(d,w)->{
                        if(Control.trainerPrivacy()!=privacy)return;
                        AccountProfiles.delete(activity,profile.id,()->{switches.remove(change);deletions.remove(delete);rows.removeView(row);labels.remove(profile.id);coordsMap.remove(profile.id);mains.remove(profile.id);marks.run();});
                    }).create());
            });
        }
        global.setOnCheckedChangeListener((v,checked)->{if(checked==AccountProfiles.globalSettings())return;
            if(Control.trainerPrivacy()!=privacy)return;
            String main=AccountProfiles.mainId();apply(activity,children,privacy,checked,AccountProfiles.globalLocation(),main,display.apply(main),marks,()->global.setChecked(!checked));});
        syncLocation.setOnCheckedChangeListener((v,checked)->{if(checked==AccountProfiles.globalLocation())return;
            if(Control.trainerPrivacy()!=privacy)return;
            String main=AccountProfiles.mainId();apply(activity,children,privacy,AccountProfiles.globalSettings(),checked,main,display.apply(main),marks,()->syncLocation.setChecked(!checked));});
        Button add=new Button(ui);add.setText(I18n.t("Add account"));add.setEnabled(AccountProfiles.canSwitch());body.addView(add);
        Button reset=new Button(ui);reset.setText(I18n.t("Reset sign-in choices"));body.addView(reset);
        reset.setOnClickListener(v->{
            if(Control.trainerPrivacy()!=privacy)return;
            showChild(activity,children,new AlertDialog.Builder(ui).setTitle(I18n.t("Reset sign-in choices?"))
                .setMessage(I18n.t("The game will restart and ask for your date of birth again. Enter your own date of birth to see the sign-in methods available to you."))
                .setNegativeButton(I18n.t("Cancel"),null).setPositiveButton(I18n.t("Reset"),(d,w)->{if(Control.trainerPrivacy()==privacy)AccountProfiles.resetSignIn();}).create());
        });
        add.setOnClickListener(v->{
            if(Control.trainerPrivacy()!=privacy)return;
            EditText label=new EditText(ui);label.setSingleLine(true);label.setHint(I18n.t("Account name"));
            showChild(activity,children,new AlertDialog.Builder(ui).setTitle(I18n.t("Add account")).setMessage(I18n.t("Create a separate profile, then sign in with Google or PTC.")).setView(label)
                .setNegativeButton(I18n.t("Cancel"),null).setPositiveButton(I18n.t("Continue"),(d,w)->{
                    if(Control.trainerPrivacy()!=privacy)return;
                    try{String name=label.getText().toString().trim();AccountProfiles.add(activity,name.isEmpty()?"New account":name);}
                    catch(Exception error){Toast.makeText(activity,I18n.t("Could not add account"),Toast.LENGTH_SHORT).show();}
                }).create());
        });
        AlertDialog dialog=new AlertDialog.Builder(ui).setTitle(I18n.t("Accounts")).setView(body).setPositiveButton(I18n.t("Close"),null).create();
        android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
        Runnable refresh=new Runnable(){public void run(){
            if(!dialog.isShowing())return;
            if(Control.trainerPrivacy()!=privacy){dismissChildren(children);dialog.dismiss();return;}
            status.setText(AccountProfiles.status());
            boolean enabled=AccountProfiles.canSwitch();add.setEnabled(enabled);global.setEnabled(enabled);syncLocation.setEnabled(enabled);
            for(Button button:mains.values())button.setEnabled(enabled);
            reset.setEnabled(AccountProfiles.canResetSignIn());reset.setVisibility(enabled?android.view.View.GONE:android.view.View.VISIBLE);
            for(Button button:switches)button.setEnabled(enabled);
            for(java.util.Map.Entry<Button,String> entry:deletions.entrySet())entry.getKey().setEnabled(AccountProfiles.canDelete(entry.getValue()));
            handler.postDelayed(this,500);
        }};
        dialog.setOnShowListener(d->{MapTheme.fullScreen(dialog);MapTheme.style(body);MapTheme.styleButtons(dialog);handler.post(refresh);});
        DialogLifecycle.bind(activity,dialog,()->{handler.removeCallbacksAndMessages(null);dismissChildren(children);});dialog.show();
    }
    private static String title(String id,String label){
        return label+(id.equals(AccountProfiles.currentId())?" (current)":"")+(id.equals(AccountProfiles.mainId())?" · Main":"");
    }
    private static void bindCoords(AccountProfileStore store,TrainerPrivacyPolicy.State privacy,String id,TextView coords){
        if(store==null||privacy.privateMode()){coords.setText("");return;}
        try{android.util.AtomicFile f=new android.util.AtomicFile(store.dataFile(id,AccountProfiles.LOCATION_FILE));
            LocationState location=LocationState.decode(new String(f.readFully(),java.nio.charset.StandardCharsets.UTF_8));
            coords.setText(String.format(Locale.US,"%.5f, %.5f",location.latitude,location.longitude));
        }catch(Exception ignored){coords.setText("");}
    }
    private static String deleteSharedNote(String id,String currentName){
        boolean settings=AccountProfiles.deleteTakesSettings(id),location=AccountProfiles.deleteTakesLocation(id);
        if(!settings&&!location)return "";
        String what=settings&&location?I18n.t("global settings, favorites and synced location"):settings?I18n.t("global settings and favorites"):I18n.t("synced location");
        String own=settings&&location?I18n.t("saved settings, favorites and location"):settings?I18n.t("saved settings and favorites"):I18n.t("saved location");
        return "\n\n"+I18n.format("%1$s becomes the main account and keeps the %2$s in use now, replacing its own %3$s.",currentName,what,own);
    }
    /** Saves the global-settings/location choice, asking first when it means restarting with other files. */
    private static void showChild(Activity activity,java.util.List<AlertDialog> children,AlertDialog child){
        children.add(child);DialogLifecycle.bind(activity,child,()->children.remove(child));child.show();
    }
    private static void dismissChildren(java.util.List<AlertDialog> children){
        for(AlertDialog child:new java.util.ArrayList<>(children))if(child.isShowing())child.dismiss();
        children.clear();
    }
    private static void apply(Activity activity,java.util.List<AlertDialog> children,TrainerPrivacyPolicy.State privacy,boolean on,boolean syncLocation,String main,String mainName,Runnable saved,Runnable cancelled){
        boolean settingsChange=AccountProfiles.settingsOwnerChanges(on,main);
        boolean locationChange=AccountProfiles.locationOwnerChanges(syncLocation,main);
        if(!settingsChange&&!locationChange){AccountProfiles.setGlobalSettings(on,syncLocation,main,saved);return;}
        String title,message;
        if(settingsChange&&locationChange){
            title=I18n.t("Restart to apply changes?");
            boolean usingMain=on&&syncLocation;
            message=usingMain
                ?I18n.format("The game restarts and this account uses %1$s's settings and spoofed location. This account's own settings and location are kept for when global options are off.",mainName)
                :I18n.t("The game restarts to load this account's updated settings and spoofed location.");
        }else if(settingsChange){
            title=I18n.t("Restart to load settings?");
            message=on
                ?I18n.format("The game restarts and this account uses %1$s's settings. This account's own settings are kept for when global settings are off.",mainName)
                :I18n.t("The game restarts with this account's own settings.");
        }else{
            title=I18n.t("Restart to sync location?");
            message=syncLocation
                ?I18n.format("The game restarts and this account uses %1$s's spoofed location. This account's own saved location is kept for when sync location is off.",mainName)
                :I18n.t("The game restarts with this account's own saved location.");
        }
        showChild(activity,children,new AlertDialog.Builder(MapTheme.wrap(activity)).setTitle(title).setMessage(message)
            .setNegativeButton(I18n.t("Cancel"),(d,w)->{if(cancelled!=null)cancelled.run();})
            .setOnCancelListener(d->{if(cancelled!=null)cancelled.run();})
            .setPositiveButton(I18n.t("Restart"),(d,w)->{if(Control.trainerPrivacy()==privacy)AccountProfiles.setGlobalSettings(on,syncLocation,main,saved);}).create());
    }
    private static void confirm(Activity activity,java.util.List<AlertDialog> children,TrainerPrivacyPolicy.State privacy,String id,String display){
        String detail=AccountProfiles.globalLocation()
            ?I18n.t("Movement and automation will stop. The game will restart with this account's saved sign-in at the synced location. Sign in if this account hasn't been saved yet.")
            :I18n.t("Movement and automation will stop. The game will restart with this account's saved sign-in and location. Sign in if this account hasn't been saved yet.");
        showChild(activity,children,new AlertDialog.Builder(MapTheme.wrap(activity)).setTitle(I18n.format("Switch to %1$s?",display))
            .setMessage(detail)
            .setNegativeButton(I18n.t("Cancel"),null).setPositiveButton(I18n.t("Switch"),(d,w)->{if(Control.trainerPrivacy()==privacy)AccountProfiles.switchTo(activity,id);}).create());
    }
}
