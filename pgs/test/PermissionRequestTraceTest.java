package dev.pgs;
import android.app.Activity;
import android.util.Log;

public final class PermissionRequestTraceTest {
    static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Throwable {
        check(PermissionRequestTrace.install()); check(PermissionRequestTrace.install());
        check(NativeJavaHooks.installs == 1);
        Activity activity = new Activity();
        String fine = "android.permission.ACCESS_FINE_LOCATION";
        String coarse = "android.permission.ACCESS_COARSE_LOCATION";
        String background = "android.permission.ACCESS_BACKGROUND_LOCATION";
        String[] mixed = {fine, coarse, "private-fixture-token"};
        check(NativeJavaHooks.handler.invoke(new Object[]{activity, mixed, 1001}) == null);
        check(activity.calls == 1 && activity.received == mixed && activity.code == 1001);
        check(Log.count == 1 && Log.last.contains(fine) && Log.last.contains(coarse));
        check(Log.last.contains("code=1001") && Log.last.contains("otherCount=1") && !Log.last.contains("private-fixture-token"));
        String[] camera = {"android.permission.CAMERA"};
        NativeJavaHooks.handler.invoke(new Object[]{activity, camera, 7301});
        check(activity.calls == 2 && activity.received == camera && activity.code == 7301 && Log.count == 1);
        NativeJavaHooks.handler.invoke(new Object[]{activity, null, 3});
        check(activity.calls == 3 && activity.received == null && Log.count == 1);
        String[] bg = {background};
        Log.fail = true;
        NativeJavaHooks.handler.invoke(new Object[]{activity, bg, 77});
        check(activity.calls == 4 && activity.received == bg && activity.code == 77);
        Log.fail = false;
        RuntimeException original = new IllegalArgumentException("original");
        activity.failure = original;
        try { NativeJavaHooks.handler.invoke(new Object[]{activity, bg, 78}); throw new AssertionError(); }
        catch (RuntimeException expected) { check(expected == original); }
        check(activity.calls == 5 && Log.count == 2 && Log.last.contains(background));
        System.out.println("PASS permission trace: original call/array/code/exception, mixed/nonlocation/null, logger failure, install once");
    }
}
