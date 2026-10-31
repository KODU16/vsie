package com.kodu16.vsie.foundation.projectile;

/** Allocation-free segment/box intersection, shared by loaded terrain and entity sweeps. */
public final class SegmentHitMath {
    private SegmentHitMath() { }

    /** Reject a box touched only at t=0 while moving away; never bias the actual contact position. */
    public static double forwardEntry(double ax, double ay, double az, double bx, double by, double bz,
                                      double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        double first=entry(ax,ay,az,bx,by,bz,minX,minY,minZ,maxX,maxY,maxZ);
        if (Double.isNaN(first)) return first;
        double last=1-entry(bx,by,bz,ax,ay,az,minX,minY,minZ,maxX,maxY,maxZ);
        return last>0 ? first : Double.NaN;
    }

    public static double entry(double ax, double ay, double az, double bx, double by, double bz,
                               double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        double first = 0, last = 1;
        for (int axis = 0; axis < 3; axis++) {
            double start = axis == 0 ? ax : axis == 1 ? ay : az;
            double delta = (axis == 0 ? bx : axis == 1 ? by : bz) - start;
            double min = axis == 0 ? minX : axis == 1 ? minY : minZ;
            double max = axis == 0 ? maxX : axis == 1 ? maxY : maxZ;
            if (Math.abs(delta) < 1.0E-12) {
                if (start < min || start > max) return Double.NaN;
                continue;
            }
            double a = (min - start) / delta, b = (max - start) / delta;
            first = Math.max(first, Math.min(a,b));
            last = Math.min(last, Math.max(a,b));
            if (first > last) return Double.NaN;
        }
        return first;
    }
}
