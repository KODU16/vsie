package com.kodu16.vsie.foundation.projectile;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Tick conversion and exact expiration agree with the authoritative flight lifecycle. */
class ProjectileBallisticsTest {
    @Test void missileAcceleratesFromRestToTheExactCapOverTwoSeconds() {
        // The first data-flight tick already accelerates, with no straight-ejection interval.
        assertEquals(0, ProjectileBallistics.missileSpeedAtAge(0) * 20, 1E-9);
        assertEquals(40, ProjectileBallistics.MISSILE_ACCELERATION_TICKS);
        assertEquals(87.5 / 3.6, ProjectileBallistics.missileSpeedAtAge(1) * 20, 1E-9);
        assertEquals(1750 / 3.6, ProjectileBallistics.missileSpeedAtAge(20) * 20, 1E-9);
        double previous = ProjectileBallistics.MISSILE_SPEED;
        for (int tick = 1; tick <= ProjectileBallistics.MISSILE_ACCELERATION_TICKS; tick++) {
            double speed = ProjectileBallistics.missileSpeedAtAge(tick);
            assertTrue(speed > previous);
            assertTrue(speed <= ProjectileBallistics.MISSILE_MAX_SPEED);
            previous = speed;
        }
        assertEquals(3500 / 3.6, previous * 20, 1E-9);
        assertEquals(3500 / 3.6, ProjectileBallistics.missileSpeedAtAge(300) * 20, 1E-9);
    }

    @Test void configuredSpeedsAndLifetimesUseTheActualFlightUnits() {
        assertEquals(1500, ProjectileBallistics.INFRA_SPEED * 20);
        assertEquals(800, ProjectileBallistics.BULLET_SPEED * 20);
        assertEquals(0, ProjectileBallistics.MISSILE_SPEED * 20);
        for (int limit : new int[]{ProjectileBallistics.INFRA_LIFETIME, ProjectileBallistics.BULLET_LIFETIME,
                ProjectileBallistics.MISSILE_LIFETIME}) {
            var lifetime = new FlightLifetime(0, limit);
            for (int tick = 1; tick < limit; tick++) assertFalse(lifetime.advance());
            assertTrue(lifetime.advance());
            assertEquals(0, lifetime.remaining());
        }
        assertEquals(30, ProjectileBallistics.INFRA_LIFETIME);
        assertEquals(60, ProjectileBallistics.BULLET_LIFETIME);
        assertEquals(100, ProjectileBallistics.MISSILE_LIFETIME);
    }
}
