package com.kodu16.vsie.content.controlseat.client.HUD;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Screen-space placement independent of the game renderer, including targets behind the camera. */
public final class TargetIndicatorLayout {
    public static final float MODEL_SCALE = 0.6f;
    public static final float MODEL_LENGTH = 46;
    private TargetIndicatorLayout() { }

    public record Placement(double x, double y, double directionX, double directionY) { }

    public static float modelScale(int width, int height) {
        return MODEL_SCALE * (float) Math.min(1, Math.min(width, height) / 240.0);
    }

    public static double anchorRadius(int width, int height) {
        // The closest side-arc edge is bounded by its 58-unit inner radius and 31-degree endpoint.
        double arcClearance = (width / 2) / 20 + 58 * Math.cos(Math.toRadians(31)) - 2;
        double available = arcClearance - MODEL_LENGTH * modelScale(width, height) - 4;
        // Include the entire rotated model, its antialias fringe and a gap; never just check the tail.
        return Math.max(0, Math.min(Math.min(24, Math.min(width, height) * 0.10), available));
    }

    public static Quaternionf orientation(Vector3fc viewDirection) {
        // Preserve all three camera-space components: front and rear bearings require different model tilts.
        return new Quaternionf().rotationTo(new Vector3f(0, -1, 0), viewDirection);
    }

    public static Placement place(double clipX, double clipY, double clipW, int width, int height) {
        if (!Double.isFinite(clipX) || !Double.isFinite(clipY) || !Double.isFinite(clipW)
                || width <= 0 || height <= 0) return null;
        if (clipW > 0 && Math.abs(clipX) <= clipW && Math.abs(clipY) <= clipW) return null;
        // Do not divide by a negative W: that would mirror the direction of rear-facing targets.
        double dx = clipX * width, dy = -clipY * height;
        double length = Math.hypot(dx, dy);
        if (length < 1E-8) {
            // Exactly behind has no unique bearing; point down consistently rather than flickering or producing NaN.
            dx = 0;
            dy = 1;
        } else {
            dx /= length;
            dy /= length;
        }
        double radius = anchorRadius(width, height);
        return new Placement(width * 0.5 + dx * radius, height * 0.5 + dy * radius, dx, dy);
    }
}
