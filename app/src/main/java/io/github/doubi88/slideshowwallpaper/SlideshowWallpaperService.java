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
package io.github.doubi88.slideshowwallpaper;

import android.app.WallpaperColors;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.wallpaper.WallpaperService;
import android.util.Log;
import android.view.SurfaceHolder;

import androidx.annotation.RequiresApi;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.doubi88.slideshowwallpaper.preferences.SharedPreferencesManager;
import io.github.doubi88.slideshowwallpaper.preferences.SharedPreferencesManager.TooWideImagesRule;
import io.github.doubi88.slideshowwallpaper.utilities.CompatibilityHelpers;
import io.github.doubi88.slideshowwallpaper.utilities.ImageLoader;

public class SlideshowWallpaperService extends WallpaperService {
    private static final String TAG = "SlideshowWallpaper";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();

    @Override
    public Engine onCreateEngine() {
        return new SlideshowWallpaperEngine();
    }

    @Override
    public void onDestroy() {
        decoder.shutdownNow();
        super.onDestroy();
    }

    private class SlideshowWallpaperEngine extends Engine {
        // Engine callbacks, bitmap ownership, and scheduling all run on the main looper.
        private final SharedPreferences prefs = getSharedPreferences(
                getPackageName() + "_preferences", MODE_PRIVATE);
        private final SharedPreferencesManager manager = new SharedPreferencesManager(prefs);
        private final SharedPreferences.OnSharedPreferenceChangeListener preferenceListener =
                (preferences, key) -> {
                    if (!"last_index".equals(key)) {
                        invalidateFrame();
                    }
                };
        private final Runnable advance = () -> requestFrame(true);
        private final Paint imagePaint = new Paint();
        private AtomicBoolean pending;
        private Bitmap frame;
        private Uri shownUri;
        private WallpaperColors colors;
        private boolean visible;
        private boolean surfaceReady;
        private boolean destroyed;
        private boolean reload = true;
        private int width;
        private int height;
        private float xOffset;

        @Override
        public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            prefs.registerOnSharedPreferenceChangeListener(preferenceListener);
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            super.onSurfaceChanged(holder, format, width, height);
            this.width = width;
            this.height = height;
            surfaceReady = width > 0 && height > 0;
            invalidateFrame();
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder holder) {
            surfaceReady = false;
            suspend();
            reload = true;
            frame = null;
            colors = null;
            super.onSurfaceDestroyed(holder);
        }

        @Override
        public void onVisibilityChanged(boolean visible) {
            super.onVisibilityChanged(visible);
            this.visible = visible;
            if (active()) {
                draw();
                if (reload || frame == null) {
                    requestFrame(false);
                } else if (manager.getImageUrisCount() > 1) {
                    schedule();
                }
            } else {
                suspend();
            }
        }

        @Override
        public void onDestroy() {
            destroyed = true;
            suspend();
            prefs.unregisterOnSharedPreferenceChangeListener(preferenceListener);
            frame = null;
            colors = null;
            super.onDestroy();
        }

        private boolean active() {
            return visible && surfaceReady && !destroyed;
        }

        private void suspend() {
            main.removeCallbacks(advance);
            if (pending != null) {
                pending.set(true);
            }
        }

        private void invalidateFrame() {
            suspend();
            reload = true;
            requestFrame(false);
        }

        private void schedule() {
            main.removeCallbacks(advance);
            if (active()) {
                int seconds;
                try {
                    seconds = CompatibilityHelpers.getNextAvailableSecondsEntry(
                            manager.getSecondsBetweenImages(),
                            getResources().getStringArray(R.array.seconds_values));
                } catch (NumberFormatException e) {
                    seconds = 15;
                }
                main.postDelayed(advance, SlideshowTiming.delayMillis(seconds));
            }
        }

