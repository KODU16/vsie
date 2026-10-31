package com.kodu16.vsie.content.worldobj;

/** A soft point light lives in mesh-local coordinates, independent of Sable storage coordinates. */
public final class WorldObjLocalLight {
    private WorldObjLocalLight() { }

    public static float brightness(float x, float y, float z, float nx, float ny, float nz,
                                   float cx, float cy, float cz, float radius) {
        // A bright fill prevents black undersides; the point source still reveals surface orientation.
        float size = Math.max(1, radius);
        float lx = cx - size * 2 - x, ly = cy + size * 3 - y, lz = cz + size * 2 - z;
        double lengths = Math.sqrt((double) lx * lx + (double) ly * ly + (double) lz * lz)
                * Math.sqrt((double) nx * nx + (double) ny * ny + (double) nz * nz);
        float diffuse = lengths > 0 ? (float) Math.clamp((nx * lx + ny * ly + nz * lz) / lengths, 0, 1) : 0;
        return 0.8F + 0.2F * diffuse;
    }
}
