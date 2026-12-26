package com.kodu16.vsie.content.misc.enemy_core.client;

/** Convert a physical explosion radius into a readable, FOV-aware projected footprint. */
public final class EnemyDestructionVisibility {
    public static final double SIZE_MULTIPLIER = 1.35;
    public static final double MINIMUM_DIAMETER_PIXELS = 32;
    private EnemyDestructionVisibility() { }
    public record Sample(org.joml.Vector3d offset, double particleRadius) { }

    public static Sample sample(org.joml.Vector3dc direction, double relativeDistance, double relativeRadius, double cloudRadius) {
        // Position and sprite radius share one observer-local scale, preserving the cloud's spatial distribution.
        return new Sample(new org.joml.Vector3d(direction).mul(relativeDistance * cloudRadius), relativeRadius * cloudRadius);
    }

    public static double radius(double physicalRadius, double distance, double projectionY, int height) {
        double enlarged = Math.max(0, physicalRadius) * SIZE_MULTIPLIER;
        if (!(projectionY > 0) || height <= 0 || !Double.isFinite(distance)) return enlarged;
        return Math.max(enlarged, Math.max(0, distance) * MINIMUM_DIAMETER_PIXELS / (projectionY * height));
    }
}
