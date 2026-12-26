package com.kodu16.vsie.content.controlseat;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Numerical control checks exercise trajectories and authority without a game or mod runtime. */
class SeatAngularResponseTest {
    @Test void brakeRespondsFasterThanBuildingTheSameTurn() {
        var settings = SeatSteeringSettings.DEFAULT;
        double target = Math.toRadians(settings.yawDegrees());
        var build = SeatSteeringController.deltaOmega(new Vector3d(0, 1, 0), new Vector3d(), settings, 100, .01, true);
        var brake = SeatSteeringController.deltaOmega(new Vector3d(), new Vector3d(0, target, 0), settings, 100, .01, true);
        assertTrue(-brake.y > build.y * 2);
        assertTrue(-brake.y < target);
    }

    @Test void softLimitAndSlewRespectAuthorityAtDifferentSubsteps() {
        for (int hz : new int[]{20, 60, 120}) {
            var response = new SeatAngularResponse();
            var last = new Vector3d();
            double dt = 1.0 / hz;
            for (int i = 0; i < hz; i++) {
                var output = response.shape(new Vector3d(100, 20, -10), new Vector3d(), 2, dt, 1);
                assertTrue(output.isFinite());
                assertTrue(output.length() <= 2 + 1E-12);
                assertTrue(output.distance(last) <= 2 * dt / .04 + 1E-12);
                response.recordApplied(output);
                last.set(output);
            }
            assertTrue(last.length() > 1.9);
        }
    }

    @Test void ownerChangeRetainsLastAchievedWorldAcceleration() {
        var response = new SeatAngularResponse();
        response.shape(new Vector3d(1, 0, 0), new Vector3d(), 10, .01, 0);
        response.recordApplied(new Vector3d(.6, 0, 0));
        var handed = response.shape(new Vector3d(-1, 0, 0), new Vector3d(), 10, .01, 1);
        assertTrue(handed.x > 0);
        assertTrue(handed.x < .6);
        assertEquals(0, handed.y);
        assertEquals(0, handed.z);
    }

    @Test void stationaryTargetAndResetCannotReplayAnOldCommand() {
        var response = new SeatAngularResponse();
        var request = new Vector3d(1, 0, 0);
        var first = response.shape(request, new Vector3d(), 2, .01, 1);
        response.recordApplied(first);
        assertEquals(new Vector3d(), response.shape(new Vector3d(), new Vector3d(), 2, .01, 1));
        response.reset();
        assertEquals(first, response.shape(request, new Vector3d(), 2, .01, 1));
        assertEquals(new Vector3d(), response.shape(request, new Vector3d(), 0, .01, 1));
    }

    @Test void brakingCannotCreateAnOppositeSpin() {
        var response = new SeatAngularResponse();
        var omega = new Vector3d(0, .001, 0);
        var output = response.shape(new Vector3d(0, -100, 0), omega, 10, .05, 1);
        assertTrue(new Vector3d(omega).fma(.05, output).y >= -1E-12);
    }

    @Test void smoothRateTrajectorySettlesWithoutStoredTurnDemand() {
        for (int hz : new int[]{20, 60, 120}) {
            var response = new SeatAngularResponse();
            var omega = new Vector3d();
            double dt = 1.0 / hz, target = Math.toRadians(75);
            for (int i = 0; i < hz * 4; i++) {
                var delta = SeatSteeringController.deltaOmega(new Vector3d(0, 1, 0), omega,
                        SeatSteeringSettings.DEFAULT, 10, dt, true);
                var acceleration = response.shape(delta.div(dt), omega, 10, dt, 1);
                omega.fma(dt, acceleration);
                response.recordApplied(acceleration);
                assertTrue(omega.isFinite());
            }
            assertEquals(target, omega.y, .002);
            for (int i = 0; i < hz * 2; i++) {
                var delta = SeatSteeringController.deltaOmega(new Vector3d(), omega,
                        SeatSteeringSettings.DEFAULT, 10, dt, true);
                var acceleration = response.shape(delta.div(dt), omega, 10, dt, 1);
                omega.fma(dt, acceleration);
                response.recordApplied(acceleration);
            }
            assertTrue(omega.length() < .001);
        }
    }
}
