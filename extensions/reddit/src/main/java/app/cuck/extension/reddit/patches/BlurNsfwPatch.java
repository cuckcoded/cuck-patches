package app.cuck.extension.reddit.patches;

import android.app.Activity;
import android.app.AlertDialog;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import app.cuck.extension.reddit.utils.Utils;

/**
 * Blurs the media of NSFW posts in the feeds, except in NSFW communities.
 * <p>
 * Reddit marks every post of an NSFW community as NSFW, and shows the mark with an
 * {@code IndicatorType.NSFW} in the feed elements of the post. A community counts as SFW once one of its
 * posts without the mark is seen, and until then as NSFW.
 * <p>
 * The blur is Reddit's own: the media of a post holds the address of a blurred copy, and a flag that
 * {@code toString()} calls {@code shouldObfuscate}, which Reddit sets from its "Blur mature content"
 * setting. This class sets the flag on the NSFW posts outside NSFW communities, and clears it in NSFW
 * communities. A post whose media has no blurred copy at all is hidden instead.
 */
@SuppressWarnings("unused")
public final class BlurNsfwPatch {

    /**
     * Added during patching to the base class of all feed elements, such as PostElement.
     */
    public interface FeedElement {
    }

    private static final String PREFERENCE_ENABLED = "blur_nsfw_outside_nsfw_communities";

    private static final String INDICATOR_TYPE_CLASS = "com.reddit.feeds.model.IndicatorType";
    private static final String NSFW_INDICATOR = "NSFW";
    private static final String SPOILER_INDICATOR = "SPOILER";
    private static final String SUBREDDIT_ID_PREFIX = "t5_";

    private static final String SUBREDDIT_FEED = "SUBREDDIT";
    /**
     * The page of a post.
     */
    private static final String POST_FEED = "PDP";
    /**
     * The full screen player, opened from a post.
     */
    private static final String PLAYER_FEED = "FBP";

    /**
     * The names that {@code toString()} gives the fields of the media, in Reddit's classes such as
     * {@code CellMediaSourceElement(path=, obfuscatedPath=, shouldObfuscate=, size=)} and
     * {@code VideoElement(..., shouldObfuscate=, ...)}.
     */
    private static final String BLUR_LABEL = "shouldObfuscate=";
    private static final String PATH_LABEL = "path=";
    private static final String BLURRED_PATH_LABEL = "obfuscatedPath=";

    /**
     * How deep feed elements hold other feed elements, such as a crosspost that holds a post
     * that holds a title element that holds an indicators element.
     */
    private static final int MAX_DEPTH = 10;

    /**
     * How deep below a feed element the objects that are not feed elements are searched for media,
     * such as a gallery page that holds an image.
     */
    private static final int MAX_MEDIA_DEPTH = 2;

    /**
     * Communities with a post seen without the NSFW mark.
     */
    private static final Set<String> SFW_SUBREDDITS = Collections.newSetFromMap(new ConcurrentHashMap<>());

    /**
     * Communities whose own page showed NSFW posts only.
     */
    private static final Set<String> NSFW_SUBREDDITS = Collections.newSetFromMap(new ConcurrentHashMap<>());

    /**
     * The instance fields of each class, with each class only the fields it declares, primitive or not.
     */
    private static final Map<Class<?>, Field[]> OBJECT_FIELDS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Field[]> BOOLEAN_FIELDS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Field[]> STRING_FIELDS = new ConcurrentHashMap<>();

    /**
     * The blur fields of each class that was searched for them.
     */
    private static final Map<Class<?>, MediaClass> MEDIA_CLASSES = new ConcurrentHashMap<>();

    private static final String PROBE = "\u0001cuck\u0001";

    private static volatile Boolean enabled;

    private BlurNsfwPatch() {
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
                "Blur NSFW posts, except in NSFW communities",
                "Off (Reddit default)"
        };
        final int[] selected = {isEnabled() ? 0 : 1};

        new AlertDialog.Builder(activity)
                .setTitle("NSFW filter")
                .setSingleChoiceItems(choices, selected[0], (dialog, which) -> selected[0] = which)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    final boolean blur = selected[0] == 0;
                    if (blur != isEnabled()) {
                        setEnabled(blur);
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
        boolean spoiler;
        String subredditId;
    }

