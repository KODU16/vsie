package com.kodu16.vsie.content.thruster.client.trailflame;

final class TrailInterpolation {
    private TrailInterpolation() {
    }

    static double catmullRomClamped(double p0, double p1, double p2, double p3, double t) {
        double t2 = t * t;
        double t3 = t2 * t;
        double value = 0.5D * ((2.0D * p1) + (-p0 + p2) * t
                + (2.0D * p0 - 5.0D * p1 + 4.0D * p2 - p3) * t2
                + (-p0 + 3.0D * p1 - 3.0D * p2 + p3) * t3);
        // Function: high-speed sample gaps must not let spline tangents cross past either segment endpoint.
        return Math.max(Math.min(p1, p2), Math.min(Math.max(p1, p2), value));
    }
}
