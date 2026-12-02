/*
 * Slideshow Wallpaper: An Android live wallpaper displaying custom images.
 * Copyright (C) 2022  Doubi88 <tobis_mail@yahoo.de>
 *
 * Slideshow Wallpaper is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Slideshow Wallpaper is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 */
package io.github.doubi88.slideshowwallpaper.preferences;

import android.content.SharedPreferences;
import android.content.res.Resources;
import android.net.Uri;
import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.Set;
import java.util.Collections;
import java.util.List;

import io.github.doubi88.slideshowwallpaper.R;
import io.github.doubi88.slideshowwallpaper.utilities.CompatibilityHelpers;

public class SharedPreferencesManager {

    private static final String PREFERENCE_KEY_ORDERING = "ordering";
    private static final String PREFERENCE_KEY_LAST_INDEX = "last_index";
    private static final String PREFERENCE_KEY_URI_LIST = "pick_images";
    private static final String PREFERENCE_KEY_URI_LIST_RANDOM = "uri_list_random";
    private static final String PREFERENCE_KEY_SECONDS_BETWEEN = "seconds";
    private static final String PREFERENCE_KEY_TOO_WIDE_IMAGES_RULE = "too_wide_images_rule";
    private static final String PREFERENCE_KEY_ANTI_ALIAS = "anti_alias";
    private static final String PREFERENCE_KEY_ANTI_ALIAS_WHILE_SCROLLING = "anti_alias_scrolling";

    public enum Ordering {
        SELECTION(0, PREFERENCE_KEY_URI_LIST) {
            @Override
            public List<Uri> sort(List<Uri> list) {
                return list;
            }
        },
        RANDOM(1, PREFERENCE_KEY_URI_LIST_RANDOM) {
            @Override
            public List<Uri> sort(List<Uri> list) {
                List<Uri> result = new ArrayList<>(list);
                Collections.shuffle(result);
                return result;
            }
        };

        private int valueListIndex;
        private String preferenceKey;

        private Ordering(int valueListIndex, String preferenceKey) {
            this.valueListIndex = valueListIndex;
            this.preferenceKey = preferenceKey;
        }

        public static Ordering forValue(String value, Resources r) {
            Ordering[] values = values();
            Ordering result = null;
            for (int i = 0; i < values.length && result == null; i++) {
                if (values[i].getValue(r).equals(value)) {
                    result = values[i];
                }
            }
            return result;
        }

        public String getDescription(Resources r) {
            return r.getStringArray(R.array.orderings)[valueListIndex];
        }

        public String getValue(Resources r) {
            return r.getStringArray(R.array.ordering_values)[valueListIndex];
        }

        public String getPreferenceKey() {
            return preferenceKey;
        }

        public abstract List<Uri> sort(List<Uri> list);
    }

    public enum TooWideImagesRule {
        SCROLL_FORWARD(0),
        SCROLL_BACKWARD(1),
        SCALE_DOWN(2),
        SCALE_UP(3),
        FACE_CROP(4);

        private int valueListIndex;

        private TooWideImagesRule(int valueListIndex) {
            this.valueListIndex = valueListIndex;
        }

        public String getDescription(Resources r) {
            return r.getStringArray(R.array.too_wide_images_rules)[valueListIndex];
        }

        public String getValue(Resources r) {
            return r.getStringArray(R.array.too_wide_images_rule_values)[valueListIndex];
        }

        public static TooWideImagesRule forValue(String value, Resources r) {
            TooWideImagesRule[] values = values();
            TooWideImagesRule result = null;
            for (int i = 0; i < values.length && result == null; i++) {
                if (values[i].getValue(r).equals(value)) {
                    result = values[i];
                }
            }
            return result;
        }
    }
    private final SharedPreferences preferences;

    public SharedPreferencesManager(@NonNull SharedPreferences preferences) {
        this.preferences = preferences;
        synchronized (preferences) {
            SharedPreferences.Editor migration = preferences.edit();
            for (Ordering ordering : Ordering.values()) {
                String key = ordering.getPreferenceKey();
                String old = preferences.getString(key, null);
                if (old != null && !old.startsWith("[")) {
                    JSONArray array = new JSONArray();
                    if (!old.isEmpty()) {
                        for (String uri : old.split(";(?=(?:content|file):/)", -1)) {
                            array.put(uri);
                        }
                    }
                    migration.putString(key, array.toString());
                }
            }
            if ("127800".equals(preferences.getString(PREFERENCE_KEY_SECONDS_BETWEEN, null))) {
                migration.putString(PREFERENCE_KEY_SECONDS_BETWEEN, "172800");
            }
            migration.apply();
        }
    }

    public Ordering getCurrentOrdering(Resources r) {
        String value = preferences.getString(PREFERENCE_KEY_ORDERING, "selection");
        Ordering ordering = Ordering.forValue(value, r);
        return ordering == null ? Ordering.SELECTION : ordering;
    }

