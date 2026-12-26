package com.kodu16.vsie.foundation.projectile;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

/** Space terrain traversal is bounded by designated footprints, including negative chunk coordinates. */
class DesignatedTerrainRayTest {
    private static long chunk(int x, int z) { return (x & 0xffffffffL) | ((z & 0xffffffffL) << 32); }

    @Test void emptySpaceAndUnrelatedChunksExecuteZeroVoxelPredicates() {
        var from = new Vector3d(0, 64, 0);
        var to = new Vector3d(1000000, 64, 0);
        for (var chunks : java.util.List.of(Set.<Long>of(), Set.of(chunk(1, 10)))) {
            int[] calls = {0};
            for (var segment : DesignatedTerrainRay.intersections(from, to, chunks, -64, 320)) {
                var a = new Vector3d(from).lerp(to, segment.enter());
                var b = new Vector3d(from).lerp(to, segment.exit());
                CollisionRay.trace(a.x, a.y, a.z, b.x, b.y, b.z, (x, y, z) -> { calls[0]++; return false; });
            }
            assertEquals(0, calls[0]);
        }
    }

    @Test void onlyIntersectedDesignatedChunksProduceOrderedSubsegments() {
        var from = new Vector3d(-100, 64, 8);
        var to = new Vector3d(100, 64, 8);
        var segments = DesignatedTerrainRay.intersections(from, to, Set.of(chunk(-2, 0), chunk(2, 0), chunk(0, 20)), -64, 320);
        assertEquals(2, segments.size());
        assertEquals(-2, segments.getFirst().chunkX());
        assertEquals(-32, new Vector3d(from).lerp(to, segments.getFirst().enter()).x, 1E-10);
        assertEquals(-16, new Vector3d(from).lerp(to, segments.getFirst().exit()).x, 1E-10);
        assertEquals(32, new Vector3d(from).lerp(to, segments.getLast().enter()).x, 1E-10);
        assertEquals(48, new Vector3d(from).lerp(to, segments.getLast().exit()).x, 1E-10);
    }
}
