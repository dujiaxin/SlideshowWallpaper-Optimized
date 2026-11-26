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
package io.github.doubi88.slideshowwallpaper.utilities;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.exifinterface.media.ExifInterface;

import java.io.FileNotFoundException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.concurrent.atomic.AtomicBoolean;


public class ImageLoader {

    @NonNull
    public static ImageInfo loadThumbnail(@NonNull Uri uri, @NonNull Context context,
                                          int width, int height) throws IOException {
        Bitmap bitmap = decode(uri, context, Math.min(width, 256), Math.min(height, 256), true,
                new AtomicBoolean());
        return new ImageInfo(uri, bitmap);
    }

    @NonNull
    public static Bitmap decode(Uri uri, Context context, int targetWidth, int targetHeight,
                                boolean fitInside, AtomicBoolean cancelled) throws IOException {
        checkCancelled(cancelled);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream stream = open(context, uri, cancelled)) {
            BitmapFactory.decodeStream(stream, null, options);
        }
        checkCancelled(cancelled);
        if (options.outWidth <= 0 || options.outHeight <= 0) {
            throw new IOException("Unsupported or corrupt image");
        }

        int rotation = 0;
        boolean flipped = false;
        try (InputStream stream = open(context, uri, cancelled)) {
            ExifInterface exif = new ExifInterface(stream);
            rotation = exif.getRotationDegrees();
            flipped = exif.isFlipped();
        } catch (IOException ignored) {
            // Some decodable formats have no EXIF support.
        }
        boolean swap = rotation == 90 || rotation == 270;
        // Leave room for the displayed frame and a second allocation during EXIF transforms.
        long pixelLimit = Math.max(1L, Math.min(8_000_000L, Runtime.getRuntime().maxMemory() / 32));
        options.inSampleSize = DecodeSizing.sampleSize(
                swap ? options.outHeight : options.outWidth,
                swap ? options.outWidth : options.outHeight,
                Math.max(1, targetWidth), Math.max(1, targetHeight), fitInside, pixelLimit);
        options.inJustDecodeBounds = false;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        checkCancelled(cancelled);
        Bitmap bitmap;
        try (InputStream stream = open(context, uri, cancelled)) {
            bitmap = BitmapFactory.decodeStream(stream, null, options);
        }
        if (bitmap == null) {
            throw new IOException("Unsupported or corrupt image");
        }
        Bitmap result = null;
        try {
            checkCancelled(cancelled);
            if (rotation == 0 && !flipped) {
                result = bitmap;
            } else {
                Matrix matrix = new Matrix();
                matrix.setScale(flipped ? -1f : 1f, 1f);
                matrix.postRotate(rotation);
                result = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(),
                        matrix, true);
            }
            return result;
        } finally {
            if (bitmap != result) {
                bitmap.recycle();
            }
        }
    }

    private static InputStream open(Context context, Uri uri, AtomicBoolean cancelled)
            throws IOException {
        if (!"content".equals(uri.getScheme()) && !"file".equals(uri.getScheme())) {
            throw new IOException("Unsupported image URI");
        }
        try {
            InputStream stream = context.getContentResolver().openInputStream(uri);
            if (stream == null) {
                throw new FileNotFoundException("Image unavailable");
            }
            return new FilterInputStream(stream) {
                @Override
                public int read() throws IOException {
                    checkCancelled(cancelled);
                    return super.read();
                }

                @Override
                public int read(byte[] bytes, int offset, int length) throws IOException {
                    checkCancelled(cancelled);
                    return super.read(bytes, offset, length);
                }

                @Override
                public long skip(long bytes) throws IOException {
                    checkCancelled(cancelled);
                    return super.skip(bytes);
                }
            };
        } catch (SecurityException | IllegalArgumentException e) {
            throw new IOException("Image unavailable", e);
        }
    }

    private static void checkCancelled(AtomicBoolean cancelled) throws InterruptedIOException {
        if (cancelled.get() || Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException();
        }
    }

    public static float calculateScaleFactorToFit(Bitmap bitmap, int screenWidth, int screenHeight, boolean both) {
        float scale = 0;
        if (both) {
            scale = Math.min((float) screenWidth / (float) bitmap.getWidth(), (float) screenHeight / (float) bitmap.getHeight());
        } else {
            scale = Math.max((float) screenWidth / (float) bitmap.getWidth(), (float) screenHeight / (float) bitmap.getHeight());
        }
        return scale;
    }
    public static Matrix calculateMatrixScaleToFit(Bitmap bitmap, int screenWidth, int screenHeight, boolean both) {
        Matrix result = new Matrix();

        float scale = calculateScaleFactorToFit(bitmap, screenWidth, screenHeight, both);
        float yTranslate = 0;
        if (screenHeight > (bitmap.getHeight() * scale)) {
            yTranslate = (screenHeight - bitmap.getHeight() * scale) / 2f;
        }
        float xTranslate = 0;
        if (screenWidth > (bitmap.getWidth() * scale)) {
            xTranslate = (screenWidth - bitmap.getWidth() * scale) / 2f;
        }

        result.setScale(scale, scale);
        result.postTranslate(xTranslate, yTranslate);
        return result;
    }
}
