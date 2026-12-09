package app.cuck.extension.reddit.patches;

import android.app.Activity;
import android.app.AlertDialog;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import app.cuck.extension.reddit.utils.Utils;

/**
 * Hides NSFW posts from the feeds, except in NSFW communities.
 * <p>
 * Reddit marks every post of an NSFW community as NSFW, and shows the mark with an
 * {@code IndicatorType.NSFW} in the feed elements of the post. A community counts as SFW once one of its
 * posts without the mark is seen, and until then as NSFW. In an SFW community the NSFW posts are hidden.
 */
@SuppressWarnings("unused")
public final class HideNsfwPatch {

    /**
     * Added during patching to the base class of all feed elements, such as PostElement.
     */
    public interface FeedElement {
    }

    private static final String PREFERENCE_ENABLED = "hide_nsfw_outside_nsfw_communities";

    private static final String INDICATOR_TYPE_CLASS = "com.reddit.feeds.model.IndicatorType";
    private static final String NSFW_INDICATOR = "NSFW";
    private static final String SUBREDDIT_ID_PREFIX = "t5_";

    /**
     * Reddit's feed of NSFW posts, which is never filtered.
     */
    private static final String NSFW_FEED = "MATURE";
    private static final String SUBREDDIT_FEED = "SUBREDDIT";

    /**
     * How deep feed elements hold other feed elements, such as a crosspost that holds a post
     * that holds a title element that holds an indicators element.
     */
    private static final int MAX_DEPTH = 6;

    /**
     * Communities with a post seen without the NSFW mark.
     */
    private static final Set<String> SFW_SUBREDDITS = Collections.newSetFromMap(new ConcurrentHashMap<>());

    /**
     * The instance fields of the feed element classes, with each class only the fields it declares.
     */
    private static final Map<Class<?>, Field[]> FIELDS = new ConcurrentHashMap<>();

    private static volatile Boolean enabled;

    private HideNsfwPatch() {
    }

    /**
     * @return If this patch was included during patching.
     */
    public static boolean isPatchIncluded() {
        return false; // Modified during patching.
    }

    public static boolean isEnabled() {
        Boolean value = enabled;
        if (value == null) {
            try {
                value = Utils.getPreferences().getBoolean(PREFERENCE_ENABLED, true);
            } catch (Exception ex) {
                Utils.logError("Could not read the NSFW filter setting", ex);
                return true;
            }
            enabled = value;
        }
        return value;
    }

    private static void setEnabled(boolean value) {
        enabled = value;
        Utils.getPreferences().edit().putBoolean(PREFERENCE_ENABLED, value).apply();
    }

