package com.kodu16.vsie.foundation.client;

import org.joml.Vector3dc;

/** Select depth clamping from the camera's position in an interpolated ship plot. */
public final class ControllerDepthClip {
    private ControllerDepthClip() { }
    public static boolean mayClamp(Vector3dc camera, Vector3dc min, Vector3dc max, Vector3dc scale) {
        if (!camera.isFinite() || !min.isFinite() || !max.isFinite() || !scale.isFinite()
                || scale.x() <= 0 || scale.y() <= 0 || scale.z() <= 0) return false;
        // A one-world-block envelope includes the near plane under ship rotation and non-unit scale.
        return camera.x() < min.x() - 1 / scale.x() || camera.x() > max.x() + 1 / scale.x()
                || camera.y() < min.y() - 1 / scale.y() || camera.y() > max.y() + 1 / scale.y()
                || camera.z() < min.z() - 1 / scale.z() || camera.z() > max.z() + 1 / scale.z();
    }
}
