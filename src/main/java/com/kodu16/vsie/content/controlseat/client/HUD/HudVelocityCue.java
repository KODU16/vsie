package com.kodu16.vsie.content.controlseat.client.HUD;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Smooth packet-updated world velocity, while allowing the camera projection to respond immediately every frame. */
public final class HudVelocityCue {
    private final Vector3d velocity = new Vector3d();
    private boolean initialized;

    public Vector3dc sample(Vector3dc target, double seconds) {
        if (!Double.isFinite(target.x()) || !Double.isFinite(target.y()) || !Double.isFinite(target.z())) {
            reset();
            return velocity;
        }
        if (!initialized) {
            velocity.set(target);
            initialized = true;
        } else {
            double alpha = -Math.expm1(-Math.max(0, seconds) / 0.05);
            velocity.lerp(target, alpha);
        }
        return velocity;
    }

    public void reset() {
        velocity.zero();
        initialized = false;
    }
}
