"""Host-only lifecycle test for the OAuth callback activity (no browser or network)."""
from pathlib import Path
import subprocess
import tempfile
import unittest

from test_control_java import java_tools

PROJECT = Path(__file__).resolve().parents[1]

SOURCES = {
    "android/os/Bundle.java": "package android.os; public class Bundle {}",
    "android/net/Uri.java": """
package android.net;
public class Uri {
    public final boolean recognized;
    public Uri(boolean recognized) { this.recognized = recognized; }
}
""",
    "android/content/Intent.java": """
package android.content;
public class Intent {
    public static final int FLAG_ACTIVITY_NEW_TASK = 1;
    public static final int FLAG_ACTIVITY_RESET_TASK_IF_NEEDED = 2;
    private android.net.Uri data;
    public int flags;
    public Intent() {}
    public Intent(android.net.Uri data) { this.data = data; }
    public android.net.Uri getData() { return data; }
    public Intent addFlags(int flags) { this.flags |= flags; return this; }
}
""",
    "android/content/pm/PackageManager.java": """
package android.content.pm;
public class PackageManager {
    public android.content.Intent getLaunchIntentForPackage(String name) {
        return new android.content.Intent();
    }
}
""",
    "android/app/Activity.java": """
package android.app;
import android.content.Intent;
public class Activity {
    private Intent intent;
    public int launches, finishes, launchFlags;
    protected void onCreate(android.os.Bundle state) {}
    protected void onNewIntent(Intent intent) {}
    public Intent getIntent() { return intent; }
    public void setIntent(Intent intent) { this.intent = intent; }
    public String getPackageName() { return "dev.pgs.synthetic"; }
    public android.content.pm.PackageManager getPackageManager() {
        return new android.content.pm.PackageManager();
    }
    public void startActivity(Intent intent) { launches++; launchFlags = intent.flags; }
    public void finish() { finishes++; }
}
""",
    "dev/pgs/GoogleBrowserAuth.java": """
package dev.pgs;
public class GoogleBrowserAuth {
    public static int calls;
    public static boolean handleRedirect(android.net.Uri uri) {
        calls++;
        return uri.recognized;
    }
}
""",
    "dev/pgs/CallbackActivityDriver.java": """
package dev.pgs;
import android.content.Intent;
import android.net.Uri;
public class CallbackActivityDriver {
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
    static void verify(boolean newIntent, Intent intent, boolean expected, int authCalls) {
        GoogleBrowserAuth.calls = 0;
        GoogleAuthActivity activity = new GoogleAuthActivity();
        if (newIntent) {
            activity.onNewIntent(intent);
        } else {
            activity.setIntent(intent);
            activity.onCreate(null);
        }
        check(activity.finishes == 1, "trampoline must finish");
        check(activity.launches == (expected ? 1 : 0), "foreground launch");
        check(GoogleBrowserAuth.calls == authCalls, "redirect dispatch");
        if (expected) {
            check(activity.launchFlags == (Intent.FLAG_ACTIVITY_NEW_TASK |
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED), "launch flags");
        }
    }
    public static void main(String[] args) {
        for (boolean newIntent : new boolean[]{false, true}) {
            verify(newIntent, null, false, 0);
            verify(newIntent, new Intent(), false, 0);
            verify(newIntent, new Intent(new Uri(false)), false, 1);
            verify(newIntent, new Intent(new Uri(true)), true, 1);
        }
    }
}
""",
}


class GoogleAuthCallbackActivityTests(unittest.TestCase):
    def test_foreground_requires_recognized_callback(self):
        javac, java = java_tools()
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            files = []
            for name, source in SOURCES.items():
                target = root / name
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_text(source, encoding="utf-8")
                files.append(str(target))
            files.append(str(PROJECT / "src/dev/pgs/GoogleAuthActivity.java"))
            subprocess.run([str(javac), "-encoding", "UTF-8", "-d", folder, *files],
                           check=True, capture_output=True, timeout=30)
            subprocess.run([str(java), "-cp", folder, "dev.pgs.CallbackActivityDriver"],
                           check=True, capture_output=True, timeout=15)


if __name__ == "__main__":
    unittest.main()
