package com.kodu16.vsie.content.misc.enemy_core;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Damage scaling must neither refill its design count nor grant free emergency braking. */
class EnemyPropulsionTest {
    @Test void zeroPartialFullAndExcessBindingsRespectDesignCount() {
        assertEquals(0, EnemyPropulsion.fraction(0, 4));
        assertEquals(0.25, EnemyPropulsion.fraction(1, 4));
        assertEquals(0.5, EnemyPropulsion.fraction(2, 4));
        assertEquals(1, EnemyPropulsion.fraction(4, 4));
        assertEquals(1, EnemyPropulsion.fraction(7, 4));
        assertEquals(0, EnemyPropulsion.fraction(4, 0));
    }
    @Test void combatAndAvoidanceUseOneScaledVectorAccelerationBudget() {
        double scale = EnemyPropulsion.fraction(1, 4);
        var change = EnemyPropulsion.boundedDelta(new Vector3d(20, 0, 0), new Vector3d(0, 10, 20),
                20 * scale, 0.05);
        assertEquals(0.25, change.length(), 1E-12);
        assertTrue(change.x < 0 && change.y > 0 && change.z > 0);
        assertEquals(new Vector3d(), EnemyPropulsion.boundedDelta(new Vector3d(20, 0, 0),
                new Vector3d(), 0, 0.05));
    }
    @Test void reducedAuthorityDoesNotAmplifySmallCorrections() {
        var change = EnemyPropulsion.boundedDelta(new Vector3d(1, 0, 0), new Vector3d(1.01, 0, 0), 20, 0.05);
        assertEquals(0.01, change.x, 1E-12);
    }

    @Test void attackAndOrbitShareTheFivefoldCeilingAfterGuidanceAndAvoidance() {
        // Reproduce both real guidance stages, including a post-smoothing avoidance correction.
        var current = new Vector3d(20, 0, 0);
        var smoothed = new Vector3d(current).add(EnemyCoreMotionLimits.velocityChange(
                current, new Vector3d(0, 0, 100), 100, 25, 0.05, true));
        smoothed.y = 3;
        var skillDelta = EnemyPropulsion.boundedDelta(current, smoothed, 100, 25, 0.05, true);
        assertEquals(5 * 5 * .05, skillDelta.length(), 1E-12);
        assertTrue(new Vector3d(current).add(skillDelta).length() <= 100);
        var ordinaryDelta = EnemyPropulsion.boundedDelta(current, smoothed, 100, 25, 0.05, false);
        assertEquals(skillDelta.length(), ordinaryDelta.length(), 1E-12);
    }

    @Test void combatRequiresThrustersAndBrakesExternalOverspeedWithinTheSameCeiling() {
        var current = new Vector3d(200, 0, 0);
        assertEquals(new Vector3d(), EnemyPropulsion.boundedDelta(
                current, new Vector3d(), 100, 0, 0.05, true));
        var delta = EnemyPropulsion.boundedDelta(current, new Vector3d(300, 300, 0), 100, 25, 0.05, true);
        assertEquals(25 * .05, delta.length(), 1E-12);
        assertTrue(new Vector3d(current).add(delta).length() < current.length());
    }
}
