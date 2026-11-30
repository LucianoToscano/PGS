package dev.pgs;

import android.app.Activity;
import android.util.Log;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Branch-only diagnostic for task 493. Observes location requests; never decides or grants them. */
public final class PermissionRequestTrace {
    private static final String TAG = "PGS-PermTrace";
    private static boolean attempted, installed;
    private static Handler retained;
    private PermissionRequestTrace() {}

    static synchronized boolean install() throws ReflectiveOperationException {
        if (attempted) return installed;
        attempted = true;
        if (!NativeJavaHooks.ready()) return false;
        Method target = Activity.class.getMethod("requestPermissions", String[].class, int.class);
        if (target.getReturnType() != void.class || Modifier.isStatic(target.getModifiers())) return false;
        Handler handler = new Handler();
        Method callback = Handler.class.getMethod("invoke", Object[].class);
        synchronized (handler) {
            handler.backup = NativeJavaHooks.hook(target, handler, callback);
            if (handler.backup == null) return false;
            handler.backup.setAccessible(true);
            retained = handler;
        }
        installed = true;
        return true;
    }

    private static boolean location(String name) {
        return "android.permission.ACCESS_FINE_LOCATION".equals(name)
            || "android.permission.ACCESS_COARSE_LOCATION".equals(name)
            || "android.permission.ACCESS_BACKGROUND_LOCATION".equals(name);
    }

    private static String safe(String value) {
        return value != null && value.length() <= 160 && value.matches("[A-Za-z0-9_.$<>]+") ? value : "?";
    }

    static String describe(String[] permissions, int code, String activity, StackTraceElement[] stack) {
        if (permissions == null) return null;
        StringBuilder names = new StringBuilder();
        int other = 0;
        for (String permission : permissions) {
            if (location(permission)) {
                if (names.length() > 0) names.append(',');
                names.append(permission);
            } else other++;
        }
        if (names.length() == 0) return null;
        StringBuilder message = new StringBuilder("request code=").append(code)
            .append(" activity=").append(safe(activity)).append(" location=").append(names)
            .append(" otherCount=").append(other).append(" stack=");
        int count = 0;
        for (StackTraceElement frame : stack) {
            String cls = frame.getClassName();
            if (cls.equals(Thread.class.getName()) || cls.startsWith(PermissionRequestTrace.class.getName())) continue;
            if (count++ == 12) break;
            message.append(safe(cls)).append('.').append(safe(frame.getMethodName()));
            if (frame.isNativeMethod()) message.append("[native]");
            message.append(';');
        }
        return message.toString();
    }

    public static final class Handler {
        private Method backup;
        public Object invoke(Object[] args) throws Throwable {
            Method original;
            synchronized (this) { original = backup; }
            if (original == null) throw new IllegalStateException("Permission trace backup not published");
            // Diagnostics must not mutate the array, replace the receiver, suppress a
            // request, synthesize a callback, or intercept the original exception.
            try {
                String detail = describe((String[]) args[1], ((Integer) args[2]).intValue(),
                    args[0].getClass().getName(), Thread.currentThread().getStackTrace());
                if (detail != null) Log.i(TAG, detail);
            } catch (Throwable ignored) { /* Observability must not change the request. */ }
            try { return original.invoke(args[0], args[1], args[2]); }
            catch (InvocationTargetException error) { throw error.getCause(); }
        }
    }
}
