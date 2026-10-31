package com.kodu16.vsie.foundation.projectile;

/** Allocation-free voxel DDA until a hit is found; work grows with distance, never with chunk loading. */
public final class CollisionRay {
    private CollisionRay() { }
    @FunctionalInterface public interface Solid { boolean test(int x, int y, int z); }
    public record Hit(int x, int y, int z, int axis, int normal, double fraction, boolean inside) { }

    public static Hit trace(double x0, double y0, double z0, double x1, double y1, double z1, Solid solid) {
        // Traverse coarse cells directly instead of visiting their 64 fine blocks during flight.
        int cellSize = CollisionSnapshot.CELL_SIZE;
        x0 /= cellSize; y0 /= cellSize; z0 /= cellSize;
        x1 /= cellSize; y1 /= cellSize; z1 /= cellSize;
        double dx = x1-x0, dy = y1-y0, dz = z1-z0;
        if (!Double.isFinite(dx) || !Double.isFinite(dy) || !Double.isFinite(dz)) return null;
        int x = (int)Math.floor(x0), y = (int)Math.floor(y0), z = (int)Math.floor(z0);
        int sx = Double.compare(dx, 0), sy = Double.compare(dy, 0), sz = Double.compare(dz, 0);
        double tx = boundary(x0, dx, x, sx), ty = boundary(y0, dy, y, sy), tz = boundary(z0, dz, z, sz);
        double ix = dx == 0 ? Double.POSITIVE_INFINITY : 1/Math.abs(dx);
        double iy = dy == 0 ? Double.POSITIVE_INFINITY : 1/Math.abs(dy);
        double iz = dz == 0 ? Double.POSITIVE_INFINITY : 1/Math.abs(dz);
        double t = 0;
        int axis = 1, normal = 1;
        while (t <= 1) {
            if (solid.test(x*cellSize,y*cellSize,z*cellSize)) return new Hit(x*cellSize,y*cellSize,z*cellSize,axis,normal,t,t == 0);
            double next = Math.min(tx, Math.min(ty,tz));
            if (next > 1 || !Double.isFinite(next)) return null;
            // Advance tied axes together, avoiding spurious hits on cells only touched at an edge.
            if (tx <= next) { x += sx; tx += ix; axis = 0; normal = -sx; }
            if (ty <= next) { y += sy; ty += iy; axis = 1; normal = -sy; }
            if (tz <= next) { z += sz; tz += iz; axis = 2; normal = -sz; }
            t = Math.max(0, next);
        }
        return null;
    }

    private static double boundary(double origin, double delta, int cell, int step) {
        return delta == 0 ? Double.POSITIVE_INFINITY : ((step > 0 ? cell+1.0 : cell)-origin)/delta;
    }
}
