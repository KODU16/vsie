package com.kodu16.vsie.content.controlseat.client.HUD;

import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Regression seams for packet-position jitter, large coordinates and world-plane clipping. */
class HudProjectionTest {
    private static Matrix4f projection() {
        return new Matrix4f().perspective((float) Math.toRadians(70), 16f / 9, 0.05f, 64);
    }

    @Test void directionsIgnoreTranslationAndRetainFractionalScreenCoordinates() {
        var direction = new Vector3d(0.123, 0.234, -1);
        var expected = HudProjection.direction(direction, new Matrix4f(), projection(), 640, 360);
        var actual = HudProjection.direction(direction, new Matrix4f().translation(500, -20, 300), projection(), 640, 360);
        assertEquals(expected.x(), actual.x(), 1E-5);
        assertEquals(expected.y(), actual.y(), 1E-5);
        assertTrue(Math.abs(expected.x() - Math.round(expected.x())) > 0.01);
    }

    @Test void labelsRemainProjectableBeyondTheWorldFarPlane() {
        var clip = projection().transform(new Vector4f(0, 0, -512, 1));
        assertTrue(clip.z > clip.w, "The old world pass clips this marker");
        var point = HudProjection.point(new Vector3d(0, 0, -512), new Matrix4f(), projection(), 640, 360);
        assertNotNull(point);
        assertEquals(320, point.x(), 1E-5);
        assertEquals(180, point.y(), 1E-5);
    }

    @Test void commonHighSpeedTranslationAtLargeWorldCoordinatesDoesNotMoveTheMarker() {
        var offset = new Vector3d(4.25, 1.125, -128);
        var expected = HudProjection.point(offset, new Matrix4f(), projection(), 640, 360);
        for (int frame = 0; frame < 120; frame++) {
            var camera = new Vector3d(30000000 + frame * 128.0 / 60, 100, -30000000);
            var target = new Vector3d(camera).add(offset);
            var actual = HudProjection.point(target.sub(camera), new Matrix4f(), projection(), 640, 360);
            assertEquals(expected.x(), actual.x(), 1E-5);
            assertEquals(expected.y(), actual.y(), 1E-5);
        }
    }

    @Test void currentCameraRotationAndFovAffectTheDirectionImmediately() {
        var direction = new Vector3d(0.2, 0, -1);
        var a = HudProjection.direction(direction, new Matrix4f(), projection(), 640, 360);
        var b = HudProjection.direction(direction, new Matrix4f().rotationY(0.1f), projection(), 640, 360);
        var c = HudProjection.direction(direction, new Matrix4f(),
                new Matrix4f().perspective((float) Math.toRadians(100), 16f / 9, 0.05f, 64), 640, 360);
        assertNotEquals(a.x(), b.x());
        assertTrue(Math.abs(c.x() - 320) < Math.abs(a.x() - 320));
        assertNull(HudProjection.direction(new Vector3d(0, 0, 1), new Matrix4f(), projection(), 640, 360));
    }
}
