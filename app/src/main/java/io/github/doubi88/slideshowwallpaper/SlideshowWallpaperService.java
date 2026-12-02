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
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.service.wallpaper.WallpaperService;
import android.util.Log;
import android.view.SurfaceHolder;

import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.doubi88.slideshowwallpaper.preferences.SharedPreferencesManager;
import io.github.doubi88.slideshowwallpaper.preferences.SharedPreferencesManager.TooWideImagesRule;
import io.github.doubi88.slideshowwallpaper.utilities.ImageLoader;

public class SlideshowWallpaperService extends WallpaperService {
    private static final String TAG = "SlideshowWallpaper";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();

    private final Set<SlideshowWallpaperEngine> engines = new HashSet<>();
    private boolean screenOn;
    private long wakeGeneration;
    private long appliedWakeGeneration;
    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            boolean awake = Intent.ACTION_SCREEN_ON.equals(intent.getAction());
            if (awake == screenOn) {
                return;
            }
            screenOn = awake;
            if (awake) {
                wakeGeneration++;
            }
            for (SlideshowWallpaperEngine engine : engines) {
                engine.updatePlayback();
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        screenOn = ((PowerManager) getSystemService(POWER_SERVICE)).isInteractive();
        IntentFilter screenEvents = new IntentFilter(Intent.ACTION_SCREEN_ON);
        screenEvents.addAction(Intent.ACTION_SCREEN_OFF);
        ContextCompat.registerReceiver(this, screenReceiver, screenEvents,
                ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @Override
    public Engine onCreateEngine() {
        return new SlideshowWallpaperEngine();
    }

    @Override
    public void onDestroy() {
        unregisterReceiver(screenReceiver);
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
                    if ("change_on_wake".equals(key)) {
                        renderedWakeGeneration = wakeGeneration;
                    }
                    if (!"last_index".equals(key)) {
                        invalidateFrame();
                    }
                };
        private final Runnable advance = () -> requestFrame(true);
        private final Paint imagePaint = new Paint();
        private AtomicBoolean pending;
        private Bitmap frame;
        private Matrix faceCrop;
        private Uri shownUri;
        private WallpaperColors colors;
        private boolean visible;
        private boolean surfaceReady;
        private boolean destroyed;
        private boolean reload = true;
        private long renderedWakeGeneration;
        private int width;
        private int height;
        private float xOffset;

        @Override
        public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            prefs.registerOnSharedPreferenceChangeListener(preferenceListener);
            engines.add(this);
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
            faceCrop = null;
            colors = null;
            super.onSurfaceDestroyed(holder);
        }

        @Override
        public void onVisibilityChanged(boolean visible) {
            super.onVisibilityChanged(visible);
            this.visible = visible;
            updatePlayback();
        }

        private void updatePlayback() {
            if (!active()) {
                suspend();
                return;
            }
            draw();
            if (reload || frame == null || needsWakeFrame()) {
                requestFrame(false);
            } else if (manager.getImageUrisCount() > 1) {
                schedule();
            }
        }

        private boolean needsWakeFrame() {
            return !isPreview() && manager.changesOnWake() && renderedWakeGeneration != wakeGeneration;
        }

        @Override
        public void onDestroy() {
            destroyed = true;
            engines.remove(this);
            suspend();
            prefs.unregisterOnSharedPreferenceChangeListener(preferenceListener);
            frame = null;
            faceCrop = null;
            colors = null;
            super.onDestroy();
        }

        private boolean active() {
            return visible && surfaceReady && screenOn && !destroyed;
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
            if (active() && !manager.changesOnWake()) {
                int seconds = manager.getSecondsBetweenImages(getResources());
                main.postDelayed(advance, SlideshowTiming.delayMillis(seconds));
            }
        }

        private void requestFrame(boolean next) {
            if (!active() || pending != null) {
                return;
            }
            main.removeCallbacks(advance);
            List<Uri> images = manager.getImageUris(manager.getCurrentOrdering(getResources()));
            long requestedWake = needsWakeFrame() ? wakeGeneration : 0;
            if (images.isEmpty()) {
                renderedWakeGeneration = wakeGeneration;
                reload = false;
                setFrame(null, null, null, null);
                return;
            }
            if (requestedWake != 0 && !reload && frame != null && images.size() == 1
                    && images.get(0).equals(shownUri)) {
                renderedWakeGeneration = requestedWake;
                appliedWakeGeneration = requestedWake;
                return;
            }
            int index = shownUri == null ? -1 : images.indexOf(shownUri);
            int savedIndex = manager.getCurrentIndex();
            int start = requestedWake == 0
                    ? SlideshowTiming.startIndex(index, savedIndex, images.size(), next)
                    : SlideshowTiming.startIndex(-1, savedIndex, images.size(),
                            requestedWake != appliedWakeGeneration);
            int targetWidth = width;
            int targetHeight = height;
            TooWideImagesRule displayRule = manager.getTooWideImagesRule(getResources());
            boolean fitInside = displayRule == TooWideImagesRule.SCALE_DOWN;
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
                Matrix crop = null;
                if (bitmap != null && !cancelled.get() && displayRule == TooWideImagesRule.FACE_CROP) {
                    try {
                        crop = FaceCrop.createMatrix(bitmap, targetWidth, targetHeight);
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Unable to analyze faces for wallpaper crop", e);
                    }
                }
                Matrix resultCrop = crop;
                Bitmap result = bitmap;
                WallpaperColors resultColors = palette;
                int resultIndex = selected;
                main.post(() -> {
                    pending = null;
                    if (cancelled.get() || !active()) {
                        if (result != null) {
                            result.recycle();
                        }
                        updatePlayback();
                        return;
                    }
                    reload = false;
                    if (requestedWake != 0) {
                        renderedWakeGeneration = requestedWake;
                        appliedWakeGeneration = requestedWake;
                    }
                    if (result != null) {
                        if (!isPreview()) {
                            manager.setCurrentIndex(resultIndex);
                        }
                        setFrame(images.get(resultIndex), result, resultColors, resultCrop);
                    } else if (!images.contains(shownUri)) {
                        setFrame(null, null, null, null);
                    }
                    if (needsWakeFrame()) {
                        requestFrame(false);
                    } else if (images.size() > 1 || result == null) {
                        schedule();
                    }
                });
            });
        }

        private void setFrame(Uri uri, Bitmap bitmap, WallpaperColors palette, Matrix crop) {
            Uri previous = shownUri;
            shownUri = uri;
            frame = bitmap;
            faceCrop = crop;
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
                    float offset = rule == TooWideImagesRule.SCALE_UP
                            || rule == TooWideImagesRule.FACE_CROP ? .5f : xOffset;
                    if (rule == TooWideImagesRule.SCROLL_BACKWARD) {
                        offset = 1f - xOffset;
                    }
                    offset = Math.max(0f, Math.min(1f, offset));
                    float scale = ImageLoader.calculateScaleFactorToFit(frame, width, height, fit);
                    boolean filter = manager.getAntiAlias()
                            && (xOffset == 0f || xOffset == 1f || manager.getAntiAliasWhileScrolling());
                    imagePaint.setFilterBitmap(filter);
                    imagePaint.setAntiAlias(filter);
                    if (rule == TooWideImagesRule.FACE_CROP && faceCrop != null) {
                        canvas.drawBitmap(frame, faceCrop, imagePaint);
                        return;
                    }
                    canvas.translate(-offset * Math.max(0f, frame.getWidth() * scale - width),
                            rule == TooWideImagesRule.FACE_CROP
                                    ? -.5f * Math.max(0f, frame.getHeight() * scale - height) : 0f);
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
