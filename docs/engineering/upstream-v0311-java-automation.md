# Port v0.3.11: automation

Draft; not compiled.

- pgs/src/dev/pgs/AutoMax.java: 1/1
- pgs/src/dev/pgs/AutoRaid.java: 1/1
- pgs/src/dev/pgs/AutoRocket.java: 1/1
- pgs/src/dev/pgs/AutoWalkDialog.java: 1/1
- pgs/src/dev/pgs/AutomationPanel.java: 2/2
- pgs/src/dev/pgs/BatchEvolutionSettings.java: 0/1 — @@ -180,7 +180,7 @@ public void afterTextChanged(Editable s){}
- pgs/src/dev/pgs/Control.java: 12/14 — @@ -1215,10 +1221,34 @@ private static void loadState(Application app) {; @@ -1288,13 +1321,15 @@ private static void loadSettings(Application app) {
- pgs/src/dev/pgs/DragReorder.java: 1/1
- pgs/src/dev/pgs/EzDailies.java: 1/1
- pgs/src/dev/pgs/EzDailiesDialog.java: 1/1
- pgs/src/dev/pgs/OneShotAutomation.java: 1/1
- pgs/src/dev/pgs/StampRally.java: 1/1

## Reconciliation follow-up

The Control and BatchEvolutionSettings conflicts were reconciled. A follow-up isolates daily completion history by account (including global-settings mode), rejects overlapping work, waits for terminal gift results, and translates visible controls. No claim of on-device execution; native/controller status strings may still have English diagnostic detail.
