package com.kodu16.vsie.content.controlseat;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Lock down turn-rate stability, braking, personal limits and shared physical authority. */
class SeatSteeringControllerTest {
    @Test void fullInputSettlesAtItsRateInsteadOfContinuingToAccelerate() {
        var velocity = new Vector3d();
        var settings = SeatSteeringSettings.DEFAULT;
        double target = Math.toRadians(settings.yawDegrees());
        for (int i = 0; i < 400; i++) {
            velocity.add(SeatSteeringController.deltaOmega(new Vector3d(0, 1, 0), velocity, settings, 100, 0.05, true));
            assertTrue(velocity.y <= target + 1E-12);
        }
        assertEquals(target, velocity.y, 1E-10);
        for (int i = 0; i < 20; i++)
            velocity.add(SeatSteeringController.deltaOmega(new Vector3d(), velocity, settings, 100, 0.05, true));
        assertTrue(velocity.length() < 0.001);
    }

    @Test void responseIsIndependentOfPhysicsSubstepFrequency() {
        for (int hz : new int[] {20, 60, 120}) {
            var velocity = new Vector3d();
            for (int i = 0; i < hz; i++)
                velocity.add(SeatSteeringController.deltaOmega(new Vector3d(0, 0.4, 0), velocity,
                        SeatSteeringSettings.DEFAULT, 100, 1.0 / hz, true));
            assertEquals(Math.toRadians(75) * 0.4 * (1 - Math.exp(-8)), velocity.y, 1E-10);
        }
    }

    @Test void diagonalInputAndBrakingShareThePhysicalAccelerationBudget() {
        var change = SeatSteeringController.deltaOmega(new Vector3d(1, 1, 1), new Vector3d(-2, -2, -2),
                SeatSteeringSettings.DEFAULT, 0.2, 0.05, true);
        assertEquals(0.01, change.length(), 1E-12);
    }

    @Test void assistOffCoastsOnReleaseAndDoesNotAcceleratePastTheRequestedRate() {
        var velocity = new Vector3d(0, 2, 0);
        assertEquals(new Vector3d(), SeatSteeringController.deltaOmega(new Vector3d(), velocity,
                SeatSteeringSettings.DEFAULT, 100, 0.05, false));
        assertEquals(new Vector3d(), SeatSteeringController.deltaOmega(new Vector3d(0, 1, 0), velocity,
                SeatSteeringSettings.DEFAULT, 100, 0.05, false));
        assertTrue(SeatSteeringController.deltaOmega(new Vector3d(0, -1, 0), velocity,
                SeatSteeringSettings.DEFAULT, 100, 0.05, false).y < 0);
    }

    // A partial stick deflection must command acceleration, not a smaller target rate, with assist off.
    @Test void assistOffKeepsAcceleratingPastThePartialInputRate() {
        var settings = SeatSteeringSettings.DEFAULT;
        double limit = Math.toRadians(settings.yawDegrees());
        var change = SeatSteeringController.deltaOmega(new Vector3d(0, 0.25, 0),
                new Vector3d(0, limit * 0.5, 0), settings, 100, 0.01, false);
        assertEquals(limit * settings.response() * 0.25 * 0.01, change.y, 1E-12);
    }

    @Test void assistOffAccelerationDoesNotFadeWithCurrentRateAndRespectsSharedBudget() {
        var input = new Vector3d(0, 0.25, 0);
        var settings = SeatSteeringSettings.DEFAULT;
        var fromRest = SeatSteeringController.deltaOmega(input, new Vector3d(), settings, 100, 0.01, false);
        var alreadyTurning = SeatSteeringController.deltaOmega(input, new Vector3d(0, 0.5, 0), settings, 100, 0.01, false);
        assertEquals(fromRest.y, alreadyTurning.y, 1E-12);
        var combined = SeatSteeringController.deltaOmega(new Vector3d(1, 1, 1), new Vector3d(),
                settings, 0.2, 0.05, false);
        assertEquals(0.01, combined.length(), 1E-12);
    }

    @Test void assistOffHonorsFullRateLimitAtDifferentPhysicsFrequencies() {
        var settings = SeatSteeringSettings.DEFAULT;
        double limit = Math.toRadians(settings.yawDegrees());
        for (int hz : new int[] {20, 60, 120}) {
            var velocity = new Vector3d();
            for (int i = 0; i < hz; i++) {
                velocity.add(SeatSteeringController.deltaOmega(new Vector3d(0, 0.25, 0), velocity,
                        settings, 100, 1.0 / hz, false));
                assertTrue(velocity.y <= limit + 1E-12);
            }
            assertEquals(limit, velocity.y, 1E-10);
        }
    }

    @Test void networkPreferencesCannotIntroduceNonfiniteOrUnboundedRates() {
        var settings = new SeatSteeringSettings(Float.NaN, Float.POSITIVE_INFINITY, 10000, -100);
        assertEquals(75, settings.yawDegrees());
        assertEquals(75, settings.pitchDegrees());
        assertEquals(240, settings.rollDegrees());
        assertEquals(2, settings.response());
    }
}
