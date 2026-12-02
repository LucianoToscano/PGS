# Port v0.3.11: UI and preferences

Draft; not compiled.

- pgs/src/dev/pgs/MotionEngine.java: 1/1
- pgs/src/dev/pgs/Pad.java: 0/1 — @@ -371,7 +371,7 @@ private void refresh() {
- pgs/src/dev/pgs/QuickMenu.java: 2/4 — @@ -37,17 +37,20 @@ public interface Listener {; @@ -65,21 +68,30 @@ public QuickMenu(Activity activity, ViewGroup parent, View anchor, Listener list
- pgs/src/dev/pgs/SettingsBackupRules.java: 1/3 — @@ -5,14 +5,24 @@; @@ -46,7 +58,7 @@ public static void validate(JSONObject root)throws JSONException{
- pgs/src/dev/pgs/SettingsPanel.java: 3/4 — @@ -845,13 +849,35 @@ private void buildDisplayPage() {
- pgs/src/dev/pgs/SettingsSearch.java: 1/1
- pgs/src/dev/pgs/SmartCatchPreferences.java: 5/5
- pgs/src/dev/pgs/SmartCatchSettings.java: 1/3 — @@ -89,8 +91,10 @@ public static Runnable populate(Activity activity,LinearLayout body){; @@ -107,8 +111,11 @@ public static Runnable populate(Activity activity,LinearLayout body){
- pgs/src/dev/pgs/Updater.java: 0/1 — @@ -98,7 +98,7 @@ static String detail() {
- pgs/src/dev/pgs/WorldMapDialog.java: 10/11 — @@ -234,13 +258,21 @@ private static final class RouteUi {
