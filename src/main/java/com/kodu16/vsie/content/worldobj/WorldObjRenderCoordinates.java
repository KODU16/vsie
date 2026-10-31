package com.kodu16.vsie.content.worldobj;

/** Shared math seam for large Sable storage coordinates and ship-local render-list ownership. */
public final class WorldObjRenderCoordinates {
    private WorldObjRenderCoordinates() { }
    public static float localVertex(float vertex, int storage, int origin, float offset) {
        // Subtract plot coordinates as integers first; float spacing exceeds one block near 20M.
        return (float) ((long) storage - origin) + vertex + offset;
    }
    public static boolean globalRenderer(boolean onShip) { return !onShip; }
    public static double[] centeredBounds(double[] bounds, double x, double y, double z) {
        // Sable resolves the owning plot from the box center, so keep it on the actual anchor.
        double dx = Math.max(Math.abs(bounds[0] - x), Math.abs(bounds[3] - x));
        double dy = Math.max(Math.abs(bounds[1] - y), Math.abs(bounds[4] - y));
        double dz = Math.max(Math.abs(bounds[2] - z), Math.abs(bounds[5] - z));
        return new double[]{x - dx, y - dy, z - dz, x + dx, y + dy, z + dz};
    }
}
