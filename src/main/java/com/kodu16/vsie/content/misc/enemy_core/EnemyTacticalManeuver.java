package com.kodu16.vsie.content.misc.enemy_core;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Fixed activation anchors distinguish a world-position brake from a committed lateral dodge. */
public final class EnemyTacticalManeuver {
    private final Vector3d anchor;
    private final Vector3d lateral;

    public EnemyTacticalManeuver(Vector3dc position, Vector3dc towardTarget, boolean right) {
        anchor = new Vector3d(position);
        Vector3d forward = new Vector3d(towardTarget);
        if (forward.lengthSquared() < 1E-8) forward.set(0, 0, 1);
        lateral = forward.cross(0, 1, 0, new Vector3d());
        // Vertical target directions still need a finite perpendicular escape route.
        if (lateral.lengthSquared() < 1E-8) lateral.set(forward).cross(1, 0, 0);
        lateral.normalize().mul(right ? 1 : -1);
    }

    public Vector3d desiredVelocity(EnemySkill skill, Vector3dc position, double maxSpeed) {
        if (skill == EnemySkill.EVASIVE_STRAFE) return new Vector3d(lateral).mul(maxSpeed);
        if (skill != EnemySkill.EMERGENCY_BRAKE) throw new IllegalArgumentException("Not a tactical maneuver");
        // Hold a world anchor without adding target motion, including on moving target ships.
        Vector3d correction = new Vector3d(anchor).sub(position).mul(0.12);
        if (correction.lengthSquared() > maxSpeed * maxSpeed) correction.normalize().mul(maxSpeed);
        return correction;
    }
}
