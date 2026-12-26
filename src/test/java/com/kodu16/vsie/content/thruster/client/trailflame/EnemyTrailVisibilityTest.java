package com.kodu16.vsie.content.thruster.client.trailflame;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Short clipped trails retain bright interior rings and distant exhausts retain visible pixel coverage. */
class EnemyTrailVisibilityTest {
    @Test void wreckStateStopsEmissionWithoutUsingEngineThrottle() {
        assertTrue(EnemyTrailVisibility.mayEmit(false, 10));
        assertFalse(EnemyTrailVisibility.mayEmit(true, 10));
        assertFalse(EnemyTrailVisibility.mayEmit(false, 0));
    }
    @Test void lowDemandKeepsAnActiveTrailVisibleAndShutdownDoesNotCreateNewBrightness() {
        assertEquals(0, EnemyTrailVisibility.sampleOpacity(0));
        assertTrue(EnemyTrailVisibility.sampleOpacity(.0001f) >= .5f);
        assertEquals(0, EnemyTrailVisibility.spatialOpacity(0));
        assertEquals(0, EnemyTrailVisibility.spatialOpacity(1));
        assertEquals(1, EnemyTrailVisibility.spatialOpacity(.5f));
    }
    @Test void nearbyNozzleWidthIsPhysicalAndFarNozzleCoversAtLeastOneAndAHalfPixels() {
        assertEquals(.375f, EnemyTrailVisibility.radius(.375f, 10, 1.4, 1080));
        double far = EnemyTrailVisibility.radius(.375f, 2000, 1.4, 1080);
        assertTrue(2 * far * (1.4 * 1080 / 2) / 2000 >= 1.5 - 1E-6);
    }
}
