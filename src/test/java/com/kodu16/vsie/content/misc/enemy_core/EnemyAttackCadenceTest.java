package com.kodu16.vsie.content.misc.enemy_core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Replay the logged RETURNING -> ORBITING -> immediate AIMING cycle without a game world. */
class EnemyAttackCadenceTest {
    @Test void repeatedPassesLeaveARealOrbitIntervalEvenWhenWeaponsAreReady() {
        var cadence = new EnemyAttackCadence();
        for (int pass = 0; pass < 3; pass++) {
            cadence.beginOrbit();
            for (int tick = 0; tick < EnemyAttackCadence.ORBIT_TICKS; tick++) {
                assertFalse(cadence.canBeginAttack(true), "Ordinary attack restarted during orbit at tick " + tick);
                cadence.tick();
            }
            assertTrue(cadence.canBeginAttack(true));
        }
    }
    @Test void highSpeedOutwardRetreatMustSettleBeforeOrbitResumes() {
        var velocity = new org.joml.Vector3d(0, 0, 128);
        var orbit = new org.joml.Vector3d(14, 0, 0);
        assertFalse(EnemyAttackCadence.orbitVelocitySettled(velocity, orbit, 14));
        for (int tick = 0; tick < 30; tick++)
            velocity.add(EnemyCoreMotionLimits.velocityChange(velocity, orbit, 128, 0.1, 0.05, true));
        assertTrue(EnemyAttackCadence.orbitVelocitySettled(velocity, orbit, 14));
    }

    @Test void coolingWeaponsCannotTriggerEmptyPassesAfterTheOrbitInterval() {
        var cadence = new EnemyAttackCadence();
        cadence.beginOrbit();
        for (int tick = 0; tick < 400; tick++) {
            cadence.tick();
            assertFalse(cadence.canBeginAttack(false));
        }
        assertTrue(cadence.canBeginAttack(true), "Weapon readiness must not require another complete orbit delay");
    }
}