    public List<Uri> getImageUris(@NonNull Ordering ordering) {
        String[] uris = getUriList(ordering);
        ArrayList<Uri> result = new ArrayList<>(uris.length);
        for (String uri : uris) {
            result.add(Uri.parse(uri));
        }
        return result;
    }

    public int getImageUrisCount() {
        String[] uris = getUriList(Ordering.SELECTION);
        return uris.length;
    }

    public Uri getImageUri(@NonNull int index, @NonNull Ordering ordering) {
        String[] uris = getUriList(ordering);
        return Uri.parse(uris[index]);
    }

    public boolean hasImageUri(@NonNull Uri uri) {
        List<Uri> uris = getImageUris(Ordering.SELECTION);
        return uris.contains(uri);
    }

    private String[] getUriList(Ordering ordering) {
        String list = preferences.getString(ordering.getPreferenceKey(), null);
        if (list == null) {
            return new String[0];
        }
        try {
            JSONArray array = new JSONArray(list);
            String[] uris = new String[array.length()];
            for (int i = 0; i < array.length(); i++) {
                uris[i] = array.getString(i);
            }
            return uris;
        } catch (JSONException e) {
            throw new IllegalStateException("Unreadable saved playlist", e);
        }
    }

    public List<Uri> addUris(List<Uri> uris) {
        List<Uri> list = getImageUris(Ordering.SELECTION);
        java.util.Set<Uri> known = new java.util.HashSet<>(list);
        List<Uri> added = new ArrayList<>();
        for (Uri uri : uris) {
            if (known.add(uri)) {
                added.add(uri);
            }
        }
        if (!added.isEmpty()) {
            list.addAll(added);
            saveUriLists(list);
        }
        return added;
    }

    private void saveUriLists(List<Uri> uris) {
        SharedPreferences.Editor editor = preferences.edit();
        for (Ordering ordering : Ordering.values()) {
            JSONArray array = new JSONArray();
            for (Uri uri : ordering.sort(uris)) {
                array.put(uri.toString());
            }
            editor.putString(ordering.getPreferenceKey(), array.toString());
        }
        editor.apply();
    }

    public void removeUris(Set<Uri> removed) {
        List<Uri> uris = getImageUris(Ordering.SELECTION);
        if (uris.removeAll(removed)) {
            saveUriLists(uris);
        }
    }

    public int getCurrentIndex() {
        return preferences.getInt(PREFERENCE_KEY_LAST_INDEX, 0);
    }

    public void setCurrentIndex(int index) {
        SharedPreferences.Editor editor = preferences.edit();
        editor.putInt(PREFERENCE_KEY_LAST_INDEX, index);
        editor.apply();
    }

    public boolean changesOnWake() {
        return preferences.getBoolean("change_on_wake", true);
    }

    public int getSecondsBetweenImages(Resources resources) {
        String fallback = resources.getString(R.string.default_interval_seconds);
        String stored = preferences.getString(PREFERENCE_KEY_SECONDS_BETWEEN, fallback);
        int seconds;
        try {
            seconds = Integer.parseInt(stored);
        } catch (NumberFormatException e) {
            seconds = Integer.parseInt(fallback);
        }
        return CompatibilityHelpers.getNextAvailableSecondsEntry(seconds,
                resources.getStringArray(R.array.seconds_values));
    }

    public void setSecondsBetweenImages(int value) {
        SharedPreferences.Editor editor = preferences.edit();
        editor.putString(PREFERENCE_KEY_SECONDS_BETWEEN, String.valueOf(value));
        editor.apply();
    }

    public TooWideImagesRule getTooWideImagesRule(Resources r) {
        String value = preferences.getString(PREFERENCE_KEY_TOO_WIDE_IMAGES_RULE, TooWideImagesRule.SCALE_DOWN.getValue(r));
        TooWideImagesRule rule = TooWideImagesRule.forValue(value, r);
        return rule == null ? TooWideImagesRule.SCALE_DOWN : rule;
    }

    public boolean getAntiAlias() {
        return preferences.getBoolean(PREFERENCE_KEY_ANTI_ALIAS, true);
    }

    public void setAntiAlias(boolean value) {
        SharedPreferences.Editor editor = preferences.edit();
        editor.putBoolean(PREFERENCE_KEY_ANTI_ALIAS, value);
        editor.apply();
    }

    public boolean getAntiAliasWhileScrolling() {
        return preferences.getBoolean(PREFERENCE_KEY_ANTI_ALIAS_WHILE_SCROLLING, true);
    }

    public void setAntiAliasWhileScrolling(boolean value) {
        SharedPreferences.Editor editor = preferences.edit();
        editor.putBoolean(PREFERENCE_KEY_ANTI_ALIAS_WHILE_SCROLLING, value);
        editor.apply();
    }
}
