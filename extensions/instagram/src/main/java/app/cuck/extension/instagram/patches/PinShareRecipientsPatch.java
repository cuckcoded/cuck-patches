package app.cuck.extension.instagram.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.os.Parcel;
import android.os.Parcelable;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import app.cuck.extension.instagram.utils.Utils;

/**
 * Pins people and group chats to the top of the grid of people on Instagram's share sheet,
 * the sheet that opens when you share a post or reel. Long-press someone in the grid to pin
 * or unpin them.
 * <p>
 * Instagram orders the grid itself. Before the grid takes its list, the pinned people that are
 * in it are moved to the front, in the order they were pinned. A pinned person Instagram left out
 * of the list is put back from the copy saved when they were last seen, so they still show first.
 * Search results are left as Instagram orders them.
 */
@SuppressWarnings("unused")
public final class PinShareRecipientsPatch {
    /** Instagram's model of a person or chat to send to. Its name is not obfuscated. */
    static final String SHARE_TARGET_CLASS = "com.instagram.model.direct.DirectShareTarget";

    /** A person a share target sends to. Its name and its getId() are not obfuscated. */
    static final String RECIPIENT_CLASS = "com.instagram.pendingmedia.model.recipients.PendingRecipient";

    /** The share sheet. The grid's adapter keeps it as the listener of the grid. */
    static final String SHARE_SHEET_CLASS = "instagram.features.direct.fragment.sharesheet.DirectShareSheetFragment";

    /** Fields of the share sheet holding its search boxes. Their names are not obfuscated. */
    private static final String[] SEARCH_BOX_FIELDS = {"stickySearchBox", "searchBox"};

    private static final String PREFERENCE_KEY = "instagram_pinned_share_recipients";

    /** Most people that can be pinned, so the saved copies stay small. */
    static final int MAX_PINS = 30;

    static final class Pin {
        final String key;
        String name;
        /** Version code of the Instagram build that wrote {@link #savedCopy}. */
        long savedBy;
        /** Base64 of the parcel of the share target, to put it back when Instagram leaves it out. */
        String savedCopy;
        /** The share target as last seen while the app runs. */
        Object target;

        Pin(String key) {
            this.key = key;
        }
    }

    /** The pins, in the order they were pinned. */
    private static final LinkedHashMap<String, Pin> pins = new LinkedHashMap<>();
    private static boolean pinsLoaded;
    private static long appVersionCode;

    private static volatile Field recipientsField;
    private static volatile Method recipientIdMethod;
    /** For each adapter class, the field holding the share sheet, or null if it has none. */
    private static final Map<Class<?>, Field> shareSheetFields = new HashMap<>();

    /** The adapter and the person of the cell being bound. Cells are bound on the main thread. */
    private static Object bindingAdapter;
    private static Object bindingTarget;

    private PinShareRecipientsPatch() {
    }

    // ---------------------------------------------------------------------------------- hooks

    /**
     * Injection point: the share sheet's adapter is handed the list of people of its grid.
     *
     * @param adapter    The adapter of the grid.
     * @param recipients The people and chats, as Instagram orders them.
     * @return The list the grid shows.
     */
    public static List<?> sortRecipients(Object adapter, List<?> recipients) {
        if (recipients == null || recipients.isEmpty()) return recipients;

        try {
            synchronized (PinShareRecipientsPatch.class) {
                loadPins();
                if (pins.isEmpty()) return recipients;

                List<String> keys = new ArrayList<>(recipients.size());
                for (Object recipient : recipients) {
                    String key = keyOf(recipient);
                    keys.add(key);

                    // Keep the newest copy of each pinned person seen, search results included.
                    Pin pin = key == null ? null : pins.get(key);
                    if (pin != null && isPlainShareTarget(recipient)) {
                        remember(pin, recipient);
                    }
                }

                if (isSearching(adapter)) return recipients;

                List<Object> sorted = orderPinnedFirst(recipients, keys,
                        new ArrayList<>(pins.keySet()), PinShareRecipientsPatch::restore);
                return sorted == null ? recipients : sorted;
            }
        } catch (Throwable ex) {
            Utils.logError("Could not sort the share sheet", ex);
            return recipients;
        }
    }

    /**
     * Injection point: the share sheet's adapter starts binding the cell of a person or chat.
     *
     * @param adapter The adapter of the grid.
     * @param holder  The view holder of the cell.
     * @param target  The person or chat.
     */
    public static void onBindRecipient(Object adapter, Object holder, Object target) {
        bindingAdapter = adapter;
        bindingTarget = target;
    }

