package com.kodu16.vsie.foundation.client;

import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Replay cockpit geometry entering the near plane while the camera moves within a large Sable plot. */
class ControllerDepthClipTest {
    private static final Vector3d MIN = new Vector3d(20481024, -809, 20481026);
    private static final Vector3d MAX = new Vector3d(20481041, -805, 20481038);

    @Test void cockpitGeometryRetainsNativeNearClipping() {
        var camera = new Vector3d(20481030, -807, 20481030);
        var clip = new Matrix4f().perspective((float) Math.toRadians(70), 16f / 9, .05f, 128)
                .transform(new Vector4f(0, 0, -.01f, 1));
        assertTrue(clip.z < -clip.w, "A cockpit vertex in front of the near plane must be clipped");
        assertFalse(ControllerDepthClip.mayClamp(camera, MIN, MAX, new Vector3d(1)),
                "Clamping this vertex to -w turns nearby hull surfaces into screen-sized flashing slabs");
    }

    @Test void nearbyCameraCrossingARotatedOrScaledShipsBoundaryStaysNearClipped() {
        assertFalse(ControllerDepthClip.mayClamp(new Vector3d(20481023.8, -807, 20481030),
                MIN, MAX, new Vector3d(2, .5, 2)));
    }

    @Test void distantShipsKeepTheirFarDistanceRendering() {
        assertTrue(ControllerDepthClip.mayClamp(new Vector3d(20479000, -807, 20481030),
                MIN, MAX, new Vector3d(1)));
    }
}
