package com.kodu16.vsie.content.missile;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Direct pursuit of the current target position and continuous relative-motion proximity checks. */
public final class MissileGuidanceMath {
    private MissileGuidanceMath() { }

    public static Vector3d direction(Vector3dc position, Vector3dc current, Vector3dc target,
                                      double speed, double configuredTurnRate) {
        // Target velocity is intentionally absent from steering; only its present position defines the bearing.
        Vector3d aim = new Vector3d(target).sub(position);
        if (aim.lengthSquared() < 1E-12) return new Vector3d(current);
        aim.normalize();
        if (current.lengthSquared() < 1E-12) return aim;
        Vector3d forward = new Vector3d(current).normalize();
        double angle = Math.acos(Math.clamp(forward.dot(aim), -1, 1));
        // Configured steering still applies; the default rate allows direct pursuit at the guided speed.
        double limit = Math.min(Math.PI, Math.max(0, configuredTurnRate) * speed / 5.5);
        if (angle <= limit) return aim;
        Vector3d axis = forward.cross(aim, new Vector3d());
        if (axis.lengthSquared() < 1E-12)
            axis = forward.cross(Math.abs(forward.y) < .9 ? new Vector3d(0, 1, 0) : new Vector3d(1, 0, 0), axis);
        axis.normalize();
        return forward.rotateAxis(limit, axis.x, axis.y, axis.z).normalize();
    }

    /** Earliest approach within the actual fuse radius during this tick, never a speed-sized teleport. */
    public static double fuseFraction(Vector3dc position, Vector3dc velocity, Vector3dc target,
                                       Vector3dc targetVelocity, double radius) {
        Vector3d offset = new Vector3d(position).sub(target);
        double c = offset.lengthSquared() - radius * radius;
        if (c <= 0) return 0;
        Vector3d relative = new Vector3d(velocity).sub(targetVelocity);
        double a = relative.lengthSquared(), b = 2 * offset.dot(relative);
        if (a < 1E-12 || b >= 0) return Double.NaN;
        double discriminant = b * b - 4 * a * c;
        if (discriminant < 0) return Double.NaN;
        double t = 2 * c / (-b + Math.sqrt(discriminant));
        return t >= 0 && t <= 1 ? t : Double.NaN;
    }
}
