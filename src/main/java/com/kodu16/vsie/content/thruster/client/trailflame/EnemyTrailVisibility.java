package com.kodu16.vsie.content.thruster.client.trailflame;

/** Keeps enemy trails legible after short-path clipping and subpixel distant projection. */
public final class EnemyTrailVisibility {
    private EnemyTrailVisibility() { }
    public static boolean mayEmit(boolean wreck, double configuredLength) {
        // Alive engines retain wakes while coasting; wrecks cannot add any new samples.
        return !wreck && configuredLength > 0;
    }
    public static float sampleOpacity(float demandOpacity) {
        return demandOpacity > 0 ? Math.max(.55f, demandOpacity) : 0;
    }
    public static float spatialOpacity(float fraction) {
        float edge = Math.clamp(Math.min(fraction, 1 - fraction) / .12f, 0, 1);
        return edge * edge * (3 - 2 * edge);
    }
    public static float radius(float physicalRadius, double distance, double projectionY, int pixelHeight) {
        if (!(projectionY > 0) || pixelHeight <= 0 || !Double.isFinite(distance)) return physicalRadius;
        // A 1.5-pixel diameter prevents a distant narrow exhaust from disappearing between pixel centers.
        return (float) Math.max(physicalRadius, distance * 1.5 / (projectionY * pixelHeight));
    }
}
