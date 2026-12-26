package com.kodu16.vsie.content.thruster.client.trailflame;

import org.joml.Vector3dc;
import org.joml.Vector3f;

/** Camera-relative vertices avoid round trips through Sable's multi-million-block float plot coordinates. */
public final class TrailRenderSpace {
    private TrailRenderSpace() { }
    public static Vector3f point(Vector3dc world, Vector3dc camera) {
        // Subtract in doubles first; the resulting mesh never inherits a block-entity plot translation.
        return new Vector3f((float) (world.x() - camera.x()), (float) (world.y() - camera.y()),
                (float) (world.z() - camera.z()));
    }
}
