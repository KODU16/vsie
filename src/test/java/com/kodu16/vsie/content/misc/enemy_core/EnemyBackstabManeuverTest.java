package com.kodu16.vsie.content.misc.enemy_core;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Rear attacks use player view rather than player velocity or a stale target waypoint. */
class EnemyBackstabManeuverTest {
    @Test void frontAndSidePositionsCannotTriggerARearAttack() {
        var player = new Vector3d(30000000, 100, -30000000);
        var look = new Vector3d(0, 0, 1);
        var maneuver = new EnemyBackstabManeuver(look, new Vector3d(0, 0, 64));
        assertFalse(maneuver.ready(player, new Vector3d(player).add(0, 0, 64), look, 64));
        assertFalse(maneuver.ready(player, new Vector3d(player).add(64, 0, 0), look, 64));
        assertTrue(maneuver.ready(player, new Vector3d(player).add(0, 0, -64), look, 64));
    }

    @Test void flankLegAvoidsFlyingStraightThroughThePlayer() {
        var player = new Vector3d();
        var maneuver = new EnemyBackstabManeuver(new Vector3d(0, 0, 1), new Vector3d(0, 0, 64));
        var first = maneuver.waypoint(player, new Vector3d(0, 0, 64), 64);
        assertEquals(64, Math.abs(first.x), 1E-12);
        assertEquals(0, first.z, 1E-12);
        var second = maneuver.waypoint(player, first, 64);
        assertEquals(-64, second.z, 1E-12);
    }

    @Test void playerTurningInvalidatesAnOldRearPosition() {
        var player = new Vector3d();
        var rear = new Vector3d(0, 0, -64);
        var maneuver = new EnemyBackstabManeuver(new Vector3d(0, 0, 1), rear);
        assertTrue(maneuver.ready(player, rear, new Vector3d(0, 0, 1), 64));
        assertFalse(maneuver.ready(player, rear, new Vector3d(0, 0, -1), 64));
        assertFalse(EnemyBackstabManeuver.isBehind(player, rear, new Vector3d(0, 0, -1)));
    }

    @Test void defaultMotionSettingsCanReachTheRearBeforeTheSkillExpires() {
        Vector3d player = new Vector3d(), look = new Vector3d(0, 0, 1);
        Vector3d position = new Vector3d(0, 0, 64), velocity = new Vector3d();
        var maneuver = new EnemyBackstabManeuver(look, position);
        boolean arrived = false;
        for (int tick = 0; tick < EnemyBackstabManeuver.timeBudgetTicks(64, 8); tick++) {
            Vector3d desired = EnemyBackstabManeuver.approachVelocity(
                    maneuver.waypoint(player, position, 64), position, 64, 8);
            velocity.add(EnemyCoreMotionLimits.velocityChange(velocity, desired, 8, 0.1, 0.05, true));
            position.fma(0.05, velocity);
            if (maneuver.ready(player, position, look, 64)) { arrived = true; break; }
        }
        assertTrue(arrived, "The core's default radius/speed must complete the paid maneuver before timeout");
    }

    @Test void fastShipsCompleteBothLegsBeforeTheirPaidSkillTimesOut() {
        // Replay the production controller rather than duplicating its gain and speed limits.
        for (double radius : new double[] {64, 128, 200}) {
            Vector3d target = new Vector3d(), look = new Vector3d(0, 0, 1);
            Vector3d position = new Vector3d(0, 0, radius), velocity = new Vector3d();
            var maneuver = new EnemyBackstabManeuver(look, position);
            boolean arrived = false;
            for (int tick = 0; tick < EnemyBackstabManeuver.timeBudgetTicks(radius, 128); tick++) {
                Vector3d desired = EnemyBackstabManeuver.approachVelocity(
                        maneuver.waypoint(target, position, radius), position, radius, 128);
                velocity.add(EnemyCoreMotionLimits.velocityChange(velocity, desired, 128, 0.1, 0.05, true));
                position.fma(0.05, velocity);
                if (maneuver.ready(target, position, look, radius)) { arrived = true; break; }
            }
            assertTrue(arrived, "Rear approach expired before reaching the firing position at radius " + radius);
        }
    }

