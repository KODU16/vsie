package com.kodu16.vsie.content.misc.enemy_core;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/** World-frame linear motion limits, independent of Minecraft and Sable runtime state. */
public final class EnemyCoreMotionLimits {
    private static final double LINEAR_RESPONSE = 0.28D;

    private EnemyCoreMotionLimits() { }

    /** Preserve the requested yaw while keeping a large ship's pitch within its steering envelope. */
    public static Vector3d limitedPitch(Vector3dc direction, Vector3dc fallback, double pitchLimit) {
        double horizontalLength = Math.hypot(direction.x(), direction.z());
        Vector3d horizontal = new Vector3d(direction.x(), 0, direction.z());
        if (horizontalLength < 1E-8) horizontal.set(fallback.x(), 0, fallback.z());
        if (horizontal.lengthSquared() < 1E-16) horizontal.set(0, 0, 1);
        double pitch = Math.clamp(Math.atan2(direction.y(), horizontalLength), -pitchLimit, pitchLimit);
        Vector3d forward = horizontal.normalize().mul(Math.cos(pitch));
        forward.y = Math.sin(pitch);
        return forward;
    }

    /** Separate altitude correction from forward thrust so the hull need not pitch to climb. */
    public static Vector3d horizontalFlightVelocity(Vector3dc coreForward, Vector3dc desired, double maxSpeed) {
        Vector3d horizontal = forwardFlightVelocity(new Vector3d(coreForward.x(), 0, coreForward.z()),
                new Vector3d(desired.x(), 0, desired.z()), maxSpeed);
        horizontal.y = desired.y();
        return clampMagnitude(horizontal, maxSpeed);
    }

    public static Vector3d forwardFlightVelocity(Vector3dc coreForward, Vector3dc desiredVelocity, double maxSpeed) {
        // Ordinary flight thrust follows the nose; brake for side/rear courses instead of translating sideways.
        if (coreForward.lengthSquared() < 1E-12 || desiredVelocity.lengthSquared() < 1E-12) return new Vector3d();
        Vector3d forward = new Vector3d(coreForward).normalize();
        double requestedSpeed = Math.min(maxSpeed, desiredVelocity.length());
        double alignment = Math.max(0, Math.min(1, forward.dot(desiredVelocity) / desiredVelocity.length()));
        return forward.mul(requestedSpeed * alignment);
    }

    public static Vector3d velocityChange(Vector3dc current, Vector3dc desiredWorldVelocity,
                                          double maxSpeed, double maxAcceleration, double seconds) {
        Vector3d target = clampMagnitude(new Vector3d(desiredWorldVelocity), maxSpeed);
        boolean overspeed = current.lengthSquared() > maxSpeed * maxSpeed;
        if (overspeed) {
            // Reduced settings or external impulses must not cause an instantaneous, unbounded velocity snap.
            target = clampMagnitude(new Vector3d(current), maxSpeed);
        }
        Vector3d delta = target.sub(current);
        if (!overspeed) delta.mul(LINEAR_RESPONSE);
        // Limit the combined vector once: tangential, centripetal and position corrections share one budget.
        return clampMagnitude(delta, maxAcceleration * seconds);
    }

    public static Vector3d velocityChange(Vector3dc current, Vector3dc desiredWorldVelocity,
                                          double maxSpeed, double maxAcceleration, double seconds, boolean attacking) {
        if (!attacking) return velocityChange(current, desiredWorldVelocity, maxSpeed, maxAcceleration, seconds);
        // Combat may brake/turn faster, but neither target motion nor an overspeed starting state may bypass world speed.
        Vector3d target = clampMagnitude(new Vector3d(desiredWorldVelocity), maxSpeed);
        Vector3d next = new Vector3d(current).lerp(target, LINEAR_RESPONSE);
        return clampMagnitude(next, maxSpeed).sub(current);
    }

    private static Vector3d clampMagnitude(Vector3d vector, double limit) {
        double length = vector.length();
        if (length > limit) vector.mul(limit / length);
        return vector;
    }
}
