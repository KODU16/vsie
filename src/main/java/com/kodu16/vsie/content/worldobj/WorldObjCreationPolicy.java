package com.kodu16.vsie.content.worldobj;

/** Pure creation invariants: explicit anchors preserve geometry and never form zero-mass Sable ships. */
public final class WorldObjCreationPolicy {
    public static final double ANCHOR_MASS = 1.0;
    private WorldObjCreationPolicy() { }

    public static WorldObjTransform initialTransform(int w, int h, int d, int dx, int dy, int dz) {
        return WorldObjTransform.from(new float[]{w / 2F, h / 2F, d / 2F, 1, 1, 1, dx, dy, dz, 0, 0, 0});
    }
}
