package dev.pgs;

import android.app.Activity;
import android.app.DownloadManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.Settings;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * In-app updates from the project's GitHub releases. A newer release shows one row at the top of the
 * settings home; tapping it downloads this build's release file and checks it against the release's
 * SHA256SUMS.txt before anything is installed.
 *
 * Each build takes its own file. The patched app downloads PGS.apk and hands it to the system
 * installer itself; Android asks the player to confirm unless it allows this app to update itself
 * silently (Android 12+, once an earlier update was installed this way). PGS Root runs inside the
 * official game, which Android does not let install packages, so it has the system download manager
 * fetch PGS-Root.apk, checks it the same way, and leaves the install to the download notification;
 * the player then opens the installer and taps Install as for a first setup. A patched build made
 * before the install permission was packaged updates the same way with PGS.apk.
 */
final class Updater {
    private Updater() {}

    private static final String LATEST = "https://api.github.com/repos/LucianoToscano/PGS/releases/latest";
    private static final String RELEASES = "https://github.com/LucianoToscano/PGS/releases/latest";
    private static final String STATUS_ACTION = "dev.pgs.UPDATE_STATUS";
    private static final String INSTALL_PERMISSION = "android.permission.REQUEST_INSTALL_PACKAGES";

    static final int NONE = 0, AVAILABLE = 1, DOWNLOADING = 2, INSTALLING = 3, FAILED = 4, DOWNLOADED = 5;

    private static final Object LOCK = new Object();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static volatile int state = NONE;
    private static volatile String tag = "", pageUrl = "", apkUrl = "", sumsUrl = "", note = "";
    // The release file this build updates from.
    private static volatile String asset = UpdateRules.assetName(false, BuildVersion.NAME);
    private static volatile long size, received;
    // Whether this build can install the update itself; set by the first check.
    private static volatile boolean installsHere;
    private static final UpdateRules.InstallFallback installFallback = new UpdateRules.InstallFallback();
    private static volatile int installSessionId=-1;
    private static final UpdateRules.CheckSchedule checks = new UpdateRules.CheckSchedule();
    private static final int CHECK_NEVER=0, CHECKING=1, CHECK_CURRENT=2, CHECK_AVAILABLE=3, CHECK_ERROR=4, CHECK_INCOMPLETE=5;
    private static volatile int checkResult = CHECK_NEVER;
    private static long lastCheckTime;
    private static int lastCheckResult = CHECK_NEVER, lastCheckHttp;
    private static String lastCheckTag = "", lastCheckReason = "";
    private static android.content.SharedPreferences preferences;
    private static boolean startupEnabled = true, automaticEnabled = true, startupPending;
    private static boolean busy, receiverRegistered;
    private static volatile Runnable listener;

    /** Called on the main thread whenever the row's text should change. */
    static void listen(Runnable onChange) { listener = onChange; }

    static boolean visible() { return state != NONE; }

    static String title() {
        switch (state) {
            case DOWNLOADING: return I18n.format("Downloading %1$s", tag);
            case INSTALLING: return I18n.format("Installing %1$s", tag);
            case FAILED: return I18n.format("Update %1$s did not install", tag);
            case DOWNLOADED: return I18n.format("Update %1$s downloaded", tag);
            default: return I18n.format("Update available: %1$s", tag);
        }
    }

    static String detail() {
        switch (state) {
            case DOWNLOADING:
                return size > 0 ? I18n.format("%1$s%% of %2$s", Math.min(100, received * 100 / size), UpdateRules.megabytes(size)) : I18n.t("Starting");
            case INSTALLING: return note.isEmpty() ? I18n.t("Waiting for Android to install it") : I18n.t(note);
            case FAILED: return installFallback.useDownloads(tag) ? note + " · " + I18n.t("Tap to download") + " (Downloads)" : I18n.format("%1$s · tap to try again", note);
            case DOWNLOADED:
                // Downloads lists the file under its download title, "PGS <tag>".
                return PgAssets.rooted() ? I18n.format("Tap to open PGS %1$s in Downloads: update the installer, open it, tap Install Module, then reboot", tag)
                    : I18n.format("Tap to open PGS %1$s in Downloads and install it", tag);
            default:
                String megabytes = UpdateRules.megabytes(size);
                String what = PgAssets.rooted() ? I18n.t("Tap to download the Root installer") : installsHere && !installFallback.useDownloads(tag) ? I18n.t("Tap to download and install") : I18n.t("Tap to download");
                return megabytes.isEmpty() ? what : what + " (" + megabytes + ")";
        }
    }

