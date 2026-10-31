package com.kodu16.vsie.content.misc.enemy_core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Small tracking errors must not starve shots at long range; side-facing weapons are not considered aligned. */
class EnemyFireControlTest {
    @Test void movingTargetsWithTwoDegreesOfTrackingErrorCanStillBeFiredAt() {
        assertTrue(Math.cos(Math.toRadians(2)) >= EnemyFireControl.requiredAlignment(128));
        assertTrue(Math.cos(Math.toRadians(2)) >= EnemyFireControl.requiredAlignment(2048));
    }

    @Test void exactlyOppositeHeadingTurnsAroundTheCorrectAxisInsteadOfPitchingIntoADeadlock() {
        var error = EnemyFireControl.orientationError(new org.joml.Vector3d(0,0,-1),
                new org.joml.Vector3d(0,1,0), new org.joml.Vector3d(0,0,1), new org.joml.Vector3d(0,1,0));
        assertEquals(Math.PI, Math.abs(error.y), 1E-8);
        assertEquals(0, error.x, 1E-8);
        assertEquals(0, error.z, 1E-8);
    }

    @Test void oppositeHeadingReachesTheFireConeWithTheActualAttackResponse() {
        var pose = new org.joml.Quaterniond().rotationY(Math.PI);
        var omega = new org.joml.Vector3d();
        var targetForward = new org.joml.Vector3d(0,0,1);
        boolean reached = false;
        for (int tick = 0; tick < 80; tick++) {
            var forward = pose.transform(new org.joml.Vector3d(0,0,1));
            var up = pose.transform(new org.joml.Vector3d(0,1,0));
            if (forward.dot(targetForward) >= EnemyFireControl.requiredAlignment(128)) reached = true;
            var delta = EnemyFireControl.orientationError(forward, up, targetForward, new org.joml.Vector3d(0,1,0))
                    .mul(2.2).fma(-0.94, omega);
            if (delta.length() > 1.2) delta.normalize().mul(1.2);
            omega.add(delta);
            if (omega.lengthSquared() > 1E-16) {
                var axis = new org.joml.Vector3d(omega).normalize();
                pose.premul(new org.joml.Quaterniond().rotationAxis(omega.length() * 0.05, axis.x, axis.y, axis.z)).normalize();
            }
        }
        assertTrue(reached, "The cannon must align during the default 64-block half approach");
    }

    @Test void verticalAimWithCollinearOrbitAxesKeepsAFiniteOrientation() {
        var forward = new org.joml.Vector3d(0,1,0);
        var up = EnemyFireControl.upDirection(forward, forward, forward);
        assertTrue(up.isFinite());
        assertEquals(1, up.length(), 1E-8);
        assertEquals(0, up.dot(forward), 1E-8);
    }

    @Test void rearTrackingTurnsTowardTheTargetWithoutUnrelatedRoll() {
        // A rolled ship should correct only its aim error, including exact reversals.
        var forward = new org.joml.Vector3d(0, 0, 1);
        var up = new org.joml.Vector3d(1, 0, 0);
        for (double yaw : new double[] {0, Math.PI / 2, Math.PI}) {
            var desired = new org.joml.Vector3d(forward).rotateY(yaw);
            var trackedUp = EnemyFireControl.trackingUp(forward, up, desired);
            var error = EnemyFireControl.orientationError(forward, up, desired, trackedUp);
            assertTrue(trackedUp.isFinite());
            assertEquals(0, trackedUp.dot(desired), 1E-8);
            assertEquals(yaw, error.length(), 1E-8);
        }
    }

    @Test void aSidewaysWeaponCannotPassTheAimGate() {
        assertFalse(0 >= EnemyFireControl.requiredAlignment(64));
    }
}
