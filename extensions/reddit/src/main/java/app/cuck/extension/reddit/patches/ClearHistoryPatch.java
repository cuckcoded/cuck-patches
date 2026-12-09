package app.cuck.extension.reddit.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteDatabaseLockedException;

import java.io.File;

import app.cuck.extension.reddit.utils.Utils;

/**
 * Clears the history that Reddit keeps: recent searches, recently visited communities and the posts
 * in Profile > History > Recent.
 * <p>
 * Reddit keeps each of these in its Room database, one database file for each account
 * (reddit_db_[username]) and one each for logged out, incognito and lite browsing.
 * <p>
 * Since 2026 Reddit also keeps the recent searches of an account on its servers, and syncs them through
 * an outbox table. Reddit's own "Clear all" button of the search screen adds a "pending_clear_all" row,
 * which hides the searches made before it and has Reddit delete them on its servers at the next sync.
 * This class adds the same row.
 * <p>
 * Reddit keeps what it read from the database in memory, and does not see changes made by another
 * connection, so Reddit restarts once the history is cleared.
 */
@SuppressWarnings("unused")
public final class ClearHistoryPatch {

    private static final String DATABASE_PREFIX = "reddit_db_";

    /**
     * Statements that clear the history. A statement for a table that does not exist
     * in an app version is skipped.
     */
    private static final String[] CLEAR_STATEMENTS = {
            // Recent searches of the search screen, before Reddit synced them.
            "DELETE FROM `query`",
            // Recent searches waiting to be synced, or synced and kept on the device.
            "DELETE FROM `search_history_outbox`",
            // Searches made, for suggestions.
            "DELETE FROM `search_query_event`",
            // Recently visited communities of the sidebar.
            "DELETE FROM `recent_subreddits`",
            // Community visit counts and times.
            "DELETE FROM `subreddit_visits`",
            // Posts shown in History > Recent. This is what Reddit's own "Clear history" does.
            "UPDATE `link_mutations` SET `isRead` = 0 WHERE `isRead` = 1",
    };

    /**
     * What Reddit's own "Clear all" of the recent searches does. The time is in milliseconds.
     */
    private static final String CLEAR_ALL_SEARCHES_STATEMENT =
            "INSERT OR REPLACE INTO `search_history_clear_all` (`id`, `createdAt`, `clientMutationId`) "
                    + "VALUES ('pending_clear_all', ?, NULL)";

    private static final int LOCKED_RETRIES = 5;
    private static final long LOCKED_RETRY_DELAY_MS = 300;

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
                        + "and the posts in History > Recent, for all accounts on this device. "
                        + "Reddit also deletes your recent searches on its servers at its next sync.\n\n"
                        + "Reddit restarts to finish.")
                .setPositiveButton("Clear", (dialog, which) -> clearHistoryInBackground(activity))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static void clearHistoryInBackground(Activity activity) {
        final Context appContext = activity.getApplicationContext();
        Utils.runInBackground(() -> {
            final int cleared;
            try {
                cleared = clearHistory(appContext);
            } catch (Exception ex) {
                Utils.logError("Could not clear the history", ex);
                Utils.showToast("Could not clear the history");
                return;
            }

            if (cleared == 0) {
                Utils.showToast("No history found to clear");
                return;
            }

            Utils.logDebug("Cleared the history of " + cleared + " databases, restarting");
            Utils.runOnMainThread(() ->
                    Utils.restartApp(Utils.isUsable(activity) ? activity : appContext));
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
                clearedAny |= execute(database, file, statement, null);
            }
            clearedAny |= execute(database, file, CLEAR_ALL_SEARCHES_STATEMENT,
                    new Object[]{System.currentTimeMillis()});

            Utils.logDebug("Cleared history of " + file.getName());
            return clearedAny;
        } catch (Exception ex) {
            Utils.logError("Could not open " + file.getName(), ex);
            return false;
        }
    }

    /**
     * @return If the statement ran. It does not if its table does not exist in this database or
     * app version.
     */
    private static boolean execute(SQLiteDatabase database, File file, String statement, Object[] arguments) {
        for (int attempt = 1; ; attempt++) {
            try {
                if (arguments == null) {
                    database.execSQL(statement);
                } else {
                    database.execSQL(statement, arguments);
                }
                return true;
            } catch (SQLiteDatabaseLockedException ex) {
                // Reddit is writing to the database.
                if (attempt >= LOCKED_RETRIES) {
                    Utils.logError("Database " + file.getName() + " stayed locked: " + statement, ex);
                    return false;
                }
                try {
                    Thread.sleep(LOCKED_RETRY_DELAY_MS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            } catch (Exception ex) {
                Utils.logDebug("Skipped '" + statement + "' of " + file.getName() + ": " + ex.getMessage());
                return false;
            }
        }
    }
}