    /**
     * The fields of a class that holds the blur flag of some media.
     */
    private static final class MediaClass {
        static final MediaClass NONE = new MediaClass(null, null, null);

        /**
         * If the media is shown blurred.
         */
        final Field blur;
        /**
         * The address of the media, or null if the class has no such field.
         */
        final Field path;
        /**
         * The address of the blurred copy, or null if the class has no such field.
         */
        final Field blurredPath;

        MediaClass(Field blur, Field path, Field blurredPath) {
            this.blur = blur;
            this.path = path;
            this.blurredPath = blurredPath;
        }
    }

    /**
     * What setting the blur of a post did.
     */
    private static final class BlurResult {
        /**
         * Media whose blur flag changed.
         */
        int changed;
        /**
         * Media that is blurred now, changed or not.
         */
        int blurred;
        /**
         * Media that cannot be blurred, because there is no blurred copy.
         */
        int unblurrable;
    }

    /**
     * Injection point. Blurs the NSFW posts of each page of the modern feeds.
     *
     * @param feedType Reddit's FeedType enum.
     * @param elements Feed elements of the page.
     * @return The feed elements to show.
     */
    public static List<?> filterFeedElements(Object feedType, List<?> elements) {
        try {
            if (elements == null || elements.isEmpty() || !isEnabled()) {
                return elements;
            }

            final String feedName = feedType instanceof Enum<?> type ? type.name() : "";
            final boolean isSubredditFeed = SUBREDDIT_FEED.equals(feedName);
            final boolean isPostFeed = POST_FEED.equals(feedName) || PLAYER_FEED.equals(feedName);

            final int size = elements.size();
            PostInfo[] infos = new PostInfo[size];
            boolean pageHasNsfw = false;
            boolean pageHasSfwPost = false;

            for (int i = 0; i < size; i++) {
                Object element = elements.get(i);
                if (element instanceof FeedElement) {
                    PostInfo info = new PostInfo();
                    scan(element, info, 0, newIdentitySet());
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

            List<Object> filtered = null;
            int blurred = 0;
            int unblurred = 0;
            int hidden = 0;
            for (int i = 0; i < size; i++) {
                PostInfo info = infos[i];
                Object element = elements.get(i);
                boolean hide = false;

                if (info != null && info.nsfw) {
                    BlurResult result = new BlurResult();
                    if (!isInNsfwCommunity(isSubredditFeed, isPostFeed, info, pageHasSfwPost)) {
                        setBlur(element, true, result, 0, 0, newIdentitySet());
                        if (result.unblurrable > 0 && result.blurred == 0) {
                            // No blurred copy to show.
                            hide = true;
                            hidden++;
                        } else if (result.changed > 0) {
                            blurred++;
                        }
                    } else if (!info.spoiler) {
                        setBlur(element, false, result, 0, 0, newIdentitySet());
                        if (result.changed > 0) {
                            unblurred++;
                        }
                    }
                }

                if (hide && filtered == null) {
                    filtered = new ArrayList<>(size);
                    for (int j = 0; j < i; j++) {
                        filtered.add(elements.get(j));
                    }
                } else if (!hide && filtered != null) {
                    filtered.add(element);
                }
            }

            if (blurred > 0 || unblurred > 0 || hidden > 0) {
                Utils.logDebug("Feed " + feedName + ": blurred " + blurred + ", unblurred " + unblurred
                        + " and hid " + hidden + " NSFW posts");
            }
            return filtered != null ? filtered : elements;
        } catch (Exception ex) {
            Utils.logError("filterFeedElements failure", ex);
            return elements;
        }
    }

    /**
     * @return If an NSFW post is shown as part of an NSFW community, and so is not blurred.
     */
    private static boolean isInNsfwCommunity(boolean isSubredditFeed, boolean isPostFeed,
                                             PostInfo info, boolean pageHasSfwPost) {
        final String subredditId = info.subredditId;

        if (isSubredditFeed) {
            if (subredditId == null) {
                return !pageHasSfwPost;
            }
            // An NSFW community has only NSFW posts.
            if (SFW_SUBREDDITS.contains(subredditId)) {
                return false;
            }
            NSFW_SUBREDDITS.add(subredditId);
            return true;
        }

        if (isPostFeed) {
            // A post opened from the page of its NSFW community.
            return subredditId != null
                    && NSFW_SUBREDDITS.contains(subredditId)
                    && !SFW_SUBREDDITS.contains(subredditId);
        }

        return false;
    }

    /**
     * Finds the NSFW mark, the spoiler mark and the community id in a feed element and the feed
     * elements it holds.
     */
    private static void scan(Object value, PostInfo info, int depth, Set<Object> visited) {
        if (value == null || depth > MAX_DEPTH) return;

        if (value instanceof Enum<?> enumValue) {
            if (INDICATOR_TYPE_CLASS.equals(enumValue.getDeclaringClass().getName())) {
                final String name = enumValue.name();
                if (NSFW_INDICATOR.equals(name)) {
                    info.nsfw = true;
                } else if (SPOILER_INDICATOR.equals(name)) {
                    info.spoiler = true;
                }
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
            for (Field field : getObjectFields(type)) {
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

    /**
     * Sets the blur flag of the media in a feed element and the objects it holds.
     *
     * @param mediaDepth How many objects that are not feed elements lead to this one.
     */
    private static void setBlur(Object value, boolean blur, BlurResult result,
                                int depth, int mediaDepth, Set<Object> visited) {
        if (value == null || depth > MAX_DEPTH) return;

        if (value instanceof Collection<?> collection) {
            for (Object item : collection) {
                setBlur(item, blur, result, depth + 1, mediaDepth, visited);
            }
            return;
        }

        if (isPlatformValue(value)) return;

        final boolean isFeedElement = value instanceof FeedElement;
        if (!isFeedElement && mediaDepth > MAX_MEDIA_DEPTH) return;
        if (!visited.add(value)) return;

        MediaClass media = getMediaClass(value);
        if (media.blur != null) {
            try {
                setBlurFlag(value, media, blur, result);
            } catch (Exception ex) {
                Utils.logError("Could not set the blur of " + value.getClass().getName(), ex);
            }
        }

        final int childMediaDepth = isFeedElement ? 0 : mediaDepth + 1;
        for (Class<?> type = value.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : getObjectFields(type)) {
                Object fieldValue;
                try {
                    fieldValue = field.get(value);
                } catch (IllegalAccessException ex) {
                    continue;
                }
                setBlur(fieldValue, blur, result, depth + 1, childMediaDepth, visited);
            }
        }
    }

    private static void setBlurFlag(Object value, MediaClass media, boolean blur, BlurResult result)
            throws IllegalAccessException {
        final boolean isBlurred = media.blur.getBoolean(value);
        if (isBlurred == blur) {
            if (blur) result.blurred++;
            return;
        }

        if (media.blurredPath != null) {
            // A media source, with the address of the media and of its blurred copy.
            String path = media.path != null ? (String) media.path.get(value) : PROBE;
            if (path == null || path.isEmpty()) {
                // No media, such as a placeholder.
                return;
            }

            if (blur) {
                String blurredPath = (String) media.blurredPath.get(value);
                if (blurredPath == null || blurredPath.isEmpty() || "null".equals(blurredPath)) {
                    result.unblurrable++;
                    return;
                }
            }
        }

        media.blur.setBoolean(value, blur);
        result.changed++;
        if (blur) result.blurred++;
    }

    /**
     * @return If a value is of a class of Java, Android or Kotlin, which holds no Reddit media.
     */
    private static boolean isPlatformValue(Object value) {
        if (value instanceof String || value instanceof Number || value instanceof Boolean
                || value instanceof Character || value instanceof Enum<?> || value instanceof Map<?, ?>
                || value.getClass().isArray()) {
            return true;
        }

        final String name = value.getClass().getName();
        return name.startsWith("java.")
                || name.startsWith("javax.")
                || name.startsWith("android.")
                || name.startsWith("androidx.")
                || name.startsWith("dalvik.")
                || name.startsWith("kotlin.")
                || name.startsWith("kotlinx.");
    }

    /**
     * Finds the blur fields of the class of an object. The fields are found by their names in
     * {@code toString()}: each field that may be one is changed for a moment, to see which name shows
     * the change.
     */
    private static MediaClass getMediaClass(Object value) {
        final Class<?> type = value.getClass();
        MediaClass media = MEDIA_CLASSES.get(type);
        if (media != null) return media;

        media = MediaClass.NONE;
        try {
            Field[] booleans = getAllFields(type, BOOLEAN_FIELDS, boolean.class);
            if (booleans.length > 0) {
                final String text = value.toString();
                if (text != null && text.contains(BLUR_LABEL)) {
                    Field blur = findFieldByLabel(value, booleans, BLUR_LABEL, text);
                    if (blur != null) {
                        // The text of a video element also shows the media source it holds,
                        // so a label of the text can be of another object.
                        Field blurredPath = null;
                        Field path = null;
                        if (text.contains(BLURRED_PATH_LABEL)) {
                            Field[] strings = getAllFields(type, STRING_FIELDS, String.class);
                            blurredPath = findFieldByLabel(value, strings, BLURRED_PATH_LABEL, text);
                            if (blurredPath != null) {
                                path = findFieldByLabel(value, strings, PATH_LABEL, text);
                            }
                        }
                        media = new MediaClass(blur, path, blurredPath);
                    }
                }
            }
        } catch (Throwable ex) {
            Utils.logError("Could not find the blur fields of " + type.getName(), ex);
            media = MediaClass.NONE;
        }

        if (media != MediaClass.NONE) {
            Utils.logDebug("Blur fields of " + type.getName() + ": " + media.blur.getName()
                    + (media.blurredPath != null ? ", " + media.blurredPath.getName() : "")
                    + (media.path != null ? ", " + media.path.getName() : ""));
        }
        MEDIA_CLASSES.put(type, media);
        return media;
    }

    /**
     * @return The field whose value {@code toString()} shows after a label, or null.
     */
    private static Field findFieldByLabel(Object value, Field[] candidates, String label, String text)
            throws IllegalAccessException {
        final List<String> expected = getLabelValues(text, label);
        if (expected.isEmpty()) return null;

        for (Field field : candidates) {
            final Object original = field.get(value);
            final Object probe = field.getType() == boolean.class
                    ? (Object) !((Boolean) original)
                    : PROBE;

            List<String> changed;
            field.set(value, probe);
            try {
                changed = getLabelValues(String.valueOf(value), label);
            } finally {
                field.set(value, original);
            }

            if (!changed.equals(expected)) {
                return field;
            }
        }
        return null;
    }

    /**
     * @return The values that a {@code toString()} text shows after a label, such as
     * "false" for "shouldObfuscate=" in "Media(path=a, shouldObfuscate=false)".
     */
    private static List<String> getLabelValues(String text, String label) {
        List<String> values = new ArrayList<>(2);
        int index = text.indexOf(label);
        while (index >= 0) {
            final char before = index > 0 ? text.charAt(index - 1) : '(';
            final int start = index + label.length();
            if (before == '(' || before == ' ') {
                int end = start;
                while (end < text.length() && text.charAt(end) != ',' && text.charAt(end) != ')') {
                    end++;
                }
                values.add(text.substring(start, end));
            }
            index = text.indexOf(label, start);
        }
        return values;
    }

    private static Set<Object> newIdentitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    /**
     * @return The instance fields that a class declares, and are not primitive.
     */
    private static Field[] getObjectFields(Class<?> type) {
        Field[] fields = OBJECT_FIELDS.get(type);
        if (fields == null) {
            List<Field> instanceFields = new ArrayList<>();
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                if (makeAccessible(field)) {
                    instanceFields.add(field);
                }
            }
            fields = instanceFields.toArray(new Field[0]);
            OBJECT_FIELDS.put(type, fields);
        }
        return fields;
    }

    /**
     * @return The instance fields of a type that a class and its superclasses declare.
     */
    private static Field[] getAllFields(Class<?> type, Map<Class<?>, Field[]> cache, Class<?> fieldType) {
        Field[] fields = cache.get(type);
        if (fields == null) {
            List<Field> matching = new ArrayList<>();
            for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
                for (Field field : current.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers()) || field.getType() != fieldType) continue;
                    if (makeAccessible(field)) {
                        matching.add(field);
                    }
                }
            }
            fields = matching.toArray(new Field[0]);
            cache.put(type, fields);
        }
        return fields;
    }

    private static boolean makeAccessible(Field field) {
        try {
            field.setAccessible(true);
            return true;
        } catch (Exception ex) {
            Utils.logDebug("Cannot read field " + field + ": " + ex.getMessage());
            return false;
        }
    }
}
