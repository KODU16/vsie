package com.kodu16.vsie.content.misc.enemy_core;

import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Matrix3d;
import org.joml.Quaterniond;

/** Shared firing tolerance for initial volleys and each queued autocannon round. */
public final class EnemyFireControl {
    private EnemyFireControl() { }

    public static Vector3d orientationError(Vector3dc currentForward, Vector3dc currentUp,
                                             Vector3dc desiredForward, Vector3dc desiredUp) {
        // A proper rotation matrix preserves the missing 180-degree axis that cross-product sums erase.
        Vector3d currentRight = new Vector3d(currentUp).cross(currentForward).normalize();
        Vector3d desiredRight = new Vector3d(desiredUp).cross(desiredForward).normalize();
        Matrix3d current = new Matrix3d().setColumn(0, currentRight).setColumn(1, currentUp).setColumn(2, currentForward);
        Matrix3d desired = new Matrix3d().setColumn(0, desiredRight).setColumn(1, desiredUp).setColumn(2, desiredForward);
        Quaterniond rotation = new Quaterniond().setFromNormalized(desired.mul(current.transpose())).normalize();
        if (rotation.w < 0) rotation.set(-rotation.x, -rotation.y, -rotation.z, -rotation.w);
        double sineHalf = Math.sqrt(rotation.x * rotation.x + rotation.y * rotation.y + rotation.z * rotation.z);
        double scale = sineHalf < 1E-8 ? 2 : 2 * Math.atan2(sineHalf, rotation.w) / sineHalf;
        return new Vector3d(rotation.x, rotation.y, rotation.z).mul(scale);
    }

    public static Vector3d trackingUp(Vector3dc currentForward, Vector3dc currentUp, Vector3dc desiredForward) {
        // Transport the current up axis along the shortest aim rotation instead of adding an unrelated roll.
        Vector3d up = new Quaterniond().rotationTo(currentForward, desiredForward).transform(new Vector3d(currentUp));
        return upDirection(desiredForward, up, currentUp);
    }

    public static Vector3d upDirection(Vector3dc forward, Vector3dc radial, Vector3dc fallback) {
        Vector3d up = new Vector3d(radial).fma(-radial.dot(forward), forward);
        if (up.lengthSquared() < 1E-8) up.set(fallback).fma(-fallback.dot(forward), forward);
        // Vertical or collinear aim vectors must not normalize zero and poison every subsequent torque.
        if (up.lengthSquared() < 1E-8) {
            up.set(Math.abs(forward.y()) < 0.9 ? new Vector3d(0,1,0) : new Vector3d(1,0,0));
            up.fma(-up.dot(forward), forward);
        }
        return up.normalize();
    }

    public static double requiredAlignment(double distance) {
        // A practical 3-to-8 degree cone leaves room for physical turning lag; never demand sub-degree perfection.
        double degrees = Math.max(3, Math.min(8, Math.toDegrees(Math.atan2(3, Math.max(1, distance)))));
        return Math.cos(Math.toRadians(degrees));
    }
}
