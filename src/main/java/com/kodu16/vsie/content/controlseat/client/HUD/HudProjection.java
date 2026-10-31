package com.kodu16.vsie.content.controlseat.client.HUD;

import org.joml.Matrix4fc;
import org.joml.Vector3dc;
import org.joml.Vector4f;

/** Camera-relative HUD projection; HUD hints are deliberately independent of the world's far clip plane. */
public final class HudProjection {
    private HudProjection() { }
    public record Point(float x, float y, float pixelsPerWorldUnit) { }

    public static Point point(Vector3dc relative, Matrix4fc view, Matrix4fc projection, int width, int height) {
        return project(relative, 1, view, projection, width, height);
    }

    public static Point direction(Vector3dc direction, Matrix4fc view, Matrix4fc projection, int width, int height) {
        // Directions ignore camera/ship translation, so delayed position packets cannot shift the flight-path cue.
        return project(direction, 0, view, projection, width, height);
    }

    private static Point project(Vector3dc value, float w, Matrix4fc view, Matrix4fc projection, int width, int height) {
        if (width <= 0 || height <= 0 || !Double.isFinite(value.x())
                || !Double.isFinite(value.y()) || !Double.isFinite(value.z())) return null;
        Vector4f camera = view.transform(new Vector4f((float) value.x(), (float) value.y(), (float) value.z(), w));
        float depth = -camera.z;
        Vector4f clip = projection.transform(new Vector4f(camera));
        if (!(clip.w > 1E-4f) || !(depth > 1E-4f) || !Float.isFinite(clip.x)
                || !Float.isFinite(clip.y) || !Float.isFinite(clip.w)) return null;
        // Do not test clip.z: these through-wall labels remain visible beyond the terrain far plane.
        float x = (clip.x / clip.w + 1) * width * 0.5f;
        float y = (1 - clip.y / clip.w) * height * 0.5f;
        float scale = Math.abs(projection.m11()) * height * 0.5f / depth;
        return Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(scale) ? new Point(x, y, scale) : null;
    }
}
