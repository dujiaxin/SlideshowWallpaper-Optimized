package io.github.doubi88.slideshowwallpaper;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class FaceCropTest {
    private static final float TOLERANCE = .001f;

    @Test
    public void centersAnOffCenterSubjectWhenThereIsRoomToPan() {
        assertEquals(-650, FaceCrop.position(500, 1200, 820, 980), TOLERANCE);
    }

    @Test
    public void clampsToPhotoEdgesForSubjectsNearTheEdge() {
        assertEquals(0, FaceCrop.position(500, 1200, 0, 200), TOLERANCE);
        assertEquals(-700, FaceCrop.position(500, 1200, 1000, 1200), TOLERANCE);
    }

    @Test
    public void retainsCoverScaleForASingleSubject() {
        assertEquals(1, FaceCrop.chooseScale(1, .45f, 500, 900, 200, 400), TOLERANCE);
    }

    @Test
    public void easesBackToFitAGroupThatWouldBeCutOff() {
        assertEquals(.625f, FaceCrop.chooseScale(1, .45f, 500, 900, 800, 400), TOLERANCE);
        assertEquals(200, FaceCrop.position(900, 500, 80, 300), TOLERANCE);
    }
}
