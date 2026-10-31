package com.kodu16.vsie.content.worldobj;

import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;

/** Dependency-free screen projection and pivot compensation matching the custom editor's axis drags. */
public final class WorldObjGizmo {
    private WorldObjGizmo() { }
    public record Projection(Vector2f origin, Vector2f[] ends) { }

    public static Projection project(WorldObjTransform transform, boolean pivot, float pitch, float yaw,
                                     float zoom, float screenX, float screenY, float cx, float cy, float cz) {
        Matrix4f camera = new Matrix4f().rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(yaw));
        Vector3f position = camera.transformPosition(new Vector3f(
                transform.px() + transform.tx() - cx, transform.py() + transform.ty() - cy,
                transform.pz() + transform.tz() - cz));
        Vector2f origin = new Vector2f(screenX + position.x * zoom, screenY - position.y * zoom);
        Vector2f[] ends = new Vector2f[3];
        for (int axis = 0; axis < 3; axis++) {
            Vector3f direction = new Vector3f(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0);
            if (pivot) transform.matrix().transformDirection(direction);
            camera.transformDirection(direction);
            ends[axis] = new Vector2f(origin).add(direction.x * 1.1F * zoom, -direction.y * 1.1F * zoom);
        }
        return new Projection(origin, ends);
    }

    public static int nearestAxis(Projection projection, float x, float y) {
        int nearest = -1;
        float distance = 8;
        for (int axis = 0; axis < 3; axis++) {
            Vector2f direction = new Vector2f(projection.ends[axis]).sub(projection.origin);
            float lengthSquared = direction.lengthSquared();
            // An axis pointing into the camera has no usable screen-space drag direction.
            if (lengthSquared < 0.0121F) continue;
            float t = Math.clamp(new Vector2f(x, y).sub(projection.origin).dot(direction) / lengthSquared, 0, 1);
            float candidate = new Vector2f(projection.origin).add(direction.mul(t)).distance(x, y);
            if (candidate < distance) { nearest = axis; distance = candidate; }
        }
        return nearest;
    }

    public static float dragAmount(Projection projection, int axis, float dx, float dy) {
        Vector2f direction = new Vector2f(projection.ends[axis]).sub(projection.origin);
        float squared = direction.lengthSquared();
        return squared > 0.0121F ? (dx * direction.x + dy * direction.y) * 1.1F / squared : 0;
    }

    public static WorldObjTransform drag(WorldObjTransform transform, boolean pivot, int axis, float amount) {
        if (axis < 0 || axis > 2 || !Float.isFinite(amount)) throw new IllegalArgumentException("Invalid axis drag");
        float[] values = transform.values();
        if (pivot) {
            Vector3f delta = new Vector3f(axis == 0 ? amount : 0, axis == 1 ? amount : 0, axis == 2 ? amount : 0);
            Vector3f transformed = transform.matrix().transformDirection(new Vector3f(delta));
            // T(P + d) = T(P) when translation compensates by (rotation * scale - identity) * d.
            values[6] += transformed.x - delta.x; values[7] += transformed.y - delta.y; values[8] += transformed.z - delta.z;
            values[axis] += amount;
        } else values[6 + axis] += amount;
        return WorldObjTransform.from(values);
    }
}
