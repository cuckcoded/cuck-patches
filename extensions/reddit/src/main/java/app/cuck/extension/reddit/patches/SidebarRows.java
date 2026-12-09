/*
 * Based on SettingsInSidebarPatch of Morphe Patches:
 * https://github.com/MorpheApp/morphe-patches/pull/5334
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.cuck.extension.reddit.patches;

import android.app.Activity;
import android.content.Context;

import java.util.ArrayList;
import java.util.List;

import app.cuck.extension.reddit.utils.Utils;

/**
 * Adds rows to the top of the left sidebar (the community drawer).
 */
@SuppressWarnings("unused")
public final class SidebarRows {

    /**
     * Methods of the sidebar presenter (CommunityDrawerPresenter), added during patching.
     * The names differ from the methods that other patch bundles add to the same class.
     */
    public interface SidebarPresenter {
        void cuck_closeSidebar();

        Activity cuck_getActivity();
    }

    /**
     * Action of a row.
     */
    interface RowAction {
        void onClick(Activity activity);
    }

    private static final class Row {
        final String titleResourceName;
        final String iconResourceName;
        final long uniqueId;
        final RowAction action;
        /**
         * The row of the app (CTAItemUiModel), created when the resources can be found.
         */
        Object appRow;

        Row(String titleResourceName, String iconResourceName, long uniqueId, RowAction action) {
            this.titleResourceName = titleResourceName;
            this.iconResourceName = iconResourceName;
            this.uniqueId = uniqueId;
            this.action = action;
        }
    }

    /**
     * The unique ids of the app rows come from a counter that starts at 0,
     * so these ids are far away from them and from the id of the Morphe settings row (Long.MIN_VALUE).
     */
    private static final long CLEAR_HISTORY_ROW_ID = Long.MIN_VALUE + 0x43554300L;
    private static final long NSFW_FILTER_ROW_ID = CLEAR_HISTORY_ROW_ID + 1;

    private static final List<Row> ROWS = new ArrayList<>();

    static {
        if (ClearHistoryPatch.isPatchIncluded()) {
            ROWS.add(new Row("cuck_clear_history_title", "cuck_icon_clear_history",
                    CLEAR_HISTORY_ROW_ID, ClearHistoryPatch::showClearHistoryDialog));
        }
        if (BlurNsfwPatch.isPatchIncluded()) {
            ROWS.add(new Row("cuck_nsfw_filter_title", "cuck_icon_nsfw_filter",
                    NSFW_FILTER_ROW_ID, BlurNsfwPatch::showSettingsDialog));
        }
    }

    private SidebarRows() {
    }

    /**
     * Placeholder that is replaced during patching.
     *
     * @return A sidebar row of the app (CTAItemUiModel).
     */
    private static Object createAppRow(int titleResId, int iconResId, long uniqueId) {
        return null; // Replaced during patching.
    }

    private static void createAppRows(Context context) {
        for (Row row : ROWS) {
            if (row.appRow != null) continue;

            final int titleResId = Utils.getResourceId(context, "string", row.titleResourceName);
            final int iconResId = Utils.getResourceId(context, "drawable", row.iconResourceName);
            if (titleResId == 0 || iconResId == 0) {
                Utils.logDebug("Missing resources of sidebar row: " + row.titleResourceName);
                continue;
            }

            row.appRow = createAppRow(titleResId, iconResId, row.uniqueId);
        }
    }

    /**
     * Injection point. Called with the sidebar list before the presenter stores it.
     * The presenter finds a clicked row by its position in that list.
     */
    public static List<?> addRows(SidebarPresenter presenter, List<?> list) {
        try {
            if (ROWS.isEmpty()) return list;

            Context context = presenter.cuck_getActivity();
            Utils.setContext(context);
            if (context == null) context = Utils.getContext();
            if (context == null) return list;

            createAppRows(context);

            List<Object> updated = new ArrayList<>(list.size() + ROWS.size());
            for (Row row : ROWS) {
                if (row.appRow != null) {
                    updated.add(row.appRow);
                }
            }
            updated.addAll(list);
            return updated;
        } catch (Exception ex) {
            Utils.logError("addRows failure", ex);
        }

        return list;
    }

    /**
     * Injection point. Called when a row of the sidebar is clicked.
     *
     * @return If the row is one of these rows and the click was handled.
     */
    public static boolean onRowClicked(SidebarPresenter presenter, Object clickedRow) {
        if (clickedRow == null) return false;

        for (Row row : ROWS) {
            // Reddit may copy the row when it updates the sidebar, and the copy equals the row.
            if (row.appRow == null || (row.appRow != clickedRow && !row.appRow.equals(clickedRow))) continue;

            try {
                Activity activity = presenter.cuck_getActivity();
                presenter.cuck_closeSidebar();
                if (Utils.isUsable(activity)) {
                    row.action.onClick(activity);
                }
            } catch (Exception ex) {
                Utils.logError("onRowClicked failure", ex);
            }
            return true;
        }

        return false;
    }
}