    @Test void turningPlayerCanBeReachedAfterTheRouteReferenceUpdates() {
        // A live rear gate alone cannot help if navigation keeps following the original view.
        Vector3d target = new Vector3d(), position = new Vector3d(0, 0, -128), velocity = new Vector3d();
        Vector3d look = new Vector3d(0, 0, -1);
        var maneuver = new EnemyBackstabManeuver(new Vector3d(0, 0, 1), position);
        maneuver.retarget(look);
        boolean arrived = false;
        for (int tick = 0; tick < EnemyBackstabManeuver.timeBudgetTicks(128, 128); tick++) {
            Vector3d desired = EnemyBackstabManeuver.approachVelocity(
                    maneuver.waypoint(target, position, 128), position, 128, 128);
            velocity.add(EnemyCoreMotionLimits.velocityChange(velocity, desired, 128, 0.1, 0.05, true));
            position.fma(0.05, velocity);
            if (maneuver.ready(target, position, look, 128)) { arrived = true; break; }
        }
        assertTrue(arrived, "Turning the reference player must not leave an unreachable firing waypoint");
    }

    @Test void fastApproachUsesConfiguredSpeedAndRequiresTheActualRearPosition() {
        // Cover the reported slow approach and premature hold far from the designated rear waypoint.
        Vector3d look = new Vector3d(0, 0, 1), position = new Vector3d(0, 0, 128);
        var maneuver = new EnemyBackstabManeuver(look, position);
        Vector3d desired = EnemyBackstabManeuver.approachVelocity(
                maneuver.waypoint(new Vector3d(), position, 128), position, 128, 128);
        assertEquals(128, desired.length(), 1E-8);
        assertFalse(maneuver.ready(new Vector3d(), new Vector3d(30, 0, -128), look, 128));
        assertTrue(maneuver.ready(new Vector3d(), new Vector3d(3, 0, -128), look, 128));
    }

    @Test void shipRearUsesWorldVelocityRatherThanAnyPilotView() {
        Vector3d travel = EnemyBackstabManeuver.shipTravelDirection(new Vector3d(30, 0, 40), new Vector3d(0, 0, -1));
        var maneuver = new EnemyBackstabManeuver(travel, new Vector3d(-60, 0, -80));
        Vector3d rear = maneuver.rearPosition(new Vector3d(), 100);
        assertEquals(-60, rear.x, 1E-10);
        assertEquals(-80, rear.z, 1E-10);
        assertTrue(EnemyBackstabManeuver.isBehind(new Vector3d(), rear, travel));
    }

    @Test void stationaryShipRetainsPreviousTravelDirectionAndReversalChangesIt() {
        Vector3d previous = new Vector3d(0.6, 0, 0.8);
        assertEquals(previous, EnemyBackstabManeuver.shipTravelDirection(new Vector3d(), previous));
        Vector3d reversed = EnemyBackstabManeuver.shipTravelDirection(new Vector3d(-3, 0, -4), previous);
        assertEquals(-1, reversed.dot(previous), 1E-12);
    }

    @Test void shipChangingCourseMovesTheRearWaypointWithItsVelocity() {
        var maneuver = new EnemyBackstabManeuver(new Vector3d(0, 0, 1), new Vector3d(0, 0, -64));
        maneuver.retargetShipTravel(new Vector3d(1, 0, 0));
        Vector3d rear = maneuver.rearPosition(new Vector3d(), 64);
        assertEquals(-64, rear.x, 1E-12);
        assertEquals(0, rear.z, 1E-12);
        assertTrue(maneuver.ready(new Vector3d(), rear, new Vector3d(1, 0, 0), 64));
    }

    @Test void travelTimeBudgetScalesWithRadiusAndSpeedButStaysBounded() {
        assertTrue(EnemyBackstabManeuver.timeBudgetTicks(128, 8) > EnemyBackstabManeuver.timeBudgetTicks(64, 8));
        assertTrue(EnemyBackstabManeuver.timeBudgetTicks(64, 4) > EnemyBackstabManeuver.timeBudgetTicks(64, 8));
        assertEquals(400, EnemyBackstabManeuver.timeBudgetTicks(8, 128));
        assertEquals(2400, EnemyBackstabManeuver.timeBudgetTicks(2048, 0.1));
    }

    @Test void verticalViewsAndMovingTargetsKeepFiniteWaypoints() {
        var maneuver = new EnemyBackstabManeuver(new Vector3d(0, 1, 0), new Vector3d(5, 0, 0));
        for (int tick = 0; tick < 100; tick++) {
            var player = new Vector3d(tick * 50, tick * 10, -tick * 20);
            var next = maneuver.waypoint(player, new Vector3d(player).add(20, 0, 0), 64);
            assertTrue(Double.isFinite(next.length()));
            assertEquals(64, next.distance(player), 1E-8);
        }
    }
}