    /**
     * Injection point: takes the place of the call that sets what a long press on the cell being
     * bound does. Instagram sets no listener on the cells of the grid, or one that does nothing.
     *
     * @param cell     The cell, or the part of it that takes the touches.
     * @param original The listener Instagram sets, or null.
     */
    public static void setRecipientLongClickListener(View cell, View.OnLongClickListener original) {
        View.OnLongClickListener listener = original;
        try {
            final Object adapter = bindingAdapter;
            Object target = targetOf(original);
            if (target == null) target = bindingTarget;

            if (adapter != null && keyOf(target) != null) {
                final Object pressed = target;
                listener = view -> {
                    onRecipientLongPressed(adapter, view, pressed);
                    return true;
                };
            }
        } catch (Throwable ex) {
            Utils.logError("Could not set the long press of a person", ex);
        }
        cell.setOnLongClickListener(listener);
    }

    /**
     * @return The person or chat a listener of Instagram keeps, or null.
     */
    private static Object targetOf(Object listener) {
        if (listener == null) return null;
        for (Class<?> type = listener.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(listener);
                    if (value != null && isInstanceOf(value, SHARE_TARGET_CLASS)) return value;
                } catch (Exception ignored) {
                }
            }
        }
        return null;
    }

    /**
     * A person in the grid of the share sheet was long-pressed: asks whether to pin or unpin them.
     *
     * @param adapter The adapter of the grid.
     * @param cell    The cell of the person.
     * @param target  The person or chat.
     */
    static void onRecipientLongPressed(Object adapter, View cell, Object target) {
        try {
            Context context = cell.getContext();
            Utils.setContext(context);

            final String key = keyOf(target);
            if (key == null) {
                Utils.showToast("This can't be pinned");
                return;
            }

            final String name = nameOf(cell, target);
            final boolean pinned;
            final int pinCount;
            synchronized (PinShareRecipientsPatch.class) {
                loadPins();
                pinned = pins.containsKey(key);
                pinCount = pins.size();
            }

            List<String> choices = new ArrayList<>(2);
            choices.add(pinned ? "Unpin" : "Pin to the top");
            final boolean canUnpinAll = pinCount > (pinned ? 1 : 0);
            if (canUnpinAll) {
                choices.add("Unpin everyone (" + pinCount + ")");
            }

            Activity activity = activityOf(context);
            if (activity == null || activity.isFinishing()) {
                // No window to show a dialog over: pin or unpin right away.
                togglePin(adapter, key, name, target, pinned);
                return;
            }

            try {
                new AlertDialog.Builder(activity)
                        .setTitle(name)
                        .setItems(choices.toArray(new String[0]), (dialog, which) -> {
                            if (which == 0) {
                                togglePin(adapter, key, name, target, pinned);
                            } else if (canUnpinAll) {
                                unpinAll();
                                Utils.showToast("Unpinned everyone");
                            }
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            } catch (Throwable ex) {
                Utils.logError("Could not show the pin dialog", ex);
                togglePin(adapter, key, name, target, pinned);
            }
        } catch (Throwable ex) {
            Utils.logError("Could not pin a person", ex);
        }
    }

    private static void togglePin(Object adapter, String key, String name, Object target, boolean pinned) {
        if (pinned) {
            unpin(key);
            Utils.showToast("Unpinned " + name);
        } else if (pin(key, name, target)) {
            Utils.showToast("Pinned " + name + " to the top");
            resortGrid(adapter, target);
        }
    }

    private static Activity activityOf(Context context) {
        while (context != null) {
            if (context instanceof Activity activity) return activity;
            if (!(context instanceof ContextWrapper wrapper)) return null;
            Context base = wrapper.getBaseContext();
            if (base == context) return null;
            context = base;
        }
        return null;
    }

    // ----------------------------------------------------------------------------- ordering

    /**
     * Moves the pinned people to the front, in the order of {@code pinnedKeys}, and keeps the
     * order of everyone else.
     *
     * @param items      The people as Instagram orders them.
     * @param keys       The key of each of {@code items}, or null for one that can't be pinned.
     * @param pinnedKeys The keys of the pinned people, in the order they were pinned.
     * @param restore    Answers a pinned person missing from {@code items}, or null. Null to put nobody back.
     * @return The new order, or null if no pinned person is in the list or can be put back.
     */
    static List<Object> orderPinnedFirst(List<?> items, List<String> keys, List<String> pinnedKeys,
                                         Function<String, Object> restore) {
        final int size = items.size();
        boolean[] moved = new boolean[size];
        List<Object> sorted = new ArrayList<>(size + pinnedKeys.size());

        for (String pinnedKey : pinnedKeys) {
            boolean found = false;
            for (int i = 0; i < size; i++) {
                if (!moved[i] && pinnedKey.equals(keys.get(i))) {
                    sorted.add(items.get(i));
                    moved[i] = true;
                    found = true;
                }
            }
            if (!found && restore != null) {
                Object restored = restore.apply(pinnedKey);
                if (restored != null) sorted.add(restored);
            }
        }

        if (sorted.isEmpty()) return null;

        for (int i = 0; i < size; i++) {
            if (!moved[i]) sorted.add(items.get(i));
        }
        return sorted;
    }

    /**
     * Moves a person who was just pinned to the front of the grid that shows them, without waiting
     * for the share sheet to open again.
     */
    private static void resortGrid(Object adapter, Object target) {
        try {
            List<String> pinnedKeys;
            synchronized (PinShareRecipientsPatch.class) {
                pinnedKeys = new ArrayList<>(pins.keySet());
            }

            boolean changed = false;
            for (Class<?> type = adapter.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers()) || !List.class.isAssignableFrom(field.getType())) continue;
                    field.setAccessible(true);
                    if (!(field.get(adapter) instanceof List<?> rawList) || !rawList.contains(target)) continue;

                    @SuppressWarnings("unchecked")
                    List<Object> list = (List<Object>) rawList;
                    List<String> keys = new ArrayList<>(list.size());
                    for (Object item : list) keys.add(keyOf(item));
                    List<Object> sorted = orderPinnedFirst(list, keys, pinnedKeys, null);
                    if (sorted == null || sorted.equals(list)) continue;

                    try {
                        list.clear();
                        list.addAll(sorted);
                    } catch (UnsupportedOperationException ex) {
                        // A list that can't be changed: hand the adapter a new one.
                        field.set(adapter, sorted);
                    }
                    changed = true;
                }
            }

            if (changed) {
                adapter.getClass().getMethod("notifyDataSetChanged").invoke(adapter);
            }
        } catch (Throwable ex) {
            // The person is still pinned, and shows first the next time the share sheet opens.
            Utils.logError("Could not move the pinned person to the front", ex);
        }
    }

    // ------------------------------------------------------------------------- share targets

    /**
     * @return What a pin of the share target is kept under: the id of the person, or the sorted
     * ids of the people of a group chat. Null for a share target without people, such as a channel.
     */
    static String keyOf(Object target) {
        if (target == null) return null;

        List<?> recipients;
        try {
            recipients = recipientsOf(target);
        } catch (Exception ex) {
            Utils.logError("Could not read the people of a share target", ex);
            return null;
        }
        if (recipients == null || recipients.isEmpty()) return null;

        List<String> ids = new ArrayList<>(recipients.size());
        for (Object recipient : recipients) {
            String id = recipientId(recipient);
            if (id == null || id.isEmpty()) return null;
            ids.add(id);
        }

        if (ids.size() == 1) return "user:" + ids.get(0);
        Collections.sort(ids);
        return "group:" + String.join(",", ids);
    }

    /**
     * @return The people a share target sends to: the value of its one list field that holds them.
     */
    static List<?> recipientsOf(Object target) throws IllegalAccessException {
        Field field = recipientsField;
        if (field != null && field.getDeclaringClass().isInstance(target)) {
            return field.get(target) instanceof List<?> list ? list : null;
        }

        for (Class<?> type = target.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field candidate : type.getDeclaredFields()) {
                if (Modifier.isStatic(candidate.getModifiers()) || !List.class.isAssignableFrom(candidate.getType())) {
                    continue;
                }
                candidate.setAccessible(true);
                if (candidate.get(target) instanceof List<?> list && !list.isEmpty() && holdsOnlyRecipients(list)) {
                    recipientsField = candidate;
                    return list;
                }
            }
        }
        return null;
    }

    private static boolean holdsOnlyRecipients(List<?> list) {
        for (Object item : list) {
            if (item == null || !isInstanceOf(item, RECIPIENT_CLASS)) return false;
        }
        return true;
    }

    static String recipientId(Object recipient) {
        try {
            Method method = recipientIdMethod;
            if (method == null || !method.getDeclaringClass().isInstance(recipient)) {
                method = recipient.getClass().getMethod("getId");
                if (method.getReturnType() != String.class) return null;
                recipientIdMethod = method;
            }
            return (String) method.invoke(recipient);
        } catch (Exception ex) {
            Utils.logError("Could not read the id of a person", ex);
            return null;
        }
    }

    private static boolean isInstanceOf(Object object, String className) {
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            if (type.getName().equals(className)) return true;
        }
        return false;
    }

    /**
     * @return If this is a person or chat, and not one of the special cells Instagram builds from
     * a subclass, such as the one that replies to the author of the post.
     */
    static boolean isPlainShareTarget(Object target) {
        return target != null && target.getClass().getName().equals(SHARE_TARGET_CLASS);
    }

    /**
     * @return The name the cell shows: the text of a label that is also one of the names the share
     * target holds, else the first label, else "this chat".
     */
    private static String nameOf(View cell, Object target) {
        List<String> labels = new ArrayList<>();
        collectLabels(cell, labels);

        List<String> names = new ArrayList<>();
        collectStrings(target, names);
        try {
            List<?> recipients = recipientsOf(target);
            if (recipients != null) {
                for (Object recipient : recipients) collectStrings(recipient, names);
            }
        } catch (Exception ignored) {
        }

        for (String label : labels) {
            if (names.contains(label)) return label;
        }
        return labels.isEmpty() ? "this chat" : labels.get(0);
    }

    private static void collectLabels(View view, List<String> labels) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof TextView textView && !(view instanceof EditText)) {
            CharSequence text = textView.getText();
            if (text != null && text.toString().trim().length() > 0) {
                labels.add(text.toString().trim());
            }
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                collectLabels(group.getChildAt(i), labels);
            }
        }
    }

    private static void collectStrings(Object object, List<String> strings) {
        for (Class<?> type = object.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType() != String.class) continue;
                try {
                    field.setAccessible(true);
                    if (field.get(object) instanceof String value && !value.isEmpty()) {
                        strings.add(value.trim());
                    }
                } catch (Exception ignored) {
                }
            }
        }
    }

    // --------------------------------------------------------------------------------- search

    /**
     * @return If the share sheet of the adapter shows search results: one of its search boxes holds text.
     */
    private static boolean isSearching(Object adapter) {
        try {
            Object shareSheet = findShareSheet(adapter);
            if (shareSheet == null) return false;

            for (String name : SEARCH_BOX_FIELDS) {
                Field field = findField(shareSheet.getClass(), name);
                if (field != null && field.get(shareSheet) instanceof View searchBox && holdsText(searchBox)) {
                    return true;
                }
            }
        } catch (Exception ex) {
            Utils.logError("Could not read the search box of the share sheet", ex);
        }
        return false;
    }

    private static Object findShareSheet(Object adapter) throws IllegalAccessException {
        Class<?> adapterClass = adapter.getClass();
        Field field;
        if (shareSheetFields.containsKey(adapterClass)) {
            field = shareSheetFields.get(adapterClass);
        } else {
            field = null;
            search:
            for (Class<?> type = adapterClass; type != null && type != Object.class; type = type.getSuperclass()) {
                for (Field candidate : type.getDeclaredFields()) {
                    if (Modifier.isStatic(candidate.getModifiers()) || candidate.getType().isPrimitive()) continue;
                    candidate.setAccessible(true);
                    Object value = candidate.get(adapter);
                    if (value != null && isInstanceOf(value, SHARE_SHEET_CLASS)) {
                        field = candidate;
                        break search;
                    }
                }
            }
            shareSheetFields.put(adapterClass, field);
        }
        return field == null ? null : field.get(adapter);
    }

    private static Field findField(Class<?> type, String name) {
        for (; type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }

    private static boolean holdsText(View view) {
        if (view instanceof EditText editText) {
            CharSequence text = editText.getText();
            return text != null && text.toString().trim().length() > 0;
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                if (holdsText(group.getChildAt(i))) return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------------------------- pins

    private static boolean pin(String key, String name, Object target) {
        synchronized (PinShareRecipientsPatch.class) {
            loadPins();
            if (pins.size() >= MAX_PINS) {
                Utils.showToast("You can pin up to " + MAX_PINS + " people");
                return false;
            }
            Pin pin = new Pin(key);
            pin.name = name;
            pins.put(key, pin);
            if (isPlainShareTarget(target)) {
                remember(pin, target);
            }
            savePins();
            return true;
        }
    }

    private static void unpin(String key) {
        synchronized (PinShareRecipientsPatch.class) {
            loadPins();
            pins.remove(key);
            savePins();
        }
    }

    private static void unpinAll() {
        synchronized (PinShareRecipientsPatch.class) {
            loadPins();
            pins.clear();
            savePins();
        }
    }

    /**
     * Keeps the share target of a pin, and saves a copy of it if none was saved by this Instagram build.
     */
    private static void remember(Pin pin, Object target) {
        pin.target = target;
        long version = currentAppVersionCode();
        if (pin.savedCopy == null || pin.savedBy != version) {
            String copy = writeCopy(target);
            if (copy != null) {
                pin.savedCopy = copy;
                pin.savedBy = version;
                savePins();
            }
        }
    }

    /**
     * @return The share target of a pinned person Instagram left out of the list, or null if
     * there is no copy this Instagram build can read.
     */
    private static Object restore(String key) {
        Pin pin = pins.get(key);
        if (pin == null) return null;
        if (pin.target != null) return pin.target;
        // A copy from another build may not be laid out the same way. The person shows again once
        // Instagram lists them, in the grid or in a search.
        if (pin.savedCopy == null || pin.savedBy != currentAppVersionCode()) return null;

        Object copy = readCopy(pin.savedCopy);
        if (copy != null && key.equals(keyOf(copy))) {
            pin.target = copy;
            return copy;
        }

        pin.savedCopy = null;
        savePins();
        return null;
    }

    private static String writeCopy(Object target) {
        if (!(target instanceof Parcelable parcelable)) return null;
        Parcel parcel = Parcel.obtain();
        try {
            parcelable.writeToParcel(parcel, 0);
            return Base64.encodeToString(parcel.marshall(), Base64.NO_WRAP);
        } catch (Throwable ex) {
            Utils.logError("Could not save a copy of a pinned person", ex);
            return null;
        } finally {
            parcel.recycle();
        }
    }

    private static Object readCopy(String copy) {
        Parcel parcel = Parcel.obtain();
        try {
            byte[] bytes = Base64.decode(copy, Base64.NO_WRAP);
            parcel.unmarshall(bytes, 0, bytes.length);
            parcel.setDataPosition(0);

            Class<?> type = Class.forName(SHARE_TARGET_CLASS, true, PinShareRecipientsPatch.class.getClassLoader());
            Parcelable.Creator<?> creator = (Parcelable.Creator<?>) type.getField("CREATOR").get(null);
            Object restored = creator.createFromParcel(parcel);
            return type.isInstance(restored) ? restored : null;
        } catch (Throwable ex) {
            Utils.logError("Could not read the copy of a pinned person", ex);
            return null;
        } finally {
            parcel.recycle();
        }
    }

    private static long currentAppVersionCode() {
        if (appVersionCode == 0) {
            appVersionCode = Utils.getAppVersionCode();
        }
        return appVersionCode;
    }

    private static void loadPins() {
        if (pinsLoaded) return;
        SharedPreferences preferences = Utils.getPreferences();
        if (preferences == null) return;
        pinsLoaded = true;

        String saved = preferences.getString(PREFERENCE_KEY, null);
        if (saved == null) return;
        try {
            JSONArray array = new JSONArray(saved);
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.getJSONObject(i);
                Pin pin = new Pin(object.getString("key"));
                pin.name = object.optString("name", null);
                pin.savedBy = object.optLong("savedBy", -1);
                pin.savedCopy = object.optString("savedCopy", null);
                pins.put(pin.key, pin);
            }
        } catch (Exception ex) {
            Utils.logError("Could not read the pinned people", ex);
        }
    }

    private static void savePins() {
        SharedPreferences preferences = Utils.getPreferences();
        if (preferences == null) return;
        try {
            JSONArray array = new JSONArray();
            for (Pin pin : pins.values()) {
                JSONObject object = new JSONObject();
                object.put("key", pin.key);
                if (pin.name != null) object.put("name", pin.name);
                if (pin.savedCopy != null) {
                    object.put("savedBy", pin.savedBy);
                    object.put("savedCopy", pin.savedCopy);
                }
                array.put(object);
            }
            preferences.edit().putString(PREFERENCE_KEY, array.toString()).apply();
        } catch (Exception ex) {
            Utils.logError("Could not save the pinned people", ex);
        }
    }
}
