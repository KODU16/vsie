package com.kodu16.vsie.content.misc.enemy_cannon;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Bound ribbon history across charge settings without launching the game. */
class EnemyCannonTrailPolicyTest {
    @Test void normalChargeProducesAShortReadableRibbon() {
        double lifetime = EnemyCannonTrailPolicy.lifetimeSeconds(7);
        assertEquals(24, lifetime * 7 * 20, 1E-5);
    }
    @Test void slowAndFastRoundsCannotCreateUnboundedHistory() {
        for (double speed : new double[] {0.1, 1, 7, 32, 64, 10000}) {
            float life = EnemyCannonTrailPolicy.lifetimeSeconds(speed);
            assertTrue(life >= 0.05F && life <= 0.20F);
        }
        assertEquals(0.05F, EnemyCannonTrailPolicy.lifetimeSeconds(Double.NaN));
        assertEquals(0.05F, EnemyCannonTrailPolicy.lifetimeSeconds(Double.POSITIVE_INFINITY));
        assertEquals(0.05F, EnemyCannonTrailPolicy.lifetimeSeconds(0));
    }
}
