package com.kodu16.vsie.content.misc.enemy_core;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Cruise/pursuit transitions must not leak the maximum speed into ordinary flight. */
class EnemyPursuitSpeedTest {
    @Test void nearbyTargetsUseNormalSpeedAndDistantTargetsAllowTheMaximum() {
        assertFalse(EnemyPursuitSpeed.requiresPursuit(64, 64, false));
        assertTrue(EnemyPursuitSpeed.requiresPursuit(80, 64, false));
        assertEquals(8, EnemyPursuitSpeed.speedLimit(8, 128, false));
        assertEquals(128, EnemyPursuitSpeed.speedLimit(8, 128, true));
    }

    @Test void hysteresisKeepsTheModeStableNearTheEntryBoundaryThenReleasesIt() {
        assertFalse(EnemyPursuitSpeed.requiresPursuit(70, 64, false));
        assertTrue(EnemyPursuitSpeed.requiresPursuit(70, 64, true));
        assertFalse(EnemyPursuitSpeed.requiresPursuit(66, 64, true));
        assertFalse(EnemyPursuitSpeed.requiresPursuit(66, 64, false));
    }

    @Test void equalSpeedsPreserveLegacyBehaviorAndAnInvalidMaximumCannotLowerCruiseSpeed() {
        assertEquals(16, EnemyPursuitSpeed.speedLimit(16, 16, false));
        assertEquals(16, EnemyPursuitSpeed.speedLimit(16, 16, true));
        assertEquals(16, EnemyPursuitSpeed.speedLimit(16, 4, true));
    }

    @Test void combinedTargetMotionAndNavigationCannotExceedTheSelectedModeLimit() {
        // Replay the production world-speed limiter with an over-fast moving target.
        for (boolean pursuing : new boolean[] {false, true}) {
            double limit = EnemyPursuitSpeed.speedLimit(8, 128, pursuing);
            var velocity = new Vector3d();
            for (int tick = 0; tick < 200; tick++) {
                velocity.add(EnemyCoreMotionLimits.velocityChange(velocity, new Vector3d(1000, 0, 0),
                        limit, 20, 0.05, false));
                assertTrue(velocity.length() <= limit + 1E-8);
            }
            assertEquals(limit, velocity.length(), 1E-8);
        }
    }
}
