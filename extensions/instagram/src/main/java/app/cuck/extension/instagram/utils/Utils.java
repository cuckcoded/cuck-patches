package app.cuck.extension.instagram.utils;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

/**
 * Small helpers that do not depend on any other patch bundle,
 * so these patches work with or without other Instagram patches.
 */
public final class Utils {
    private static final String TAG = "CuckPatches";
    private static final String PREFERENCES_NAME = "cuck_patches";

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    @SuppressLint("StaticFieldLeak")
    private static volatile Context appContext;

    private Utils() {
    }

    public static void logError(String message, Throwable ex) {
        Log.e(TAG, message, ex);
    }

    /**
     * Remembers the application context of a view or activity, for code that has no context of its own.
     */
    public static void setContext(Context context) {
        if (appContext == null && context != null) {
            Context application = context.getApplicationContext();
            appContext = application != null ? application : context;
        }
    }

    /**
     * @return The application context, or null if none was seen yet and the application cannot be found.
     */
    @SuppressLint("PrivateApi")
    public static Context getContext() {
        Context context = appContext;
        if (context != null) return context;

        try {
            // Public static method of a hidden class that is allowed by the hidden API checks.
            Object application = Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication")
                    .invoke(null);
            if (application instanceof Context found) {
                setContext(found);
            }
        } catch (Exception ex) {
            logError("Could not find the application context", ex);
        }

        return appContext;
    }

    /**
     * @return The preferences of these patches, or null if there is no context yet.
     */
    public static SharedPreferences getPreferences() {
        Context context = getContext();
        return context == null ? null : context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE);
    }

    /**
     * @return The version code of the installed app, or -1 if it cannot be read.
     */
    public static long getAppVersionCode() {
        Context context = getContext();
        if (context == null) return -1;
        try {
            return context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0)
                    .getLongVersionCode();
        } catch (Exception ex) {
            logError("Could not read the app version", ex);
            return -1;
        }
    }

    public static void runOnMainThread(Runnable runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runnable.run();
        } else {
            MAIN_HANDLER.post(runnable);
        }
    }

    public static void showToast(String message) {
        runOnMainThread(() -> {
            Context context = getContext();
            if (context != null) {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
            }
        });
    }
}
