package com.kodu16.vsie.content.thruster.client.trailflame;

import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Replays the precision loss produced by building a 0.75-block tube in a twenty-million-block plot. */
class TrailRenderSpaceTest {
    @Test void nozzleCrossSectionDoesNotCollapseAfterLargePlotTranslations() {
        var bePose = new Matrix4f().translation(-20481024, 808, -20481024);
        var previous = bePose.invert(new Matrix4f()).transformPosition(new Vector3f(100, 2, 200));
        assertEquals(previous.x, previous.x + .375f);
        assertEquals(previous.x, previous.x - .375f);
        var camera = new Vector3d(30000000, 100, -30000000);
        var point = TrailRenderSpace.point(new Vector3d(camera).add(100, 2, 200), camera);
        assertEquals(100, point.x);
        assertEquals(.75f, (point.x + .375f) - (point.x - .375f));
        assertEquals(.75f, (point.z + .375f) - (point.z - .375f));
    }

    @Test void distantTrailKeepsItsLengthUnderCameraAndShipTranslation() {
        for (double translation : new double[]{0, 30000000, -30000000}) {
            var camera = new Vector3d(translation, 800, translation);
            var a = TrailRenderSpace.point(new Vector3d(camera).add(0, 0, -2000), camera);
            var b = TrailRenderSpace.point(new Vector3d(camera).add(200, 0, -2000), camera);
            assertEquals(200, a.distance(b), 1E-6);
            assertEquals(-2000, a.z);
        }
    }
}
