package com.kodu16.vsie.content.misc.enemy_core;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Verify distinct world-space behavior and degenerate target directions without starting Minecraft. */
class EnemyTacticalManeuverTest {
    @Test void dodgeIsPerpendicularAndOppositeSideChoicesAreOpposite() {
        var toward = new Vector3d(2, 3, 4);
        var left = new EnemyTacticalManeuver(new Vector3d(), toward, false)
                .desiredVelocity(EnemySkill.EVASIVE_STRAFE, new Vector3d(), 8);
        var right = new EnemyTacticalManeuver(new Vector3d(), toward, true)
                .desiredVelocity(EnemySkill.EVASIVE_STRAFE, new Vector3d(), 8);
        assertEquals(8, left.length(), 1E-8);
        assertEquals(0, left.dot(toward), 1E-8);
        assertEquals(0, left.add(right).length(), 1E-8);
    }

    @Test void brakeHoldsItsWorldAnchorAndCorrectsDriftWithinTheWorldSpeedLimit() {
        var anchor = new Vector3d(10, 20, 30);
        var maneuver = new EnemyTacticalManeuver(anchor, new Vector3d(0, 0, 1), true);
        assertEquals(0, maneuver.desiredVelocity(EnemySkill.EMERGENCY_BRAKE, anchor, 8).length(), 1E-8);
        var displaced = new Vector3d(1000, 20, 30);
        var correction = maneuver.desiredVelocity(EnemySkill.EMERGENCY_BRAKE, displaced, 8);
        assertEquals(8, correction.length(), 1E-8);
        assertTrue(correction.x < 0);
        assertEquals(0, correction.y, 1E-8);
    }

    @Test void dodgeDirectionDoesNotFlipWhenPositionChanges() {
        var maneuver = new EnemyTacticalManeuver(new Vector3d(), new Vector3d(0, 0, 1), true);
        assertEquals(maneuver.desiredVelocity(EnemySkill.EVASIVE_STRAFE, new Vector3d(), 8),
                maneuver.desiredVelocity(EnemySkill.EVASIVE_STRAFE, new Vector3d(100, 100, 100), 8));
    }

    @Test void verticalAndCoincidentTargetsProduceFiniteEscapeDirections() {
        for (var target : new Vector3d[] {new Vector3d(0, 1, 0), new Vector3d()}) {
            var velocity = new EnemyTacticalManeuver(new Vector3d(), target, true)
                    .desiredVelocity(EnemySkill.EVASIVE_STRAFE, new Vector3d(), 8);
            assertTrue(velocity.isFinite());
            assertEquals(8, velocity.length(), 1E-8);
        }
    }
}
