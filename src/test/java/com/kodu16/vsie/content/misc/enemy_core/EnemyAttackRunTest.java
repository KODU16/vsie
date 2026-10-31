package com.kodu16.vsie.content.misc.enemy_core;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Half-distance exits must work even with a cooling weapon or a fleeing target. */
class EnemyAttackRunTest {
    @Test void retreatsAtHalfDistanceEvenIfNoShotWasFired() {
        var run = new EnemyAttackRun(new Vector3d(0, 0, 64), 64, 8);
        assertFalse(run.shouldRetreat(new Vector3d(0, 0, 48), 48));
        assertTrue(run.shouldRetreat(new Vector3d(0, 0, 32), 32));
        assertFalse(run.permitsShot(new Vector3d(0, 0, 32), 32));
    }

    @Test void lowConfiguredAccelerationDoesNotExtendTheStraightApproachIntoTheTarget() {
        var position = new Vector3d(0,0,64);
        var velocity = new Vector3d(0,0,-8);
        var run = new EnemyAttackRun(position, 64, 8);
        boolean retreat = false;
        double closest = 64;
        for (int tick = 0; tick < 200; tick++) {
            retreat |= run.shouldRetreat(position, position.length());
            var desired = new Vector3d(0,0,retreat ? 8 : -8);
            velocity.add(EnemyCoreMotionLimits.velocityChange(velocity, desired, 8, 0.1, 0.05, true));
            position.fma(0.05, velocity);
            closest = Math.min(closest, position.length());
        }
        assertTrue(retreat);
        assertTrue(closest > 30, "The second half of the approach must remain untraveled");
    }

    @Test void fastApproachWaitsForAimAndStillFiresBeforeTheHalfDistanceExit() {
        // A 1.5-second turn used to consume the entire approach at 128 m/s before a single shot was possible.
        Vector3d position = new Vector3d(0, 0, 200), velocity = new Vector3d();
        var run = new EnemyAttackRun(position, 200, 20);
        boolean fired = false, retreated = false;
        for (int tick = 0; tick < 100; tick++) {
            if (run.shouldRetreat(position, position.length())) { retreated = true; break; }
            boolean aligned = tick >= 30;
            if (aligned && run.permitsShot(position, position.length())) fired = true;
            Vector3d desired = EnemyAttackRun.approachVelocity(new Vector3d(), new Vector3d(0, 0, -1), 128, aligned);
            velocity.add(EnemyCoreMotionLimits.velocityChange(velocity, desired, 128, 0.1, 0.05, true));
            position.fma(0.05, velocity);
            if (!aligned) assertEquals(200, position.z, 1E-10);
        }
        assertTrue(fired, "A normal attack must get an aligned firing opportunity before retreat");
        assertTrue(retreated, "Waiting for aim must preserve the finite half-distance exit");
    }

    @Test void aLargeTargetForcesAnEarlierExit() {
        var run = new EnemyAttackRun(new Vector3d(0, 0, 64), 64, 44);
        assertTrue(run.shouldRetreat(new Vector3d(0, 0, 44), 44));
    }

    @Test void fleeingTargetsCannotExtendTheApproachIndefinitely() {
        var run = new EnemyAttackRun(new Vector3d(0, 0, 64), 64, 8);
        assertTrue(run.shouldRetreat(new Vector3d(0, 0, 32), 100));
    }
}
