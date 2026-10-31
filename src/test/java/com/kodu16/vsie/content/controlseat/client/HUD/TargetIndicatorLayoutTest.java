package com.kodu16.vsie.content.controlseat.client.HUD;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Protect the screen/rear transition and fixed-radius anchor, where projection signs are easy to reverse. */
class TargetIndicatorLayoutTest {
    @Test void visibleTargetsNeedNoIndicator() {
        assertNull(TargetIndicatorLayout.place(0, 0, 1, 640, 360));
        assertNull(TargetIndicatorLayout.place(1, -1, 1, 640, 360));
        assertNotNull(TargetIndicatorLayout.place(1.01, 0, 1, 640, 360));
    }

    @Test void crossingTheCameraPlaneDoesNotMirrorTheBearing() {
        var front = TargetIndicatorLayout.place(2, 1, 1, 640, 360);
        var behind = TargetIndicatorLayout.place(2, 1, -1, 640, 360);
        assertEquals(front, behind);
        assertTrue(behind.directionX() > 0);
        assertTrue(behind.directionY() < 0);
        var directlyBehind = TargetIndicatorLayout.place(0, 0, -1, 640, 360);
        assertEquals(0, directlyBehind.directionX());
        assertEquals(1, directlyBehind.directionY());
    }

    @Test void anchorStaysOnTheSameCircleAtEveryBearingAndAspectRatio() {
        for (int[] size : new int[][] {{640, 360}, {360, 640}, {160, 90}}) {
            double radius = TargetIndicatorLayout.anchorRadius(size[0], size[1]);
            for (double angle = 0; angle < Math.PI * 2; angle += 0.1) {
                var point = TargetIndicatorLayout.place(Math.cos(angle) * 2, Math.sin(angle) * 2,
                        -1, size[0], size[1]);
                assertEquals(radius, Math.hypot(point.x() - size[0] * 0.5, point.y() - size[1] * 0.5), 1E-8);
                assertEquals(1, Math.hypot(point.directionX(), point.directionY()), 1E-8);
            }
        }
    }

    @Test void theEntireRotatedArrowClearsTheSideArcsAtEveryViewportSize() {
        // A sphere enclosing every model vertex also bounds every possible projected rotation.
        for (int width : new int[] {160, 240, 360, 640, 960, 1920}) {
            for (int height : new int[] {90, 180, 240, 360, 720, 1080}) {
                double extent = TargetIndicatorLayout.anchorRadius(width, height)
                        + TargetIndicatorLayout.MODEL_LENGTH * TargetIndicatorLayout.modelScale(width, height) + 2;
                double closestArcX = (width / 2) / 20 + 58 * Math.cos(Math.toRadians(31)) - 2;
                assertTrue(extent < closestArcX, "Arrow overlaps a side arc at " + width + "x" + height);
                assertTrue(TargetIndicatorLayout.anchorRadius(width, height) <= 24);
            }
        }
    }

    @Test void modelOrientationRetainsTargetDepthAndTheCrossSection() {
        // Same screen bearing, different target depth: the actual 3-D arrow must tilt differently.
        for (float depth : new float[] {-3, 0, 3}) {
            var direction = new org.joml.Vector3f(1, -1, depth).normalize();
            var rotation = TargetIndicatorLayout.orientation(direction);
            var tip = rotation.transform(new org.joml.Vector3f(0, -1, 0));
            assertTrue(tip.equals(direction, 1E-6f));
            var finA = rotation.transform(new org.joml.Vector3f(1, 0, 0));
            var finB = rotation.transform(new org.joml.Vector3f(0, 0, 1));
            assertEquals(0, finA.dot(finB), 1E-6);
            assertEquals(0, finA.dot(tip), 1E-6);
            assertEquals(0, finB.dot(tip), 1E-6);
        }
    }

    @Test void invalidFramesCannotProduceANonfiniteIndicator() {
        assertNull(TargetIndicatorLayout.place(Double.NaN, 0, 1, 640, 360));
        assertNull(TargetIndicatorLayout.place(2, 0, Double.POSITIVE_INFINITY, 640, 360));
        assertNull(TargetIndicatorLayout.place(2, 0, 1, 0, 360));
    }
}
