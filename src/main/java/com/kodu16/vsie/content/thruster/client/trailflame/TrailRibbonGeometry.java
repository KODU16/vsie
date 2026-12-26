package com.kodu16.vsie.content.thruster.client.trailflame;

import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Stable camera-facing wake sections and near-plane clipping without changing stored world vertices. */
public final class TrailRibbonGeometry {
    private TrailRibbonGeometry() { }
    public record Clip(double start, double end) { }

    public static Clip clipNear(double fromDepth, double toDepth, double clearance) {
        if (fromDepth < clearance && toDepth < clearance) return null;
        double start = fromDepth < clearance ? (clearance - fromDepth) / (toDepth - fromDepth) : 0;
        double end = toDepth < clearance ? (clearance - fromDepth) / (toDepth - fromDepth) : 1;
        return new Clip(start, end);
    }

    public static Vector3f side(Vector3fc a, Vector3fc b, Vector3fc previous, Vector3f out) {
        float x = b.x() - a.x(), y = b.y() - a.y(), z = b.z() - a.z();
        float vx = -(a.x() + b.x()) * .5f, vy = -(a.y() + b.y()) * .5f, vz = -(a.z() + b.z()) * .5f;
        out.set(y * vz - z * vy, z * vx - x * vz, x * vy - y * vx);
        if (out.lengthSquared() < 1E-12f && previous != null) {
            float length = x * x + y * y + z * z;
            float projection = length > 1E-12f ? (previous.x() * x + previous.y() * y + previous.z() * z) / length : 0;
            out.set(previous.x() - projection * x, previous.y() - projection * y, previous.z() - projection * z);
        }
        if (out.lengthSquared() < 1E-12f) {
            if (x * x + z * z > 1E-12f) out.set(-z, 0, x);
            else out.set(0, z, -y);
        }
        if (out.lengthSquared() < 1E-12f) out.set(1, 0, 0);
        out.normalize();
        if (previous != null && out.dot(previous) < 0) out.negate();
        return out;
    }
}
