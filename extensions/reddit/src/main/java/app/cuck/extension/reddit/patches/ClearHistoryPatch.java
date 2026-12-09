package app.cuck.extension.reddit.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;

import java.io.File;

import app.cuck.extension.reddit.utils.Utils;

/**
 * Clears the history that Reddit keeps on the device:
 * recent searches, recently visited communities and the posts in Profile > History > Recent.
 * <p>
 * Reddit keeps each of these in its Room database, one database file for each account
 * (reddit_db_[username]) and one each for logged out, incognito and lite browsing.
 * Reddit's own "Clear all" and "Clear history" buttons change the same tables.
 */
@SuppressWarnings("unused")
public final class ClearHistoryPatch {

    private static final String DATABASE_PREFIX = "reddit_db_";

    /**
     * Statements that clear the history. A statement for a table that does not exist
     * in an app version is skipped.
     */
    private static final String[] CLEAR_STATEMENTS = {
            // Recent searches of the search screen.
            "DELETE FROM `query`",
            // Recently visited communities of the sidebar.
            "DELETE FROM `recent_subreddits`",
            // Community visit counts and times.
            "DELETE FROM `subreddit_visits`",
            // Posts shown in History > Recent. This is what Reddit's own "Clear history" does.
            "UPDATE `link_mutations` SET `isRead` = 0 WHERE `isRead` = 1",
    };

    private ClearHistoryPatch() {
    }

    /**
     * @return If this patch was included during patching.
     */
    public static boolean isPatchIncluded() {
        return false; // Modified during patching.
    }

    /**
     * Shows a confirmation dialog, then clears the history.
     */
    public static void showClearHistoryDialog(Activity activity) {
        new AlertDialog.Builder(activity)
                .setTitle("Clear history?")
                .setMessage("This clears your recent searches, recently visited communities "
                        + "and the posts in History > Recent on this device, for all accounts.")
                .setPositiveButton("Clear", (dialog, which) -> clearHistoryInBackground(activity))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static void clearHistoryInBackground(Context context) {
        Context appContext = context.getApplicationContext();
        Utils.runInBackground(() -> {
            try {
                final int cleared = clearHistory(appContext);
                Utils.showToast(cleared > 0
                        ? "History cleared"
                        : "No history found to clear");
            } catch (Exception ex) {
                Utils.logError("Could not clear the history", ex);
                Utils.showToast("Could not clear the history");
            }
        });
    }

    /**
     * @return The number of databases that were cleared.
     */
    private static int clearHistory(Context context) {
        File databaseDirectory = context.getDatabasePath(DATABASE_PREFIX).getParentFile();
        if (databaseDirectory == null) return 0;

        File[] databases = databaseDirectory.listFiles((directory, name) ->
                name.startsWith(DATABASE_PREFIX)
                        && !name.endsWith("-wal")
                        && !name.endsWith("-shm")
                        && !name.endsWith("-journal"));
        if (databases == null) return 0;

        int cleared = 0;
        for (File database : databases) {
            if (clearDatabase(database)) {
                cleared++;
            }
        }
        return cleared;
    }

    private static boolean clearDatabase(File file) {
        // Room uses the SQLite library of Android, which handles a second connection
        // to the same file in the same process. Room uses write-ahead logging,
        // which this connection keeps.
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(file.getPath(), null,
                SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING)) {
            boolean clearedAny = false;
            for (String statement : CLEAR_STATEMENTS) {
                try {
                    database.execSQL(statement);
                    clearedAny = true;
                } catch (Exception ex) {
                    // Table does not exist in this database or app version.
                    Utils.logDebug("Skipped '" + statement + "' of " + file.getName() + ": " + ex.getMessage());
                }
            }
            Utils.logDebug("Cleared history of " + file.getName());
            return clearedAny;
        } catch (Exception ex) {
            Utils.logError("Could not open " + file.getName(), ex);
            return false;
        }
    }
}