    private static void changed() {
        Runnable target = listener;
        if (target != null) main.post(target);
    }

    private static void fail(String reason) {
        note = reason; state = FAILED;
        Control.event("update", "failed: " + reason);
        changed();
    }

    private static boolean updateActive() {
        return state == DOWNLOADING || state == INSTALLING || state == DOWNLOADED;
    }

    private static void initialize(Context context) {
        // Called under LOCK. Store only updater metadata, separate from game settings.
        if (preferences != null) return;
        preferences = context.getApplicationContext().getSharedPreferences("pgs_update_preferences", Context.MODE_PRIVATE);
        startupEnabled = preferences.getBoolean("startup", true);
        automaticEnabled = preferences.getBoolean("automatic", true);
        startupPending = startupEnabled;
        lastCheckTime = preferences.getLong("last_time", 0);
        lastCheckResult = preferences.getInt("last_result", CHECK_NEVER);
        lastCheckTag = preferences.getString("last_tag", "");
        lastCheckReason = preferences.getString("last_reason", "");
        lastCheckHttp = preferences.getInt("last_http", 0);
        long wall = System.currentTimeMillis(), now = android.os.SystemClock.elapsedRealtime();
        long autoDelay = lastCheckTime == 0 ? UpdateRules.CHECK_MS :
            UpdateRules.remaining(lastCheckTime, preferences.getLong("auto_delay", UpdateRules.CHECK_MS), wall);
        long serverDelay = UpdateRules.remaining(lastCheckTime, preferences.getLong("server_delay", 0), wall);
        checks.restore(now, autoDelay, serverDelay);
        // Never display an available download from an old session until its assets are checked again.
        if (BuildVersion.NAME.equals(preferences.getString("checked_build", "")) && lastCheckResult != CHECK_AVAILABLE)
            checkResult = lastCheckResult;
    }

    static boolean startupEnabled(Context context) {
        synchronized (LOCK) { initialize(context); return startupEnabled; }
    }

    static boolean automaticEnabled(Context context) {
        synchronized (LOCK) { initialize(context); return automaticEnabled; }
    }

    static void setStartupEnabled(Context context, boolean enabled) {
        synchronized (LOCK) {
            initialize(context);
            startupEnabled = enabled;
            if (!enabled) startupPending = false;
            preferences.edit().putBoolean("startup", enabled).apply();
        }
        changed();
    }

    static void setAutomaticEnabled(Context context, boolean enabled) {
        synchronized (LOCK) {
            initialize(context);
            automaticEnabled = enabled;
            preferences.edit().putBoolean("automatic", enabled).apply();
        }
        changed();
    }

    static boolean canCheckNow() {
        synchronized (LOCK) {
            return !busy && !updateActive() && checks.manualWait(android.os.SystemClock.elapsedRealtime()) == 0;
        }
    }

    private static boolean retryPending() {
        return lastCheckResult == CHECK_ERROR || lastCheckResult == CHECK_INCOMPLETE;
    }

