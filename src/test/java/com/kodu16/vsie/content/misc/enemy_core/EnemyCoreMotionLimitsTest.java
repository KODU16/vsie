package com.kodu16.vsie.content.misc.enemy_core;

import java.util.Random;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Motion invariants exercised without creating a world, loading a mod JAR or starting Minecraft. */
class EnemyCoreMotionLimitsTest {
    @Test void movingTargetCannotRaiseTheWorldSpeedCeiling() {
        Vector3d velocity = new Vector3d();
        Vector3d desired = new Vector3d(1000, 8, 0);
        for (int tick = 0; tick < 400; tick++) {
            Vector3d delta = EnemyCoreMotionLimits.velocityChange(velocity, desired, 8, 20, 0.05);
            assertTrue(delta.length() <= 1 + 1E-12);
            velocity.add(delta);
            assertTrue(velocity.length() <= 8 + 1E-12);
        }
        assertEquals(8, velocity.length(), 1E-8);
    }

    @Test void everyAccelerationComponentSharesOneMagnitudeBudget() {
        Vector3d delta = EnemyCoreMotionLimits.velocityChange(
                new Vector3d(8, 0, 0), new Vector3d(7, 2, 2), 100, 5, 0.05);
        assertEquals(5, delta.length() / 0.05, 1E-12);
        assertTrue(delta.x < 0 && delta.y > 0 && delta.z > 0);
        // Limiting each axis separately would violate this diagonal acceleration bound.
        assertEquals(-2, delta.y / delta.x, 1E-12);
        assertEquals(delta.y, delta.z, 1E-12);
    }

    @Test void sharpOrbitTurnsCannotBypassAccelerationThroughCentripetalDemand() {
        double speed = 128, angle = 0.3;
        Vector3d current = new Vector3d(speed, 0, 0);
        Vector3d desired = new Vector3d(speed * Math.cos(angle), 0, speed * Math.sin(angle));
        Vector3d delta = EnemyCoreMotionLimits.velocityChange(current, desired, speed, 2, 0.05);
        assertEquals(2, delta.length() / 0.05, 1E-12);
        assertTrue(new Vector3d(current).add(delta).length() <= speed + 1E-12);
    }

    @Test void reducingSpeedWhileAlreadyOverspeedBrakesWithoutAnAccelerationSpike() {
        Vector3d current = new Vector3d(100, 0, 0);
        Vector3d delta = EnemyCoreMotionLimits.velocityChange(current, new Vector3d(0, 100, 0), 8, 10, 0.05);
        assertEquals(-0.5, delta.x, 1E-12);
        assertEquals(0, delta.y, 1E-12);
        assertEquals(99.5, new Vector3d(current).add(delta).length(), 1E-12);
    }

    @Test void limitsHoldAcrossFrameDurationsAndCombinedPursuitVectors() {
        Random random = new Random(20261016L);
        for (int sample = 0; sample < 10000; sample++) {
            double maxSpeed = 0.1 + random.nextDouble() * 127.9;
            double acceleration = 0.1 + random.nextDouble() * 1023.9;
            double seconds = 0.001 + random.nextDouble() * 0.2;
            Vector3d current = vector(random).normalize().mul(maxSpeed * random.nextDouble());
            Vector3d desired = vector(random).mul(1000).add(vector(random).mul(maxSpeed));
            Vector3d originalCurrent = new Vector3d(current), originalDesired = new Vector3d(desired);
            Vector3d delta = EnemyCoreMotionLimits.velocityChange(current, desired, maxSpeed, acceleration, seconds);
            assertTrue(delta.length() <= acceleration * seconds + 1E-9);
            assertTrue(new Vector3d(current).add(delta).length() <= maxSpeed + 1E-9);
            assertEquals(originalCurrent, current);
            assertEquals(originalDesired, desired);
        }
    }

    @Test void attackTurnsBypassAccelerationButKeepTheWorldSpeedCeiling() {
        Vector3d current = new Vector3d(-128, 0, 0), desired = new Vector3d(1000, 1000, 1000);
        Vector3d limited = EnemyCoreMotionLimits.velocityChange(current, desired, 128, 0.1, 0.05, false);
        Vector3d attack = EnemyCoreMotionLimits.velocityChange(current, desired, 128, 0.1, 0.05, true);
        assertTrue(limited.length() <= 0.005 + 1E-12);
        assertTrue(attack.length() > 0.005);
        assertTrue(new Vector3d(current).add(attack).length() <= 128 + 1E-12);
    }

    @Test void attacksCannotKeepAnExternalOverspeedVelocity() {
        Vector3d current = new Vector3d(1000, 1000, 1000);
        Vector3d attack = EnemyCoreMotionLimits.velocityChange(current, new Vector3d(-1000, 1000, 0),
                8, 0.1, 0.05, true);
        assertTrue(new Vector3d(current).add(attack).length() <= 8 + 1E-9);
    }

    @Test void ordinaryThrustAlwaysFollowsTheCoreRatherThanTheSidewaysRoute() {
        Vector3d nose = new Vector3d(0, 0, 7), route = new Vector3d(8, 0, 8);
        Vector3d request = EnemyCoreMotionLimits.forwardFlightVelocity(nose, route, 8);
        assertEquals(0, request.x, 1E-12);
        assertEquals(0, request.y, 1E-12);
        assertEquals(8 / Math.sqrt(2), request.z, 1E-12);
        assertEquals(new Vector3d(0, 0, 7), nose);
        assertEquals(new Vector3d(8, 0, 8), route);
        // A ninety-degree or rearward route must brake until the nose has turned.
        assertEquals(new Vector3d(), EnemyCoreMotionLimits.forwardFlightVelocity(nose, new Vector3d(8, 0, 0), 8));
        assertEquals(new Vector3d(), EnemyCoreMotionLimits.forwardFlightVelocity(nose, new Vector3d(0, 0, -8), 8));
    }

    @Test void ordinaryFlightRemovesResidualSideslipWithoutBreakingAccelerationLimits() {
        Vector3d nose = new Vector3d(0, 0, 1), velocity = new Vector3d(8, 0, 0);
        Vector3d desired = EnemyCoreMotionLimits.forwardFlightVelocity(nose, new Vector3d(0, 0, 8), 8);
        for (int tick = 0; tick < 200; tick++) {
            Vector3d delta = EnemyCoreMotionLimits.velocityChange(velocity, desired, 8, 5, 0.05);
            assertTrue(delta.length() <= 0.25 + 1E-12);
            velocity.add(delta);
            assertTrue(velocity.length() <= 8 + 1E-12);
        }
        assertEquals(0, velocity.x, 1E-8);
        assertEquals(8, velocity.z, 1E-8);
    }

    private static Vector3d vector(Random random) {
        return new Vector3d(random.nextDouble() - 0.5, random.nextDouble() - 0.5, random.nextDouble() - 0.5);
    }
}
