import dev.pgs.AccountProfileStore;
import dev.pgs.AccountProfileStore.Profile;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * Drives the dependency-free {@link AccountProfileStore} against temp directories. No Android types,
 * no device, no network, and no captured account data: identities are synthetic strings and only
 * their SHA-256 ever reaches disk. Each scenario uses its own base directory so a "restart" is just a
 * fresh {@code new AccountProfileStore(base)} over the same files.
 */
public final class AccountProfileStoreTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static String canon(File f) throws IOException {
        return f.getCanonicalPath();
    }

    public static void main(String[] args) throws Exception {
        File root = new File(args[0]);

        legacyDefaultPreserved(new File(root, "legacy"));
        identityLifecycle(new File(root, "lifecycle"));
        perProfileSeparation(new File(root, "separation"));
        corruptionFailsClosed(new File(root, "corrupt"));
        oversizeRejected(new File(root, "oversize"));
        invalidInputsRejected(new File(root, "invalid"));
        malformedPropertiesRejected(new File(root, "bad-properties"));
        foreignIndexRejected(new File(root, "foreign-index"));
        globalSettings(new File(root, "global"));
        appearanceCopy(new File(root, "appearance"));

        System.out.println("PASS: AccountProfileStore legacy/identity/separation/restart/corruption/validation");
    }

    private static void appearanceCopy(File filesDir) throws Exception {
        filesDir.mkdirs();
        AccountProfileStore store = new AccountProfileStore(filesDir);
        Profile current = store.observeIdentity("synthetic-current", "Current");
        Profile target = store.add("Target");
        java.util.Properties source = new java.util.Properties();
        java.util.Properties destination = new java.util.Properties();
        source.setProperty("darkTheme", "false");
        source.setProperty("uiScalePercent", "75");
        source.setProperty("joystickRadiusDp", "96");
        source.setProperty("quickMenuHidden", "65535");
        source.setProperty("quickMenuOrder", "15,14,13,12,11,10,9,8,7,6,5,4,3,2,1,0");
        source.setProperty("localTimeStyle", "4");
        source.setProperty("cooldownOverlay", "TRUE");
        source.setProperty("token", "source-placeholder");
        source.setProperty("locationSpoofing", "true");
        source.setProperty("autoTransfer", "true");
        source.setProperty("futureUnknownKey", "source-value");
        destination.setProperty("darkTheme", "true");
        destination.setProperty("localTimeStyle", "2");
        destination.setProperty("cooldownOverlay", "false");
        destination.setProperty("joystickVisible", "false");
        destination.setProperty("token", "destination-placeholder");
        destination.setProperty("autoTransfer", "false");
        destination.setProperty("futureUnknownKey", "destination-value");
        java.util.Properties original = new java.util.Properties();
        original.putAll(destination);

        java.util.Properties candidate = store.prepareAppearanceCopy(current.id, target.id, source, destination);
        check("false".equals(candidate.getProperty("darkTheme")), "theme copied");
        check("75".equals(candidate.getProperty("uiScalePercent")), "scale copied");
        check("96".equals(candidate.getProperty("joystickRadiusDp")), "radius copied");
        check("65535".equals(candidate.getProperty("quickMenuHidden")), "visibility mask copied");
        check(source.getProperty("quickMenuOrder").equals(candidate.getProperty("quickMenuOrder")), "valid order copied");
        check("2".equals(candidate.getProperty("localTimeStyle")), "out-of-range style ignored");
        check("false".equals(candidate.getProperty("cooldownOverlay")), "malformed boolean ignored");
        check("false".equals(candidate.getProperty("joystickVisible")), "missing value preserves target");
        check("destination-placeholder".equals(candidate.getProperty("token")), "credentials excluded");
        check("false".equals(candidate.getProperty("autoTransfer")), "automation excluded");
        check(!candidate.containsKey("locationSpoofing"), "location setting excluded");
        check("destination-value".equals(candidate.getProperty("futureUnknownKey")), "unknown settings preserved");
        check(original.equals(destination), "destination snapshot unchanged");
        check(store.selected().id.equals(current.id), "selection unchanged");

        source.setProperty("quickMenuOrder", "0,0");
        source.setProperty("uiScalePercent", "26");
        source.setProperty("joystickRadiusDp", "31");
        candidate = store.prepareAppearanceCopy(current.id, target.id, source, destination);
        check(!candidate.containsKey("quickMenuOrder"), "incomplete duplicate order refused");
        check(!candidate.containsKey("uiScalePercent"), "invalid scale refused");
        check(!candidate.containsKey("joystickRadiusDp"), "invalid radius refused");
        try {
            store.prepareAppearanceCopy(current.id, current.id, source, destination);
            throw new AssertionError("Current target accepted");
        } catch (IllegalStateException expected) { }
        try {
            store.prepareAppearanceCopy(target.id, current.id, source, destination);
            throw new AssertionError("Inactive source accepted");
        } catch (IllegalStateException expected) { }
        store.setGlobalSettings(true, target.id);
        try {
            store.prepareAppearanceCopy(current.id, target.id, source, destination);
            throw new AssertionError("Global settings accepted");
        } catch (IllegalStateException expected) { }
        store.setGlobalSettings(false, current.id);
        store.prepareSwitch(target.id);
        try {
            store.prepareAppearanceCopy(current.id, target.id, source, destination);
            throw new AssertionError("Pending switch accepted");
        } catch (IllegalStateException expected) { }
        check(store.pendingId().equals(target.id), "pending switch unchanged");
    }

    private static void globalSettings(File filesDir) throws Exception {
        filesDir.mkdirs();
        AccountProfileStore store = new AccountProfileStore(filesDir);
        Profile alt = store.add("Alt");
        check(!store.globalSettings() && store.mainId().equals(AccountProfileStore.DEFAULT_ID), "global settings default off, main is the default profile");
        check(store.settingsOwner(alt.id).equals(alt.id), "off: each account owns its settings");
        store.setGlobalSettings(true, alt.id);
        check(store.settingsOwner(AccountProfileStore.DEFAULT_ID).equals(alt.id) && store.settingsOwner(alt.id).equals(alt.id), "on: every account uses the main's settings");
        AccountProfileStore reopened = new AccountProfileStore(filesDir);
        check(reopened.globalSettings() && reopened.mainId().equals(alt.id), "global settings survive a restart");
        boolean rejected = false;
        try { reopened.setGlobalSettings(true, "00000000-0000-0000-0000-000000000000"); } catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected && reopened.mainId().equals(alt.id), "an unknown main is refused and nothing changes");
        // Deleting the main hands its role to the current account; global settings stay on.
        reopened.remove(alt.id);
        check(reopened.globalSettings() && reopened.mainId().equals(AccountProfileStore.DEFAULT_ID), "the current account becomes main when the main is deleted");
        reopened.setGlobalSettings(false, AccountProfileStore.DEFAULT_ID);
        check(!new AccountProfileStore(filesDir).globalSettings(), "turning it off persists");
        // An index written before these keys existed loads with global settings off.
        File index = new File(new File(filesDir, "pgs-accounts-v1"), "index.properties");
        String text = new String(Files.readAllBytes(index.toPath()), StandardCharsets.ISO_8859_1).replaceAll("(?m)^(globalSettings|main)=.*\\R", "");
        Files.write(index.toPath(), text.getBytes(StandardCharsets.ISO_8859_1));
        AccountProfileStore legacy = new AccountProfileStore(filesDir);
        check(!legacy.globalSettings() && legacy.mainId().equals(AccountProfileStore.DEFAULT_ID), "older index: off, default main");
    }

    private static void legacyDefaultPreserved(File filesDir) throws Exception {
        filesDir.mkdirs();
        // A legacy file already lives directly in filesDir; it must stay reachable in place.
        File legacy = new File(filesDir, "pgs-settings.json");
        Files.write(legacy.toPath(), "{}".getBytes(StandardCharsets.UTF_8));

        AccountProfileStore store = new AccountProfileStore(filesDir);
        check(store.list().size() == 1, "A fresh store has exactly the default profile");
        Profile def = store.selected();
        check(AccountProfileStore.DEFAULT_ID.equals(def.id), "Default is selected at startup");
        check(!def.bound(), "Default starts unbound");

        check(canon(store.dataFile(def.id, "pgs-settings.json")).equals(canon(legacy)),
                "Default data files resolve in place in filesDir");
        check(store.preferenceName(def.id, "settings").equals("settings"),
                "Default keeps the unsuffixed legacy preference name");
    }

    private static void identityLifecycle(File filesDir) throws Exception {
        filesDir.mkdirs();
        AccountProfileStore s1 = new AccountProfileStore(filesDir);

        // First login binds the unbound default to identity A; selected does not move.
        Profile boundA = s1.observeIdentity("G-AAA-0001", "Ash");
        check(AccountProfileStore.DEFAULT_ID.equals(boundA.id), "First login binds the selected default");
        check(boundA.bound(), "Default is now bound");
        check(s1.selected().id.equals(AccountProfileStore.DEFAULT_ID), "observeIdentity never moves selected");

        // Seeing the same identity again re-uses the existing profile instead of opening a new slot.
        Profile again = s1.observeIdentity("G-AAA-0001", "Ash");
        check(again.id.equals(boundA.id), "Duplicate identity binds the existing profile");
        check(s1.list().size() == 1, "Duplicate identity opens no new slot");
        check(s1.observeIdentity("G-AAA-0001", "Renamed trainer").id.equals(boundA.id),
                "Changing trainer name keeps the same profile");

        // Queue a switch to a freshly added (still unbound) profile B. Selected stays put.
        Profile b = s1.add("Second account");
        check(!b.bound(), "A newly added profile is unbound");
        s1.prepareSwitch(b.id);
        check(s1.selected().id.equals(AccountProfileStore.DEFAULT_ID), "prepareSwitch leaves selected unchanged");
        check(s1.pendingId().equals(b.id), "prepareSwitch records the pending target");

        // Restart: the pending marker must survive a fresh open over the same files.
        AccountProfileStore s2 = new AccountProfileStore(filesDir);
        check(s2.pendingId().equals(b.id), "Pending target survives a restart");
        check(s2.selected().id.equals(AccountProfileStore.DEFAULT_ID), "Selected also survives a restart");
        s2.activatePending();
        check(s2.selected().id.equals(b.id), "activatePending promotes the pending target");
        check(s2.pendingId().isEmpty(), "activatePending clears the pending marker");
        s2.prepareSwitch(boundA.id);
        s2.cancelPending();
        check(new AccountProfileStore(filesDir).pendingId().isEmpty(), "Cancelled switch stays cancelled after restart");
        check(s2.selected().id.equals(b.id), "Cancelling a switch preserves selected profile");

        // Restart into B. The user *intended* B, but actually logs into identity A (the default's).
        // observeIdentity must resolve the ACTUAL profile (default), not the intended one, and must
        // not touch the selected namespace.
        AccountProfileStore s3 = new AccountProfileStore(filesDir);
        check(s3.selected().id.equals(b.id) && !s3.selected().bound(), "Restarted into unbound B");
        Profile actual = s3.observeIdentity("G-AAA-0001", "Ash");
        check(actual.id.equals(boundA.id), "Wrong login resolves the actual profile, not the intended one");
        check(s3.selected().id.equals(b.id), "A mismatched login does not move selected");
        check(!s3.get(b.id).bound(), "A mismatched login does not bind the intended profile");

        // Now a genuine new identity is observed while B (the selected profile) is still unbound:
        // it binds B rather than spawning a slot.
        Profile boundB = s3.observeIdentity("G-BBB-0002", "Gary");
        check(boundB.id.equals(b.id) && boundB.bound(), "A new identity binds the unbound selected profile");
        check(s3.list().size() == 2, "Binding the selected profile opens no new slot");

        // With the selected profile (B) now bound, an unrelated identity must create a NEW profile and
        // must never overwrite B's binding.
        Profile boundC = s3.observeIdentity("G-CCC-0003", "Blue");
        check(!boundC.id.equals(b.id) && !boundC.id.equals(boundA.id), "A third identity creates a new profile");
        check(boundC.bound(), "The new profile is bound");
        check(s3.selected().id.equals(b.id), "Creating a new profile never moves the bound selection");
        check(s3.get(b.id).bound(), "The selected bound profile is never overwritten");
        check(s3.list().size() == 3, "The third identity added exactly one slot");

        // selectVerified requires a bound target and clears pending.
        s3.selectVerified(boundC.id);
        check(s3.selected().id.equals(boundC.id) && s3.pendingId().isEmpty(), "selectVerified selects a bound profile");
        s3.rename(AccountProfileStore.DEFAULT_ID, "Main");
        check(s3.get(AccountProfileStore.DEFAULT_ID).label.equals("Main"), "rename updates the label");
    }

    private static void perProfileSeparation(File filesDir) throws Exception {
        filesDir.mkdirs();
        AccountProfileStore store = new AccountProfileStore(filesDir);
        Profile other = store.add("Alt");

        File defFile = store.dataFile(AccountProfileStore.DEFAULT_ID, "state.json");
        File otherFile = store.dataFile(other.id, "state.json");
        check(!canon(defFile).equals(canon(otherFile)), "Two profiles get separate data files");
        check(canon(defFile).equals(canon(new File(filesDir, "state.json"))), "Default stays in filesDir");
        check(canon(otherFile).startsWith(canon(new File(filesDir, "pgs-accounts-v1"))),
                "Non-default files are scoped under the account store");
        check(otherFile.getParentFile().isDirectory(), "The scoped profile directory is created on demand");

        check(store.preferenceName(AccountProfileStore.DEFAULT_ID, "settings").equals("settings"),
                "Default preference name is unsuffixed");
        check(store.preferenceName(other.id, "settings").equals("settings__" + other.id),
                "Non-default preference name carries the profile suffix");
    }

    private static void corruptionFailsClosed(File filesDir) throws Exception {
        File base = new File(filesDir, "pgs-accounts-v1");
        base.mkdirs();
        File index = new File(base, "index.properties");
        // A valid version line but missing the required selected/ids fields: must fail, not reset.
        Files.write(index.toPath(), "version=1\nprofile.default.label=X\n".getBytes(StandardCharsets.UTF_8));
        try {
            new AccountProfileStore(filesDir);
            throw new AssertionError("A corrupt index was silently accepted");
        } catch (IOException expected) {
            // Expected: corruption surfaces rather than discarding the mapping.
        }
        check(index.isFile(), "A corrupt index is left in place, never reset");
    }

    private static void malformedPropertiesRejected(File filesDir) throws Exception {
        File base = new File(filesDir, "pgs-accounts-v1");
        base.mkdirs();
        File index = new File(base, "index.properties");
        // Build a malformed Unicode escape without Java's source-level Unicode escape processing.
        byte[] malformed = ("version=1\nlabel=" + (char)92 + "u00ZZ\n").getBytes(StandardCharsets.UTF_8);
        Files.write(index.toPath(), malformed);
        try {
            new AccountProfileStore(filesDir);
            throw new AssertionError("Malformed escape accepted");
        } catch (IOException expected) { }
        check(java.util.Arrays.equals(malformed, Files.readAllBytes(index.toPath())), "Malformed index preserved");
        char[] chars = new char[201];
        java.util.Arrays.fill(chars, 'a');
        byte[] oversizedLabel = ("version=1\nselected=default\npending=\nids=default\nprofile.default.label="
            + new String(chars) + "\nprofile.default.hash=\nprofile.default.lastUsed=0\n").getBytes(StandardCharsets.UTF_8);
        Files.write(index.toPath(), oversizedLabel);
        try {
            new AccountProfileStore(filesDir);
            throw new AssertionError("Oversized persisted label accepted");
        } catch (IOException expected) { }
        check(java.util.Arrays.equals(oversizedLabel, Files.readAllBytes(index.toPath())), "Invalid label index preserved");
    }

    private static void foreignIndexRejected(File filesDir) throws Exception {
        File base = new File(filesDir, "pgs-accounts-v1");
        base.mkdirs();
        File index = new File(base, "index.properties");
        check(index.mkdir(), "Directory fixture created");
        try {
            new AccountProfileStore(filesDir);
            throw new AssertionError("Directory index accepted");
        } catch (IOException expected) { }
        check(index.isDirectory(), "Foreign index directory preserved");
        check(index.delete(), "Remove directory fixture");
        File outside = new File(filesDir, "outside.properties");
        boolean linked = false;
        try {
            Files.createSymbolicLink(index.toPath(), outside.toPath().toAbsolutePath());
            linked = true;
        } catch (UnsupportedOperationException | IOException unavailable) {
            System.out.println("SKIP: symbolic link unavailable");
        }
        if (linked) {
            try {
                new AccountProfileStore(filesDir);
                throw new AssertionError("Dangling link bootstrapped as account index");
            } catch (IOException expected) { }
            check(Files.isSymbolicLink(index.toPath()), "Dangling link preserved");
            check(!outside.exists(), "External target not created");
        }
    }

    private static void oversizeRejected(File filesDir) throws Exception {
        File base = new File(filesDir, "pgs-accounts-v1");
        base.mkdirs();
        File index = new File(base, "index.properties");
        byte[] huge = new byte[AccountProfileStore.MAX_INDEX_BYTES + 1];
        java.util.Arrays.fill(huge, (byte) 'a');
        Files.write(index.toPath(), huge);
        try {
            new AccountProfileStore(filesDir);
            throw new AssertionError("An oversize index was accepted");
        } catch (IOException expected) {
            // Expected: the size bound guards against foreign/corrupt files.
        }
    }

    private static void invalidInputsRejected(File filesDir) throws Exception {
        filesDir.mkdirs();
        AccountProfileStore store = new AccountProfileStore(filesDir);

        // Unknown profile id.
        try { store.dataFile("not-a-real-id", "x.json"); throw new AssertionError("Unknown id accepted"); }
        catch (IllegalArgumentException expected) { }

        // Unsafe data file names must be rejected before touching the filesystem.
        for (String bad : new String[]{"../escape", "a/b", "..", ".", "", "name with space", "sub\\win", "tab\tname"}) {
            try { store.dataFile(AccountProfileStore.DEFAULT_ID, bad); throw new AssertionError("Unsafe name accepted: " + bad); }
            catch (IOException expected) { }
        }

        // Unsafe preference scopes are rejected too.
        try { store.preferenceName(AccountProfileStore.DEFAULT_ID, "a/b"); throw new AssertionError("Unsafe scope accepted"); }
        catch (IllegalArgumentException expected) { }

        // Blank labels are rejected.
        try { store.add("   "); throw new AssertionError("Blank label accepted"); }
        catch (IllegalArgumentException expected) { }

        // selectVerified on an unbound profile is refused.
        Profile unbound = store.add("Unbound");
        try { store.selectVerified(unbound.id); throw new AssertionError("Selected an unbound profile"); }
        catch (IllegalStateException expected) { }

        // activatePending with nothing queued is refused.
        try { store.activatePending(); throw new AssertionError("Activated an empty pending"); }
        catch (IllegalStateException expected) { }
    }
}
