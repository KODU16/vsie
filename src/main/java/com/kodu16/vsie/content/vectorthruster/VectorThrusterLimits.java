package com.kodu16.vsie.content.vectorthruster;

/** Shared visual limits keep server state, saved angles and client interpolation within the same mechanical stops. */
public final class VectorThrusterLimits {
    public static final float MAX_ANGLE_DEGREES = 30.0F;
    public static final double MAX_ANGLE_RADIANS = Math.toRadians(MAX_ANGLE_DEGREES);

    private VectorThrusterLimits() {}

    public static double clampAngle(double radians) {
        if (!Double.isFinite(radians)) return 0.0D;
        return Math.max(-MAX_ANGLE_RADIANS, Math.min(MAX_ANGLE_RADIANS, radians));
    }
}
