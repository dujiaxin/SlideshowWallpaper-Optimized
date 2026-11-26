package io.github.doubi88.slideshowwallpaper;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SlideshowTimingTest {
    @Test
    public void schedulesSecondsInMillisecondsAndClampsInvalidIntervals() {
        assertEquals(15_000L, SlideshowTiming.delayMillis(15));
        assertEquals(1_000L, SlideshowTiming.delayMillis(0));
        assertEquals(2_147_483_647_000L, SlideshowTiming.delayMillis(Integer.MAX_VALUE));
    }

    @Test
    public void restoresAndAdvancesWithinTheCurrentList() {
        assertEquals(0, SlideshowTiming.startIndex(-1, -3, 4, false));
        assertEquals(1, SlideshowTiming.startIndex(-1, 9, 4, false));
        assertEquals(2, SlideshowTiming.startIndex(-1, 9, 4, true));
        assertEquals(2, SlideshowTiming.startIndex(2, 0, 4, false));
        assertEquals(3, SlideshowTiming.startIndex(2, 0, 4, true));
        assertEquals(0, SlideshowTiming.startIndex(3, 0, 4, true));
    }
}
