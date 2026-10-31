package com.kodu16.vsie.content.misc.enemy_core;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/** Replay fast approaches, incoming ships and already-overlapping safety margins without a physics world. */
class EnemyCollisionAvoidanceTest {
    private static EnemyCollisionAvoidance.Obstacle obstacle(double z, double velocity) {
        return new EnemyCollisionAvoidance.Obstacle(new Vector3d(-2,-2,z-2),
                new Vector3d(2,2,z+2), new Vector3d(0,0,velocity));
    }

    @Test void diagnosticThreatUsesTheSameSweptTestAndRetainsItsSourceLabel() {
        var obstacle = new EnemyCollisionAvoidance.Obstacle(new Vector3d(-2,-2,18),
                new Vector3d(2,2,22), new Vector3d(), "SHIP:test");
        assertEquals(obstacle, EnemyCollisionAvoidance.firstThreat(new Vector3d(), new Vector3d(0,0,128),
                new Vector3d(2), List.of(obstacle)));
        assertNull(EnemyCollisionAvoidance.firstThreat(new Vector3d(), new Vector3d(0,0,-8),
                new Vector3d(2), List.of(obstacle)));
    }

    @Test void highSpeedCannotTunnelThroughATargetBetweenEndpoints() {
        var obstacles = List.of(obstacle(20,0));
        var desired = new Vector3d(0,0,128);
        assertFalse(EnemyCollisionAvoidance.safe(new Vector3d(), desired, new Vector3d(2), obstacles));
        var safe = EnemyCollisionAvoidance.steer(new Vector3d(), desired, new Vector3d(2), obstacles, 128);
        assertTrue(EnemyCollisionAvoidance.safe(new Vector3d(), safe, new Vector3d(2), obstacles));
        assertTrue(safe.length() <= 128 + 1E-8);
    }

    @Test void aStationaryShipEvadesAnIncomingMovingShip() {
        var obstacles = List.of(obstacle(12,-20));
        assertFalse(EnemyCollisionAvoidance.safe(new Vector3d(), new Vector3d(), new Vector3d(2), obstacles));
        var safe = EnemyCollisionAvoidance.steer(new Vector3d(), new Vector3d(), new Vector3d(2), obstacles, 32);
        assertTrue(EnemyCollisionAvoidance.safe(new Vector3d(), safe, new Vector3d(2), obstacles));
    }

    @Test void unobstructedCourseIsUnchangedAndSmallTerrainBoxesAreRespected() {
        var desired = new Vector3d(8,0,0);
        assertEquals(desired, EnemyCollisionAvoidance.steer(new Vector3d(), desired, new Vector3d(1), List.of(), 8));
        var wall = new EnemyCollisionAvoidance.Obstacle(new Vector3d(4,-20,-20),
                new Vector3d(5,20,20), new Vector3d());
        var safe = EnemyCollisionAvoidance.steer(new Vector3d(), desired, new Vector3d(1), List.of(wall), 8);
        assertTrue(EnemyCollisionAvoidance.safe(new Vector3d(), safe, new Vector3d(1), List.of(wall)));
    }

    @Test void overlappingSafetyMarginsAllowOutwardEscapeButRejectDeeperPenetration() {
        var obstacles = List.of(obstacle(3,0));
        assertTrue(EnemyCollisionAvoidance.safe(new Vector3d(), new Vector3d(0,0,-8), new Vector3d(2), obstacles));
        assertFalse(EnemyCollisionAvoidance.safe(new Vector3d(), new Vector3d(0,0,8), new Vector3d(2), obstacles));
    }
}
