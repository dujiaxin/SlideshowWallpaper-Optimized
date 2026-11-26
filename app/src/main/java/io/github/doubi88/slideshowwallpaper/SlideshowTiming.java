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

final class SlideshowTiming {
    private SlideshowTiming() {}

    static long delayMillis(int seconds) {
        return Math.max(1, seconds) * 1000L;
    }

    static int startIndex(int shownIndex, int savedIndex, int count, boolean advance) {
        if (shownIndex < 0) {
            return Math.max(0, savedIndex) % count;
        }
        return advance ? (shownIndex + 1) % count : shownIndex;
    }
}
