package com.kodu16.vsie.content.misc.enemy_autocannon;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Long-range bursts must lead fresh motion and keep all samples within their configured circular cone. */
class EnemyAutocannonAimTest {
    @Test void predictsMovingTargetAtTwoKilometresIncludingThreeTickLaunchAdvance() {
        var muzzle = new Vector3d(30000000, 64, -30000000);
        var target = new Vector3d(muzzle).add(2000, 0, 0);
        var aim = EnemyAutocannonAim.predict(muzzle, target, new Vector3d(0, 0, 120), 50, 70,
                EnemyAutocannonAim.Ballistics.VACUUM);
        var direction = aim.sub(muzzle).normalize();
        double time = 2000 / (50 * direction.x) - 3;
        var projectile = new Vector3d(direction).mul(50 * (time + 3));
        assertEquals(0, projectile.distance(new Vector3d(2000, 0, 6 * time)), 1E-6);
    }

    @Test void compensatesNativeGravityAndDragWithoutReusingThePreviousRoundsAim() {
        for (double lateral : new double[]{-6, 6}) {
            var aim = EnemyAutocannonAim.predict(new Vector3d(), new Vector3d(2000, 0, 0),
                    new Vector3d(0, 0, lateral * 20), 55, 70, new EnemyAutocannonAim.Ballistics(-.05, .001, false));
            var direction = aim.normalize();
            var position = new Vector3d(direction).mul(55 * 3);
            var velocity = new Vector3d(direction).mul(55);
            double closest = Double.POSITIVE_INFINITY;
            // Match native tick advancement, then measure continuous relative segments rather than quantized endpoints.
            for (int step = 1; step <= 70; step++) {
                var before = new Vector3d(position).sub(2000, 0, lateral * (step - 1));
                var acceleration = new Vector3d(velocity).mul(-.001).add(0, -.05, 0);
                position.add(velocity).fma(.5, acceleration);
                velocity.add(acceleration);
                var after = new Vector3d(position).sub(2000, 0, lateral * step);
                var delta = after.sub(before, new Vector3d());
                double fraction = Math.clamp(-before.dot(delta) / delta.lengthSquared(), 0, 1);
                closest = Math.min(closest, before.fma(fraction, delta).length());
            }
            assertTrue(closest < .05, "miss distance=" + closest);
            assertTrue(Math.signum(direction.z) == Math.signum(lateral));
        }
    }

    @Test void twoBlockDiameterAtTwoKilometresIsBoundedAndCircularAtEveryAzimuth() {
        var axis = new Vector3d(1, 0, 0);
        for (int i = 0; i <= 360; i++) {
            var sample = EnemyAutocannonAim.spread(axis, EnemyAutocannonAim.XIR_SPREAD_HALF_ANGLE, 1, i / 360.0);
            assertEquals(Math.atan(1.0 / 2000), Math.acos(sample.dot(axis)), 1E-10);
            assertEquals(2, 2 * 2000 * Math.hypot(sample.y, sample.z) / sample.x, 1E-7);
        }
    }
}
