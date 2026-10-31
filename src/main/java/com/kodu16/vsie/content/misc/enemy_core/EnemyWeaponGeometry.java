package com.kodu16.vsie.content.misc.enemy_core;

import org.joml.Vector3dc;
import org.joml.Vector3d;
import org.joml.Quaterniondc;

/** Compute projectile clearance in plot coordinates before transforming the muzzle into world space. */
public final class EnemyWeaponGeometry {
    public static final double SPAWN_ADVANCE_TICKS = 3.0;
    private EnemyWeaponGeometry() { }

    public static Vector3d structurePointVelocity(Vector3dc linearMetersPerSecond,
                                                   Vector3dc angularRadiansPerSecond, Vector3dc worldOffset) {
        // A rotating ship's cannon point inherits tangential speed as well as the center-of-mass translation.
        return new Vector3d(angularRadiansPerSecond).cross(worldOffset).add(linearMetersPerSecond).mul(1.0 / 20.0);
    }

    public static Vector3d initialVelocity(Vector3dc firedPerTick, Vector3dc inheritedPerTick) {
        // Inherit speed magnitude only: lateral or backward ship motion must not rotate the aimed trajectory.
        double firedSpeed = firedPerTick.length(), inheritedSpeed = inheritedPerTick.length();
        if (!(firedSpeed > 1E-8) || !Double.isFinite(firedSpeed) || !Double.isFinite(inheritedSpeed))
            return new Vector3d();
        return new Vector3d(firedPerTick).mul((firedSpeed + inheritedSpeed) / firedSpeed);
    }

    public static Vector3d aimedFiringDirection(Vector3dc muzzle, Vector3dc aim) {
        // Both points are in world coordinates; ship rotation determines muzzle placement, never this direction.
        Vector3d direction = new Vector3d(aim).sub(muzzle);
        if (!direction.isFinite() || direction.lengthSquared() < 1E-8) return null;
        return direction.normalize();
    }

    public static Vector3d localMotion(Vector3dc worldVelocity, Quaterniondc orientation, Vector3dc scale) {
        // Applying the pose again must reproduce the requested WORLD displacement even with non-unit scale.
        return orientation.transformInverse(new Vector3d(worldVelocity)).mul(1.0 / scale.x(), 1.0 / scale.y(), 1.0 / scale.z());
    }

    public static Vector3d advanceSpawn(Vector3dc muzzle, Vector3dc combinedPerTick) {
        // Advance along the actual post-spread world velocity, including the structure's initial movement.
        return new Vector3d(muzzle).fma(SPAWN_ADVANCE_TICKS, combinedPerTick);
    }

    public static Vector3d advanceSpawn(Vector3dc muzzle, Vector3dc combinedPerTick, Vector3dc min, Vector3dc max) {
        Vector3d position = advanceSpawn(muzzle, combinedPerTick);
        if (position.x >= min.x() - 1 && position.x <= max.x() + 1
                && position.y >= min.y() - 1 && position.y <= max.y() + 1
                && position.z >= min.z() - 1 && position.z <= max.z() + 1
                && combinedPerTick.lengthSquared() > 1E-8) {
            // A fast backward-moving structure can send the combined velocity back through its current hull.
            double speed = combinedPerTick.length();
            double exit = muzzleDistance(muzzle, new Vector3d(combinedPerTick).div(speed), min, max, 0);
            position.set(muzzle).fma(Math.max(SPAWN_ADVANCE_TICKS, exit / speed), combinedPerTick);
        }
        return position;
    }

    public static double muzzleDistance(Vector3dc origin, Vector3dc forward, Vector3dc min, Vector3dc max, double minimum) {
        // Move beyond the plot hull along the actual weapon axis, rather than using the orbit radius as a muzzle.
        double exit = Double.POSITIVE_INFINITY;
        for (int axis = 0; axis < 3; axis++) {
            double direction = forward.get(axis);
            if (Math.abs(direction) < 1E-8) continue;
            double edge = direction > 0 ? max.get(axis) : min.get(axis);
            exit = Math.min(exit, (edge - origin.get(axis)) / direction);
        }
        return Double.isFinite(exit) ? Math.max(minimum, exit + 1.5) : Math.max(minimum, 1.5);
    }
}
