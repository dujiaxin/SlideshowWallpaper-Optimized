// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.doubi88.slideshowwallpaper;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.FaceDetector;

final class FaceCrop {
    private FaceCrop() {}

    static Matrix createMatrix(Bitmap photo, int width, int height) {
        RectF faces = detectFaces(photo);
        float cover = Math.max((float) width / photo.getWidth(), (float) height / photo.getHeight());
        float contain = Math.min((float) width / photo.getWidth(), (float) height / photo.getHeight());
        float scale = faces == null ? cover
                : chooseScale(cover, contain, width, height, faces.width(), faces.height());

        Matrix matrix = new Matrix();
        matrix.setScale(scale, scale);
        matrix.postTranslate(
                position(width, photo.getWidth() * scale,
                        faces == null ? 0 : faces.left * scale,
                        faces == null ? photo.getWidth() * scale : faces.right * scale),
                position(height, photo.getHeight() * scale,
                        faces == null ? 0 : faces.top * scale,
                        faces == null ? photo.getHeight() * scale : faces.bottom * scale));
        return matrix;
    }

    static float chooseScale(float cover, float contain, float width, float height,
                             float subjectWidth, float subjectHeight) {
        // Ease back toward fitting the whole image when a group spans the frame.
        return Math.max(contain, Math.min(cover,
                Math.min(width / subjectWidth, height / subjectHeight)));
    }

    static float position(float surface, float image, float subjectStart, float subjectEnd) {
        if (image <= surface) {
            return (surface - image) / 2;
        }
        float centered = (surface - subjectStart - subjectEnd) / 2;
        return Math.max(surface - image, Math.min(0, centered));
    }

    private static RectF detectFaces(Bitmap photo) {
        float sampleScale = Math.min(1f, 640f / Math.max(photo.getWidth(), photo.getHeight()));
        int sampleWidth = Math.round(photo.getWidth() * sampleScale) & ~1;
        int sampleHeight = Math.round(photo.getHeight() * sampleScale);
        if (sampleWidth < 32 || sampleHeight < 32) {
            return null;
        }

        Bitmap sample = Bitmap.createBitmap(sampleWidth, sampleHeight, Bitmap.Config.RGB_565);
        try {
            new Canvas(sample).drawBitmap(photo, null, new Rect(0, 0, sampleWidth, sampleHeight),
                    new Paint(Paint.FILTER_BITMAP_FLAG));
            FaceDetector.Face[] found = new FaceDetector.Face[16];
            int count = new FaceDetector(sampleWidth, sampleHeight, found.length)
                    .findFaces(sample, found);
            RectF subjects = new RectF();
            PointF eyes = new PointF();
            for (int i = 0; i < count; i++) {
                FaceDetector.Face face = found[i];
                if (face.confidence() < FaceDetector.Face.CONFIDENCE_THRESHOLD) {
                    continue;
                }
                face.getMidPoint(eyes);
                float span = face.eyesDistance();
                if (!(span > 0)) {
                    continue;
                }
                // Keep space around the head and more room below the eyes for the shoulders.
                subjects.union(Math.max(0, eyes.x - 1.5f * span),
                        Math.max(0, eyes.y - 1.3f * span),
                        Math.min(sampleWidth, eyes.x + 1.5f * span),
                        Math.min(sampleHeight, eyes.y + 2.1f * span));
            }
            if (subjects.isEmpty()) {
                return null;
            }
            float x = (float) photo.getWidth() / sampleWidth;
            float y = (float) photo.getHeight() / sampleHeight;
            return new RectF(subjects.left * x, subjects.top * y,
                    subjects.right * x, subjects.bottom * y);
        } finally {
            sample.recycle();
        }
    }
}
