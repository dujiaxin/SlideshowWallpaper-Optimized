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

final class DecodeSizing {
    private DecodeSizing() {}

    static int sampleSize(int width, int height, int targetWidth, int targetHeight,
                          boolean fitInside, long maxPixels) {
        double horizontal = (double) targetWidth / width;
        double vertical = (double) targetHeight / height;
        double scale = fitInside ? Math.min(horizontal, vertical) : Math.max(horizontal, vertical);
        int sample = 1;
        while (scale * sample * 2 <= 1) {
            sample *= 2;
        }
        while (true) {
            long sampledWidth = (width + (long) sample - 1) / sample;
            long sampledHeight = (height + (long) sample - 1) / sample;
            if (sampledWidth <= 4096 && sampledHeight <= 4096
                    && sampledWidth * sampledHeight <= maxPixels) {
                return sample;
            }
            sample *= 2;
        }
    }
}
