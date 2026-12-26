package com.kodu16.vsie.foundation.projectile;

import org.joml.Vector3dc;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Visits only explicitly designated chunk footprints, with no traversal of intervening void. */
public final class DesignatedTerrainRay {
    private DesignatedTerrainRay() { }
    public record Segment(int chunkX, int chunkZ, double enter, double exit) { }

    public static List<Segment> intersections(Vector3dc from, Vector3dc to, Iterable<Long> chunks,
                                               int minY, int maxY) {
        List<Segment> segments = new ArrayList<>();
        for (long packed : chunks) {
            int x = (int) packed, z = (int) (packed >> 32);
            double minX = x * 16.0, minZ = z * 16.0;
            double enter = SegmentHitMath.entry(from.x(), from.y(), from.z(), to.x(), to.y(), to.z(),
                    minX, minY, minZ, minX + 16, maxY, minZ + 16);
            if (Double.isNaN(enter)) continue;
            double exit = 1 - SegmentHitMath.entry(to.x(), to.y(), to.z(), from.x(), from.y(), from.z(),
                    minX, minY, minZ, minX + 16, maxY, minZ + 16);
            if (exit > enter) segments.add(new Segment(x, z, enter, exit));
        }
        segments.sort(Comparator.comparingDouble(Segment::enter));
        return segments;
    }
}