    private static String dateTime(long millis) {
        return java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,
            java.text.DateFormat.MEDIUM, Locale.forLanguageTag(I18n.language())).format(new java.util.Date(millis));
    }

    private static String outcomeText(int result, String found, String reason, int http) {
        switch (result) {
            case CHECKING: return I18n.t("Checking for updates…");
            case CHECK_CURRENT: return I18n.t("You have the latest version.");
            case CHECK_AVAILABLE: return I18n.format("Update available: %1$s", found);
            case CHECK_ERROR:
                if (http > 0) return I18n.format("Update check failed (HTTP %1$d).", http);
                return I18n.t(reason.isEmpty() ? "Could not check for updates. Check your connection and try again." : reason);
            case CHECK_INCOMPLETE: return I18n.t("Release files are not ready yet.");
            default: return I18n.t("Not checked yet");
        }
    }

    /** The collapsed header shows only the current sanitized outcome. */
    static String checkSummary(Context context) {
        synchronized (LOCK) {
            initialize(context);
            return outcomeText(checkResult, lastCheckTag, lastCheckReason, lastCheckHttp);
        }
    }

    /** Display sanitized status, never raw provider responses or paths. */
    static String checkDetail(Context context) {
        synchronized (LOCK) {
            initialize(context);
            String detail = outcomeText(checkResult, lastCheckTag, lastCheckReason, lastCheckHttp);
            if (lastCheckTime > 0) {
                detail += "\n" + I18n.format("Last check: %1$s", dateTime(lastCheckTime));
                // The current outcome is already shown above; preserve the previous one only when different.
                if (checkResult != lastCheckResult)
                    detail += "\n" + I18n.format("Last result: %1$s", outcomeText(lastCheckResult, lastCheckTag, lastCheckReason, lastCheckHttp));
            }
            long now = android.os.SystemClock.elapsedRealtime(), wait = checks.manualWait(now);
            if (updateActive()) detail += "\n" + I18n.t("Finish the current update before checking again.");
            else if (wait > 0 && checkResult != CHECKING)
                detail += "\n" + I18n.format("Check available in %1$d s", wait / 1000L + (wait % 1000L == 0 ? 0 : 1));
            if (!automaticEnabled && !startupPending) detail += "\n" + I18n.t("Automatic checks are disabled.");
            else if (checkResult != CHECKING && !updateActive()) {
                long remaining = checks.automaticWait(now, startupPending, retryPending());
                long wall = System.currentTimeMillis();
                detail += "\n" + I18n.format("Next check (estimated): %1$s",
                    dateTime(wall + Math.min(remaining, Long.MAX_VALUE - wall)));
            }
            return detail;
        }
    }

    /** One foreground scheduling entry point, called by Pad. */
    static void check(Context context) { requestCheck(context, false); }
    /** Manual checks never install anything and cannot bypass server limits or another operation. */
    static void checkNow(Context context) { requestCheck(context, true); }

    private static void requestCheck(Context context, boolean manual) {
        final Context app = context.getApplicationContext();
        synchronized (LOCK) {
            initialize(app);
            if (!manual && !startupPending && !automaticEnabled) return;
            long now = android.os.SystemClock.elapsedRealtime();
            if (busy || updateActive()) return;
            if (!(manual ? checks.begin(now, true) : checks.beginAutomatic(now, startupPending, retryPending()))) return;
            startupPending = false;
            busy = true;
            checkResult = CHECKING;
        }
        changed();
        new Thread(() -> {
            boolean success = false;
            int outcome = CHECK_ERROR;
            long serverDelay = 0;
            String found = "", reason = "";
            int failureHttp = 0;
            try {
                installsHere = !PgAssets.rooted() && declaresInstallPermission(app);
                HttpURLConnection http = open(LATEST);
                JSONObject release;
                try {
                    int status = http.getResponseCode();
                    serverDelay = UpdateRules.serverDelayMillis(http.getHeaderField("Retry-After"),
                        http.getHeaderField("X-RateLimit-Remaining"), http.getHeaderField("X-RateLimit-Reset"),
                        System.currentTimeMillis());
                    if (status != 200) {
                        failureHttp = status;
                        if (status == 403 || status == 429) serverDelay = Math.max(serverDelay, UpdateRules.RETRY_MS);
                        throw new IOException("HTTP " + status);
                    }
                    release = new JSONObject(new String(readBody(http, 512 * 1024), "UTF-8"));
                } finally { http.disconnect(); }
                String latest = release.optString("tag_name", "");
                if (UpdateRules.parse(latest) == null || UpdateRules.parse(BuildVersion.NAME) == null)
                    throw new IOException("Invalid release version");
                if (release.optBoolean("draft") || release.optBoolean("prerelease")) {
                    outcome = CHECK_INCOMPLETE; return;
                }
                if (!UpdateRules.newer(latest, BuildVersion.NAME)) {
                    if (state == AVAILABLE || state == FAILED) state = NONE;
                    outcome = CHECK_CURRENT; success = true; return;
                }
                String wanted = UpdateRules.assetName(PgAssets.rooted(), latest), apk = "", sums = ""; long bytes = 0;
                JSONArray assets = release.optJSONArray("assets");
                for (int i = 0; assets != null && i < assets.length(); i++) {
                    JSONObject entry = assets.optJSONObject(i);
                    if (entry == null) continue;
                    String name = entry.optString("name", ""), url = entry.optString("browser_download_url", "");
                    if (!UpdateRules.trustedUrl(url)) continue;
                    if (name.equals(wanted)) { apk = url; bytes = entry.optLong("size", 0); }
                    else if (name.equals("SHA256SUMS.txt")) sums = url;
                }
                String page = release.optString("html_url", "");
                if (!page.startsWith("https://github.com/LucianoToscano/PGS/")) page = RELEASES;
                // Don't offer a partial release without its checksum list and valid APK size.
                if (apk.isEmpty() || sums.isEmpty() || !UpdateRules.sizeAllowed(bytes)) {
                    outcome = CHECK_INCOMPLETE; return;
                }
                tag = latest; pageUrl = page; apkUrl = apk; sumsUrl = sums; size = bytes; note = ""; asset = wanted;
                if (state == NONE || state == AVAILABLE || state == FAILED) state = AVAILABLE;
                Control.event("update", "available " + latest + " installed=" + BuildVersion.NAME + " file=" + wanted + " inApp=" + installsHere);
                found = latest; outcome = CHECK_AVAILABLE; success = true;
            } catch (Exception e) {
                if (e instanceof java.net.SocketTimeoutException) reason = "Update check timed out.";
                else if (e instanceof org.json.JSONException || "Invalid release version".equals(e.getMessage()))
                    reason = "Invalid update server response.";
                else if (e instanceof javax.net.ssl.SSLException) reason = "Secure connection failed.";
                else if (e instanceof IOException) reason = "Could not check for updates. Check your connection and try again.";
                else reason = "Unexpected update check error.";
                Control.event("update", "check failed: " + e.getClass().getSimpleName());
            } finally {
                synchronized (LOCK) {
                    try {
                        lastCheckTime = System.currentTimeMillis();
                        lastCheckTag = found;
                        lastCheckReason = reason;
                        lastCheckHttp = failureHttp;
                        lastCheckResult = checkResult = outcome;
                        long now = android.os.SystemClock.elapsedRealtime();
                        checks.finish(now, success, serverDelay);
                        preferences.edit().putLong("last_time", lastCheckTime)
                            .putString("last_tag", found).putString("last_reason", reason)
                            .putInt("last_result", outcome).putInt("last_http", failureHttp)
                            .putString("checked_build", BuildVersion.NAME)
                            .putLong("auto_delay", checks.autoWait(now))
                            .putLong("server_delay", checks.manualWait(now)).apply();
                    } finally { busy = false; }
                }
                changed();
            }
        }, "pgs-update-check").start();
    }

    private static boolean declaresInstallPermission(Context app) {
        try {
            PackageInfo info = app.getPackageManager().getPackageInfo(app.getPackageName(), PackageManager.GET_PERMISSIONS);
            if (info.requestedPermissions != null)
                for (String permission : info.requestedPermissions) if (INSTALL_PERMISSION.equals(permission)) return true;
        } catch (Exception ignored) {}
        return false;
    }

    /** The row was tapped. */
    static void tap(Activity activity) {
        int now = state;
        if (now == NONE || now == DOWNLOADING || now == INSTALLING) return;
        if (now == DOWNLOADED) {
            try { activity.startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Exception unavailable) { Toast.makeText(activity, I18n.format("Open your Downloads to install %1$s", asset), Toast.LENGTH_LONG).show(); }
            return;
        }
        // Android only lets an app install packages after the player allows it once in system settings.
        final boolean inApp = installsHere && !installFallback.useDownloads(tag);
        if (inApp && !activity.getPackageManager().canRequestPackageInstalls()) {
            try {
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + activity.getPackageName())));
                Toast.makeText(activity, I18n.t("Allow installs from this app, then tap the update again"), Toast.LENGTH_LONG).show();
            } catch (Exception unavailable) { openPage(activity); }
            return;
        }
        final Context app = activity.getApplicationContext();
        synchronized (LOCK) {
            if (busy) return;
            busy = true;
        }
        received = 0; note = ""; state = DOWNLOADING; changed();
        new Thread(() -> {
            try { if (inApp) downloadAndInstall(app); else downloadWithSystem(app); }
            catch (Exception e) { fail(e.getMessage() == null || e.getMessage().isEmpty() ? "Download failed" : e.getMessage()); }
            finally { synchronized (LOCK) { busy = false; } }
        }, "pgs-update").start();
    }

    /** Open the notes for this installed build, not the update offered to it. */
    static void openInstalledRelease(Activity activity) {
        openExternalPage(activity, UpdateRules.installedReleaseUrl(BuildVersion.NAME));
    }

    private static void openPage(Activity activity) {
        openExternalPage(activity, pageUrl.isEmpty() ? RELEASES : pageUrl);
    }

    private static void openExternalPage(Activity activity, String url) {
        try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (Exception unavailable) { Toast.makeText(activity, I18n.t("No app available to open the download page"), Toast.LENGTH_SHORT).show(); }
    }

    private static String expectedChecksum(String sums) throws Exception {
        String wanted = sums.isEmpty() ? null : UpdateRules.checksum(new String(read(sums, 64 * 1024), "UTF-8"), asset);
        if (wanted == null) throw new IOException("This release has no checksum to verify against");
        return wanted;
    }

    private static String hex(MessageDigest digest) {
        StringBuilder text = new StringBuilder();
        for (byte b : digest.digest()) text.append(String.format(Locale.US, "%02x", b));
        return text.toString();
    }

    /** The patched app: download into the app's cache, verify, then install through the system installer. */
    private static void downloadAndInstall(Context app) throws Exception {
        String url = apkUrl, sums = sumsUrl, version = tag; long expected = size;
        if (!UpdateRules.trustedUrl(url)) throw new IOException("Unexpected download address");
        if (!UpdateRules.sizeAllowed(expected)) throw new IOException("Unexpected download size");
        // The checksum list is small; without it the download is not trusted.
        String wanted = expectedChecksum(sums);
        File folder = new File(app.getCacheDir(), "pgs-update");
        File[] old = folder.listFiles();
        if (old != null) for (File file : old) file.delete();
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("No room to save the update");
        if (folder.getUsableSpace() < expected + UpdateRules.SPARE_BYTES)
            throw new IOException("Not enough free space (" + UpdateRules.megabytes(expected + UpdateRules.SPARE_BYTES) + " needed)");
        File file = new File(folder, "update.apk");
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        HttpURLConnection http = open(url);
        try {
            if (http.getResponseCode() != 200) throw new IOException("Download failed (HTTP " + http.getResponseCode() + ")");
            long total = 0, shown = 0;
            try (InputStream in = http.getInputStream(); OutputStream out = new FileOutputStream(file)) {
                byte[] buffer = new byte[64 * 1024]; int count;
                while ((count = in.read(buffer)) != -1) {
                    total += count;
                    if (total > expected) throw new IOException("Download is larger than the release says");
                    out.write(buffer, 0, count); digest.update(buffer, 0, count);
                    received = total;
                    if (total - shown >= expected / 100 + 1) { shown = total; changed(); }
                }
            }
            if (total != expected) throw new IOException("Download was cut short");
        } finally { http.disconnect(); }
        if (!hex(digest).equals(wanted)) { file.delete(); throw new IOException("Download did not match the release checksum"); }
        Control.event("update", "downloaded " + version + " bytes=" + expected + " checksum ok");
        state = INSTALLING; note = ""; changed();
        install(app, file);
    }

    /**
     * For builds that cannot install packages: the system download manager saves the file to Downloads,
     * the bytes are checked against the release checksum, and its notification opens the installer.
     */
    private static void downloadWithSystem(Context app) throws Exception {
        String url = apkUrl, sums = sumsUrl, version = tag, name = asset; long expected = size;
        if (!UpdateRules.trustedUrl(url)) throw new IOException("Unexpected download address");
        if (!UpdateRules.sizeAllowed(expected)) throw new IOException("Unexpected download size");
        String wanted = expectedChecksum(sums);
        DownloadManager manager = (DownloadManager) app.getSystemService(Context.DOWNLOAD_SERVICE);
        if (manager == null) throw new IOException("Downloads are not available on this device");
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url))
            .setTitle("PGS " + version).setDescription(name)
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
        long id = manager.enqueue(request);
        boolean kept = false;
        try {
            long deadline = System.currentTimeMillis() + 30 * 60_000L;
            while (true) {
                int status = -1, reason = 0; long soFar = 0;
                try (Cursor row = manager.query(new DownloadManager.Query().setFilterById(id))) {
                    if (row != null && row.moveToFirst()) {
                        status = row.getInt(row.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                        reason = row.getInt(row.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                        soFar = row.getLong(row.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                    }
                }
                if (status == -1) throw new IOException("Download was cancelled");
                if (status == DownloadManager.STATUS_FAILED) throw new IOException("Download failed (" + reason + ")");
                if (status == DownloadManager.STATUS_SUCCESSFUL) break;
                if (soFar != received) { received = soFar; changed(); }
                if (System.currentTimeMillis() > deadline) throw new IOException("Download took too long");
                Thread.sleep(1000);
            }
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long total = 0;
            try (ParcelFileDescriptor saved = manager.openDownloadedFile(id); InputStream in = new FileInputStream(saved.getFileDescriptor())) {
                byte[] buffer = new byte[64 * 1024]; int count;
                while ((count = in.read(buffer)) != -1) { total += count; digest.update(buffer, 0, count); }
            }
            if (total != expected || !hex(digest).equals(wanted)) throw new IOException("Download did not match the release checksum");
            kept = true;
            Control.event("update", "downloaded " + version + " " + name + " bytes=" + expected + " checksum ok (system download)");
            state = DOWNLOADED; note = ""; changed();
        } finally {
            // A failed or mismatching download is removed, with its notification, so it cannot be installed.
            if (!kept) manager.remove(id);
        }
    }

    private static void install(Context app, File file) throws Exception {
        PackageInstaller installer = app.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(app.getPackageName());
        params.setSize(file.length());
        // Android 12+: no confirmation when this app is updating itself and installed its current version.
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        registerReceiver(app);
        int id = installer.createSession(params);
        installFallback.begin();
        installSessionId=id;
        PackageInstaller.Session session;
        try { session=installer.openSession(id); } catch (Exception error) { installSessionId=-1;try{installer.abandonSession(id);}catch(RuntimeException ignored){}throw error; }
        try {
            try (InputStream in = new FileInputStream(file); OutputStream out = session.openWrite("pgs", 0, file.length())) {
                byte[] buffer = new byte[64 * 1024]; int count;
                while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                session.fsync(out);
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent result = PendingIntent.getBroadcast(app, id, new Intent(STATUS_ACTION).setPackage(app.getPackageName()), flags);
            session.commit(result.getIntentSender());
        } catch (Exception e) {
            installSessionId=-1;
            session.abandon();
            throw e;
        } finally {
            session.close();
        }
    }

    private static void registerReceiver(Context app) {
        synchronized (LOCK) {
            if (receiverRegistered) return;
            receiverRegistered = true;
        }
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                int sessionId=intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID,-1);
                if(state!=INSTALLING||installSessionId<0||sessionId!=installSessionId)return;
                int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                Control.event("update", "install status=" + status);
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                    note = "Confirm the update in the Android prompt"; changed();
                    try {
                        if(confirm==null)throw new IllegalStateException("Missing install prompt");
                        context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));installFallback.prompt();
                    } catch (Exception e) { installFallback.fail(tag,true);installSessionId=-1;fail("Android could not show the install prompt"); }
                    return;
                }
                // A successful update replaces this process, so success is rarely seen here.
                installSessionId=-1;
                if (status == PackageInstaller.STATUS_SUCCESS) { installFallback.clear(); state = NONE; changed(); return; }
                installFallback.fail(tag,status==PackageInstaller.STATUS_FAILURE_ABORTED||status==PackageInstaller.STATUS_FAILURE_BLOCKED);
                String reason = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                fail(status == PackageInstaller.STATUS_FAILURE_ABORTED ? "Install cancelled"
                    : status == PackageInstaller.STATUS_FAILURE_STORAGE ? "Not enough free space to install"
                    : status == PackageInstaller.STATUS_FAILURE_CONFLICT || status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE
                        ? "Android refused the update (" + (reason == null ? "incompatible" : reason) + ")"
                    : "Android could not install it" + (reason == null || reason.isEmpty() ? "" : " (" + reason + ")"));
            }
        };
        IntentFilter filter = new IntentFilter(STATUS_ACTION);
        // Only this app sends the status; Android 13+ wants that said when registering.
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else app.registerReceiver(receiver, filter);
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection http = (HttpURLConnection) new URL(url).openConnection();
        http.setConnectTimeout(15_000); http.setReadTimeout(30_000);
        http.setInstanceFollowRedirects(true);
        http.setRequestProperty("User-Agent", "PGS-Updater");
        http.setRequestProperty("Accept", url.startsWith("https://api.github.com/") ? "application/vnd.github+json" : "*/*");
        return http;
    }

    private static byte[] read(String url, int limit) throws IOException {
        HttpURLConnection http = open(url);
        try {
            if (http.getResponseCode() != 200) throw new IOException("HTTP " + http.getResponseCode());
            return readBody(http, limit);
        } finally { http.disconnect(); }
    }

    private static byte[] readBody(HttpURLConnection http, int limit) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = http.getInputStream()) {
            byte[] buffer = new byte[16 * 1024]; int count;
            while ((count = in.read(buffer)) != -1) {
                if (bytes.size() + count > limit) throw new IOException("Response too large");
                if (count == 0) {
                    int one = in.read();
                    if (one == -1) break;
                    if (bytes.size() == limit) throw new IOException("Response too large");
                    bytes.write(one);
                } else bytes.write(buffer, 0, count);
            }
        }
        return bytes.toByteArray();
    }
}
