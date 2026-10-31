package com.kodu16.vsie.content.worldobj;

import org.joml.Matrix4f;
import org.joml.Matrix4d;

/** One local transform: translation, pivot, Z/Y/X rotation, scale, inverse pivot. */
public record WorldObjTransform(float px, float py, float pz, float sx, float sy, float sz,
                                float tx, float ty, float tz, float rx, float ry, float rz) {
    public static WorldObjTransform identity() {
        return new WorldObjTransform(0, 0, 0, 1, 1, 1, 0, 0, 0, 0, 0, 0);
    }

    public float[] values() {
        return new float[]{px, py, pz, sx, sy, sz, tx, ty, tz, rx, ry, rz};
    }

    public static WorldObjTransform from(float[] v) {
        if (v.length != 12) throw new IllegalArgumentException("Expected twelve transform values");
        for (float n : v) if (!Float.isFinite(n)) throw new IllegalArgumentException("Non-finite transform");
        for (int i = 0; i < 12; i++) {
            float limit = i >= 9 ? 36000 : 256;
            if (Math.abs(v[i]) > limit) throw new IllegalArgumentException("Transform exceeds local editing range");
        }
        for (int i = 3; i < 6; i++) {
            if (v[i] < 0.01F || v[i] > 64) throw new IllegalArgumentException("Scale must be between 0.01 and 64");
        }
        return new WorldObjTransform(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11]);
    }

    public Matrix4f matrix() {
        // Evaluate trigonometry in double precision before GPU conversion; float cos-from-sin loses near-90-degree angles.
        return new Matrix4f(new Matrix4d().translation(tx, ty, tz).translate(px, py, pz)
                .rotateZ(Math.toRadians(rz)).rotateY(Math.toRadians(ry))
                .rotateX(Math.toRadians(rx)).scale(sx, sy, sz).translate(-px, -py, -pz));
    }
}
