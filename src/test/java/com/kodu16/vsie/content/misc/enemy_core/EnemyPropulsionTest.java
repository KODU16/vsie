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
}
