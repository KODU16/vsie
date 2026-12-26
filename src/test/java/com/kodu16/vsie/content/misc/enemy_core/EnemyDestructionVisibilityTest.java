package com.kodu16.vsie.content.misc.enemy_core;

import com.kodu16.vsie.content.misc.enemy_core.client.EnemyDestructionVisibility;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Projection checks use the actual footprint policy without starting a renderer. */
class EnemyDestructionVisibilityTest {
    @Test void particleOffsetsAndSizesShareTheSameDistanceScale() {
        var direction = new org.joml.Vector3d(1, 2, 3).normalize();
        double nearRadius = EnemyDestructionVisibility.radius(2, 20, 1.5, 1080);
        double farRadius = EnemyDestructionVisibility.radius(2, 4096, 1.5, 1080);
        var near = EnemyDestructionVisibility.sample(direction, .8, .2, nearRadius);
        var far = EnemyDestructionVisibility.sample(direction, .8, .2, farRadius);
        double scale = farRadius / nearRadius;
        assertTrue(scale > 1);
        assertEquals(scale, far.offset().length() / near.offset().length(), 1E-9);
        assertEquals(scale, far.particleRadius() / near.particleRadius(), 1E-9);
        assertEquals(1, direction.length(), 1E-9);
    }

    @Test void separateObserversProduceIndependentCloudFootprints() {
        double close = EnemyDestructionVisibility.radius(2, 100, 1.5, 1080);
        double distant = EnemyDestructionVisibility.radius(2, 4000, .8, 2160);
        assertTrue(distant > close);
        assertTrue(close * 1.5 * 1080 / 100 > 32);
        assertEquals(32, distant * .8 * 2160 / 4000, 1E-9);
    }

    @Test void nearbyFlashUsesTheEnlargedPhysicalRadius() {
        assertEquals(27, EnemyDestructionVisibility.radius(20, 100, 1.5, 1080), 1E-9);
    }

    @Test void distantFlashRetainsItsScreenSizeAcrossFovAndResolution() {
        for (double projection : new double[]{.7, 1, 2.5}) for (int height : new int[]{720, 1080, 2160}) {
            double radius = EnemyDestructionVisibility.radius(2, 4096, projection, height);
            assertTrue(radius * projection * height / 4096 >= 32 - 1E-9);
        }
    }
}
