package app.cuck.extension.reddit.utils;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Small helpers that do not depend on any other patch bundle,
 * so these patches work with or without the Morphe patches.
 */
public final class Utils {
    private static final String TAG = "CuckPatches";
    private static final String PREFERENCES_NAME = "cuck_patches";

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final ExecutorService BACKGROUND = Executors.newSingleThreadExecutor();

    @SuppressLint("StaticFieldLeak")
    private static volatile Context appContext;

    private Utils() {
    }

    public static void logDebug(String message) {
        Log.d(TAG, message);
    }

    public static void logError(String message, Throwable ex) {
        Log.e(TAG, message, ex);
    }

    /**
     * Remembers the application context of an activity, for code that has no context of its own.
     */
    public static void setContext(Context context) {
        if (appContext == null && context != null) {
            Context application = context.getApplicationContext();
            appContext = application != null ? application : context;
        }
    }

    /**
     * @return The application context, or null if no activity was seen yet and the
     * application cannot be found.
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

    public static SharedPreferences getPreferences() {
        return getContext().getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE);
    }

    /**
     * @return The resource id of a resource the patches added, or 0 if it does not exist.
     */
    @SuppressLint("DiscouragedApi")
    public static int getResourceId(Context context, String type, String name) {
        return context.getResources().getIdentifier(name, type, context.getPackageName());
    }

    public static void runOnMainThread(Runnable runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runnable.run();
        } else {
            MAIN_HANDLER.post(runnable);
        }
    }

    public static void runInBackground(Runnable runnable) {
        BACKGROUND.execute(runnable);
    }

    public static void showToast(String message) {
        runOnMainThread(() -> {
            Context context = getContext();
            if (context != null) {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    /**
     * Restarts the app, so it reads again what the patches changed in its files.
     */
    public static void restartApp(Context context) {
        final String packageName = context.getPackageName();
        Intent launchIntent = context.getPackageManager().getLaunchIntentForPackage(packageName);
        if (launchIntent == null || launchIntent.getComponent() == null) {
            logError("Could not find the launch activity of " + packageName, null);
            showToast("Restart Reddit to finish");
            return;
        }

        Intent restartIntent = Intent.makeRestartActivityTask(launchIntent.getComponent());
        // Required for API 34 and later: an implicit intent must name its package.
        restartIntent.setPackage(packageName);
        context.startActivity(restartIntent);
        System.exit(0);
    }

    /**
     * @return If the activity can show a dialog.
     */
    public static boolean isUsable(Activity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }
}
