package io.github.doubi88.slideshowwallpaper.utilities;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class DecodeSizingTest {
    @Test
    public void keepsOnePlusSizedPortraitAtFullResolution() {
        assertEquals(1, DecodeSizing.sampleSize(1264, 2780, 1264, 2780, true, 8_000_000));
    }

    @Test
    public void samplesLargePortraitForTheActualSurface() {
        assertEquals(4, DecodeSizing.sampleSize(5056, 11120, 1264, 2780, true, 8_000_000));
        assertEquals(2, DecodeSizing.sampleSize(4000, 8000, 1500, 3200, true, 8_000_000));
    }

    @Test
    public void distinguishesFittingAndFillingTheSurface() {
        assertEquals(4, DecodeSizing.sampleSize(4000, 1000, 1000, 1000, true, 8_000_000));
        assertEquals(1, DecodeSizing.sampleSize(4000, 1000, 1000, 1000, false, 8_000_000));
    }

    @Test
    public void capsPanoramaDimensionsAndRestrictsDecodedPixels() {
        assertEquals(32, DecodeSizing.sampleSize(100_000, 100, 1264, 2780, false, 8_000_000));
        int sample = DecodeSizing.sampleSize(16000, 16000, 1264, 2780, false, 1_000_000);
        long side = (16000 + sample - 1) / sample;
        assertTrue(side * side <= 1_000_000);
    }
}