        private void requestFrame(boolean next) {
            if (!active() || pending != null) {
                return;
            }
            main.removeCallbacks(advance);
            List<Uri> images = manager.getImageUris(manager.getCurrentOrdering(getResources()));
            if (images.isEmpty()) {
                reload = false;
                setFrame(null, null, null);
                return;
            }
            int index = shownUri == null ? -1 : images.indexOf(shownUri);
            int start = SlideshowTiming.startIndex(index, manager.getCurrentIndex(),
                    images.size(), next);
            int targetWidth = width;
            int targetHeight = height;
            boolean fitInside = manager.getTooWideImagesRule(getResources()) == TooWideImagesRule.SCALE_DOWN;
            AtomicBoolean cancelled = new AtomicBoolean();
            pending = cancelled;
            // The worker uses only the captured request. Each engine has at most one queued decode.
            decoder.execute(() -> {
                Bitmap bitmap = null;
                WallpaperColors palette = null;
                int selected = start;
                for (int attempts = 0; attempts < images.size() && !cancelled.get(); attempts++) {
                    selected = (int) ((start + (long) attempts) % images.size());
                    try {
                        bitmap = ImageLoader.decode(images.get(selected), SlideshowWallpaperService.this,
                                targetWidth, targetHeight, fitInside, cancelled);
                        break;
                    } catch (IOException | RuntimeException e) {
                        if (!cancelled.get()) {
                            Log.w(TAG, "Skipping an unreadable wallpaper image");
                        }
                    }
                }
                if (bitmap != null && !cancelled.get() && Build.VERSION.SDK_INT >= 27) {
                    try {
                        palette = WallpaperColors.fromBitmap(bitmap);
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Unable to compute wallpaper colors", e);
                    }
                }
                Bitmap result = bitmap;
                WallpaperColors resultColors = palette;
                int resultIndex = selected;
                main.post(() -> {
                    pending = null;
                    if (cancelled.get() || !active()) {
                        if (result != null) {
                            result.recycle();
                        }
                        if (active() && (reload || frame == null)) {
                            requestFrame(false);
                        } else if (active() && manager.getImageUrisCount() > 1) {
                            schedule();
                        }
                        return;
                    }
                    reload = false;
                    if (result != null) {
                        if (!isPreview()) {
                            manager.setCurrentIndex(resultIndex);
                        }
                        setFrame(images.get(resultIndex), result, resultColors);
                    } else if (!images.contains(shownUri)) {
                        setFrame(null, null, null);
                    }
                    // Avoid reopening a valid single image every interval.
                    if (images.size() > 1 || result == null) {
                        schedule();
                    }
                });
            });
        }

        private void setFrame(Uri uri, Bitmap bitmap, WallpaperColors palette) {
            Uri previous = shownUri;
            shownUri = uri;
            frame = bitmap;
            colors = palette;
            draw();
            if (Build.VERSION.SDK_INT >= 27 && !java.util.Objects.equals(previous, uri)) {
                notifyColorsChanged();
            }
        }

        @RequiresApi(27)
        @Override
        public WallpaperColors onComputeColors() {
            return colors;
        }

        @Override
        public void onOffsetsChanged(float xOffset, float yOffset, float xOffsetStep,
                                     float yOffsetStep, int xPixelOffset, int yPixelOffset) {
            this.xOffset = xOffset;
            TooWideImagesRule rule = manager.getTooWideImagesRule(getResources());
            if (frame != null && (rule == TooWideImagesRule.SCROLL_FORWARD
                    || rule == TooWideImagesRule.SCROLL_BACKWARD)) {
                draw();
            }
        }

        private void draw() {
            if (!active()) {
                return;
            }
            SurfaceHolder holder = getSurfaceHolder();
            try {
                Canvas canvas = holder.lockCanvas();
                if (canvas == null) {
                    return;
                }
                try {
                    canvas.drawColor(Color.BLACK);
                    if (frame == null) {
                        return;
                    }
                    TooWideImagesRule rule = manager.getTooWideImagesRule(getResources());
                    boolean fit = rule == TooWideImagesRule.SCALE_DOWN;
                    float offset = rule == TooWideImagesRule.SCALE_UP ? .5f : xOffset;
                    if (rule == TooWideImagesRule.SCROLL_BACKWARD) {
                        offset = 1f - xOffset;
                    }
                    offset = Math.max(0f, Math.min(1f, offset));
                    float scale = ImageLoader.calculateScaleFactorToFit(frame, width, height, fit);
                    boolean filter = manager.getAntiAlias()
                            && (xOffset == 0f || xOffset == 1f || manager.getAntiAliasWhileScrolling());
                    imagePaint.setFilterBitmap(filter);
                    imagePaint.setAntiAlias(filter);
                    canvas.translate(-offset * Math.max(0f, frame.getWidth() * scale - width), 0f);
                    canvas.drawBitmap(frame, ImageLoader.calculateMatrixScaleToFit(
                            frame, width, height, fit), imagePaint);
                } finally {
                    holder.unlockCanvasAndPost(canvas);
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "Wallpaper surface became unavailable", e);
            }
        }
    }
}