    /**
     * Shows the setting of this patch, opened from its sidebar row.
     */
    public static void showSettingsDialog(Activity activity) {
        final String[] choices = {
                "Hide NSFW posts, except in NSFW communities",
                "Show NSFW posts (Reddit default)"
        };
        final int[] selected = {isEnabled() ? 0 : 1};

        new AlertDialog.Builder(activity)
                .setTitle("NSFW filter")
                .setSingleChoiceItems(choices, selected[0], (dialog, which) -> selected[0] = which)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    final boolean hide = selected[0] == 0;
                    if (hide != isEnabled()) {
                        setEnabled(hide);
                        Utils.showToast("Refresh the feed to apply the change");
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /**
     * What the feed elements of a post show.
     */
    private static final class PostInfo {
        boolean nsfw;
        String subredditId;
    }

    /**
     * Injection point. Filters each page of the modern feeds.
     *
     * @param feedType Reddit's FeedType enum.
     * @param elements Feed elements of the page.
     */
    public static List<?> filterFeedElements(Object feedType, List<?> elements) {
        try {
            if (elements == null || elements.isEmpty() || !isEnabled()) {
                return elements;
            }

            final String feedName = feedType instanceof Enum<?> type ? type.name() : "";
            if (NSFW_FEED.equals(feedName)) {
                return elements;
            }
            final boolean isSubredditFeed = SUBREDDIT_FEED.equals(feedName);

            final int size = elements.size();
            PostInfo[] infos = new PostInfo[size];
            boolean pageHasNsfw = false;
            boolean pageHasSfwPost = false;

            for (int i = 0; i < size; i++) {
                Object element = elements.get(i);
                if (element instanceof FeedElement) {
                    PostInfo info = new PostInfo();
                    scan(element, info, 0, new HashSet<>());
                    infos[i] = info;

                    if (info.nsfw) {
                        pageHasNsfw = true;
                    } else if (info.subredditId != null) {
                        // A post of a community, and not an ad or another shelf.
                        pageHasSfwPost = true;
                        if (isSubredditFeed) {
                            SFW_SUBREDDITS.add(info.subredditId);
                        }
                    }
                }
            }

            if (!pageHasNsfw) {
                return elements;
            }

            List<Object> filtered = new ArrayList<>(size);
            int hidden = 0;
            for (int i = 0; i < size; i++) {
                PostInfo info = infos[i];
                if (info != null && info.nsfw && !isShownInFeed(isSubredditFeed, info, pageHasSfwPost)) {
                    hidden++;
                } else {
                    filtered.add(elements.get(i));
                }
            }

            if (hidden == 0) {
                return elements;
            }

            Utils.logDebug("Hiding " + hidden + " NSFW posts of feed " + feedName);
            return filtered;
        } catch (Exception ex) {
            Utils.logError("filterFeedElements failure", ex);
            return elements;
        }
    }

    /**
     * @return If an NSFW post is shown.
     */
    private static boolean isShownInFeed(boolean isSubredditFeed, PostInfo info, boolean pageHasSfwPost) {
        if (!isSubredditFeed) {
            return false;
        }

        if (info.subredditId != null) {
            // An NSFW community has only NSFW posts.
            return !SFW_SUBREDDITS.contains(info.subredditId);
        }

        return !pageHasSfwPost;
    }

    /**
     * Finds the NSFW mark and the community id in a feed element and the feed elements it holds.
     */
    private static void scan(Object value, PostInfo info, int depth, Set<Object> visited) {
        if (value == null || depth > MAX_DEPTH) return;

        if (value instanceof Enum<?> enumValue) {
            if (NSFW_INDICATOR.equals(enumValue.name())
                    && INDICATOR_TYPE_CLASS.equals(enumValue.getDeclaringClass().getName())) {
                info.nsfw = true;
            }
            return;
        }

        if (value instanceof String string) {
            if (info.subredditId == null && string.startsWith(SUBREDDIT_ID_PREFIX)) {
                info.subredditId = string;
            }
            return;
        }

        if (value instanceof Collection<?> collection) {
            for (Object item : collection) {
                if (item instanceof FeedElement || item instanceof Enum<?>) {
                    scan(item, info, depth + 1, visited);
                }
            }
            return;
        }

        if (!(value instanceof FeedElement) || !visited.add(value)) return;

        for (Class<?> type = value.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : getFields(type)) {
                Object fieldValue;
                try {
                    fieldValue = field.get(value);
                } catch (IllegalAccessException ex) {
                    continue;
                }

                if (fieldValue instanceof FeedElement
                        || fieldValue instanceof Collection<?>
                        || fieldValue instanceof Enum<?>
                        || fieldValue instanceof String) {
                    scan(fieldValue, info, depth + 1, visited);
                }
            }
        }
    }

    private static Field[] getFields(Class<?> type) {
        Field[] fields = FIELDS.get(type);
        if (fields == null) {
            List<Field> instanceFields = new ArrayList<>();
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                try {
                    field.setAccessible(true);
                    instanceFields.add(field);
                } catch (Exception ex) {
                    Utils.logDebug("Cannot read field " + field + ": " + ex.getMessage());
                }
            }
            fields = instanceFields.toArray(new Field[0]);
            FIELDS.put(type, fields);
        }
        return fields;
    }
}
