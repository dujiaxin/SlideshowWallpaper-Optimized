package io.github.doubi88.slideshowwallpaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import androidx.preference.Preference;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import io.github.doubi88.slideshowwallpaper.preferences.SharedPreferencesManager;
import io.github.doubi88.slideshowwallpaper.preferences.SharedPreferencesManager.Ordering;
import java.util.Arrays;
import java.util.Collections;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.doubi88.slideshowwallpaper.utilities.ImageLoader;
import io.github.doubi88.slideshowwallpaper.preferences.WallpaperPreferencesActivity;
import io.github.doubi88.slideshowwallpaper.preferences.WallpaperPreferencesFragment;
import io.github.doubi88.slideshowwallpaper.preferences.imageList.ImageListActivity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class WallpaperInstrumentedTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test
    public void upgradesLegacyPlaylistsPreservingOrderAndIndex() {
        android.content.SharedPreferences prefs = context.getSharedPreferences("playlist-test", 0);
        Uri first = Uri.parse("content://photos/a;b");
        Uri second = Uri.parse("content://photos/c");
        prefs.edit().clear()
                .putString("pick_images", first + ";" + second)
                .putString("uri_list_random", second + ";" + first)
                .putString("seconds", "127800")
                .putInt("last_index", 1).commit();
        SharedPreferencesManager manager = new SharedPreferencesManager(prefs);
        assertEquals(Arrays.asList(first, second), manager.getImageUris(Ordering.SELECTION));
        assertEquals(Arrays.asList(second, first), manager.getImageUris(Ordering.RANDOM));
        assertEquals(1, manager.getCurrentIndex());
        assertEquals(48 * 3600, manager.getSecondsBetweenImages(context.getResources()));
        Uri third = Uri.parse("content://photos/x;content://embedded");
        manager.addUris(Arrays.asList(third, first));
        manager.removeUris(Collections.singleton(second));
        SharedPreferencesManager reopened = new SharedPreferencesManager(prefs);
        assertEquals(Arrays.asList(first, third), reopened.getImageUris(Ordering.SELECTION));
    }

    @Test
    public void hasSeparateInstallationIdentity() {
        assertEquals("io.github.dujiaxin.slideshowwallpaper", context.getPackageName());
    }

    @Test
    public void photosPreferenceOpensTheForkActivity() {
        try (ActivityScenario<WallpaperPreferencesActivity> scenario =
                     ActivityScenario.launch(WallpaperPreferencesActivity.class)) {
            scenario.onActivity(activity -> {
                WallpaperPreferencesFragment fragment = (WallpaperPreferencesFragment)
                        activity.getSupportFragmentManager().findFragmentById(R.id.content);
                Preference photos = fragment.findPreference(activity.getString(
                        R.string.preference_add_images_key));
                assertEquals(context.getPackageName(), photos.getIntent().getComponent().getPackageName());
                assertEquals(ImageListActivity.class.getName(),
                        photos.getIntent().getComponent().getClassName());
            });
        }
    }

    @Test
    public void decodesWithoutProviderSizeMetadata() throws IOException {
        File image = File.createTempFile("wallpaper", ".png", context.getCacheDir());
        Bitmap original = Bitmap.createBitmap(512, 256, Bitmap.Config.ARGB_8888);
        try {
            try (FileOutputStream output = new FileOutputStream(image)) {
                assertTrue(original.compress(Bitmap.CompressFormat.PNG, 100, output));
            }
            Bitmap result = ImageLoader.decode(Uri.fromFile(image), context,
                    128, 128, true, new AtomicBoolean());
            try {
                assertEquals(128, result.getWidth());
                assertEquals(64, result.getHeight());
            } finally {
                result.recycle();
            }
        } finally {
            original.recycle();
            image.delete();
        }
    }

    @Test
    public void rejectsCorruptMissingAndCancelledImages() throws IOException {
        File image = File.createTempFile("wallpaper", ".jpg", context.getCacheDir());
        Uri uri = Uri.fromFile(image);
        try {
            assertThrows(IOException.class, () -> ImageLoader.decode(
                    uri, context, 128, 128, true, new AtomicBoolean()));
        } finally {
            image.delete();
        }
        assertThrows(IOException.class, () -> ImageLoader.decode(
                uri, context, 128, 128, true, new AtomicBoolean()));
        assertThrows(InterruptedIOException.class, () -> ImageLoader.decode(
                uri, context, 128, 128, true, new AtomicBoolean(true)));
    }
}
