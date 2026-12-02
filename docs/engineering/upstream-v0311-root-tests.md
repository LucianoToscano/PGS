# Port v0.3.11: Root and test fixtures

Draft; not compiled or device-tested. Root packaging test has since been added; device verification remains required.

- pgs/root-installer/src/dev/pgs/root/InstallerActivity.java: 2/2
- pgs/root-installer/src/dev/pgs/root/RootModuleState.java: 5/5
- pgs/root-installer/src/dev/pgs/root/RootStatus.java: 3/3
- pgs/root-installer/test/RootToggleTest.java: 1/1
- pgs/rooted.py: 1/1
- pgs/test/AutoWalkTest.java: 1/1
- pgs/test/ControlWildEventTest.java: 1/1
- pgs/test/HotspotsTest.java: 1/1
- pgs/test/LocalTimeClockTest.java: 1/1
- pgs/test/SettingsBackupRulesTest.java: 1/1
- pgs/test/SmartCatchPreferencesTest.java: 2/2
- pgs/test/auto_raid_stubs/dev/pgs/EzDailies.java: 1/1
- pgs/test/test_control_java.py: 2/2
- pgs/test/test_dialog_inputs_java.py: 3/3
- pgs/test/test_hotspots_java.py: 1/1
- pgs/test/test_one_shot_automation_java.py: 1/1

## Reconciliation follow-up

Native fixtures and the Hundo Worker suite passed on earlier revisions. The prior overall run failed only on an obsolete menu-mask assertion; the restart fixture has been amended to test all new bits and persisted ordering. The latest CI result must be read before marking ready.
