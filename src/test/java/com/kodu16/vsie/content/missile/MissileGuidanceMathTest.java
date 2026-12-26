package com.kodu16.vsie.content.missile;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Direct pursuit through acceleration, including fast moving targets and reverse bearings. */
class MissileGuidanceMathTest {
    @Test void directPursuitInterceptsTheFastestFleetSpeedWithinItsLifetime() {
        for (var targetVelocity : new Vector3d[]{new Vector3d(128, 0, 0), new Vector3d(0, 0, 128),
                new Vector3d(100, 32, 64)}) {
            // Convert fleet speed and its original engagement envelope by the same unit correction.
            targetVelocity.div(3.6);
            var missile = new Vector3d();
            var target = new Vector3d(1000 / 3.6, 0, 0);
            var direction = new Vector3d();
            boolean intercepted = false;
            for (int age = 1; age < com.kodu16.vsie.foundation.projectile.ProjectileBallistics.MISSILE_LIFETIME; age++) {
                double speed = com.kodu16.vsie.foundation.projectile.ProjectileBallistics.missileSpeedAtAge(age);
                direction = MissileGuidanceMath.direction(missile, direction, target, speed, .15);
                var velocity = new Vector3d(direction).mul(speed);
                double fraction = MissileGuidanceMath.fuseFraction(missile, velocity, target, targetVelocity, 1.5);
                if (Double.isFinite(fraction)) {
                    assertTrue(new Vector3d(missile).fma(fraction, velocity)
                            .distance(new Vector3d(target).fma(fraction, targetVelocity)) <= 1.500001);
                    intercepted = true;
                    break;
                }
                missile.add(velocity);
                target.add(targetVelocity);
            }
            assertTrue(intercepted, "target velocity " + targetVelocity);
        }
    }

    @Test void maximumSpeedFuseRetainsItsSmallRadiusAcrossAFullTick() {
        double speed = 3500.0 / 20;
        double fraction = MissileGuidanceMath.fuseFraction(new Vector3d(), new Vector3d(speed, 0, 0),
                new Vector3d(100, 0, 0), new Vector3d(), 1.5);
        assertEquals(98.5, speed * fraction, 1E-9);
        assertTrue(Double.isNaN(MissileGuidanceMath.fuseFraction(new Vector3d(), new Vector3d(speed, 0, 0),
                new Vector3d(100, 1.51, 0), new Vector3d(), 1.5)));
    }

    @Test void fastMissilePointsAtTheCurrentTargetPosition() {
        var target = new Vector3d(100, 20, 30);
        var direction = MissileGuidanceMath.direction(new Vector3d(), new Vector3d(1, 0, 0),
                target, 3500.0 / 20, .15);
        // Steering uses the present offset exactly; no target-velocity lead enters the bearing.
        assertEquals(1, direction.length(), 1E-12);
        assertEquals(0, direction.distance(new Vector3d(target).normalize()), 1E-12);
    }

    @Test void increasedSpeedRetainsTurningRadiusAndHandlesOppositeBearings() {
        var forward = new Vector3d(1, 0, 0);
        for (var target : new Vector3d[]{new Vector3d(0, 0, 100), new Vector3d(-100, 0, 0)}) {
            var direction = MissileGuidanceMath.direction(new Vector3d(), forward, target, 25, .15);
            assertTrue(direction.isFinite());
            double angle = Math.acos(direction.dot(forward));
            assertEquals(5.5 / .15, 25 / angle, 1E-10);
        }
    }

    @Test void sweptFuseCatchesAWholeTickCrossingWithoutExpandingItsRadius() {
        double t = MissileGuidanceMath.fuseFraction(new Vector3d(), new Vector3d(25, 0, 0),
                new Vector3d(12, 0, 0), new Vector3d(), 1.5);
        assertEquals(10.5, 25 * t, 1E-10);
        assertTrue(Double.isNaN(MissileGuidanceMath.fuseFraction(new Vector3d(), new Vector3d(25, 0, 0),
                new Vector3d(-10, 0, 0), new Vector3d(), 1.5)));
        assertTrue(Double.isNaN(MissileGuidanceMath.fuseFraction(new Vector3d(), new Vector3d(25, 0, 0),
                new Vector3d(12, 2, 0), new Vector3d(), 1.5)));
    }

    @Test void movingTargetFuseUsesRelativeMotionAndEarliestContact() {
        var missile = new Vector3d(25, 0, 0);
        var target = new Vector3d(12, 4, 0);
        var targetVelocity = new Vector3d(0, -8, 0);
        double t = MissileGuidanceMath.fuseFraction(new Vector3d(), missile, target, targetVelocity, 1.5);
        assertTrue(t > 0 && t < 1);
        assertEquals(1.5, new Vector3d(missile).mul(t).distance(new Vector3d(target).fma(t, targetVelocity)), 1E-10);
    }
}
