package com.kodu16.vsie.foundation.client;

import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Offline-testable sampling seam for Photon 2.1.4 trail compatibility. */
public final class PhotonTrailMath {
    public static final float FIXED_STEP_SECONDS = 1.0F / 20;
    // ParticleEmitter can contain nested Trail/AraTrail particles: every emitter shares this history phase.
    public static final float HISTORY_PARTIAL = 0.0F;
    private PhotonTrailMath() { }

    public static int subdivisions(float length, float spacing) {
        // Distance, not distance squared; cap per-segment work even after a large sync correction.
        return Math.max(1, Math.min(64, (int) Math.ceil(length / Math.max(spacing,0.05F))));
    }

    public static Vector3f normalize(Vector3f vector, Vector3fc fallback) {
        if (vector.isFinite() && Float.isFinite(vector.lengthSquared()) && vector.lengthSquared() > 1.0E-12F) return vector.normalize();
        vector.set(fallback);
        if (vector.isFinite() && Float.isFinite(vector.lengthSquared()) && vector.lengthSquared() > 1.0E-12F) return vector.normalize();
        return vector.set(1,0,0);
    }

    public static boolean straight(Vector3fc before, Vector3fc a, Vector3fc b, Vector3fc after) {
        double x = b.x()-a.x(), y = b.y()-a.y(), z = b.z()-a.z();
        double length = x*x+y*y+z*z;
        if (length < 1.0E-12) return true;
        double px = a.x()-before.x(), py = a.y()-before.y(), pz = a.z()-before.z();
        double nx = after.x()-b.x(), ny = after.y()-b.y(), nz = after.z()-b.z();
        double previous = px*px+py*py+pz*pz, next = nx*nx+ny*ny+nz*nz;
        // Straight high-speed traces need only their original samples, not dozens of collinear spline points.
        return (previous < 1.0E-12 || (px*x+py*y+pz*z)/Math.sqrt(previous*length) > 0.999)
                && (next < 1.0E-12 || (nx*x+ny*y+nz*z)/Math.sqrt(next*length) > 0.999);
    }

    public static float interpolate(float p0, float p1, float p2, float p3, float t) {
        float t2 = t*t, t3 = t2*t;
        float result = 0.5F * (2*p1 + (-p0+p2)*t + (2*p0-5*p1+4*p2-p3)*t2 + (-p0+3*p1-3*p2+p3)*t3);
        // Irregular packet intervals must not throw spline vertices beyond this segment's endpoints.
        return Math.max(Math.min(p1,p2),Math.min(Math.max(p1,p2),result));
    }
}
