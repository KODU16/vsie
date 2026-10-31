package com.kodu16.vsie.content.thruster.client.trailflame;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/** Maximum trail length is distance along the curved trail, independent of sample spacing or ship speed. */
class TrailLengthLimitTest {
    private static List<Vector3d> clip(List<Vector3d> points, double limit) {
        return TrailLengthLimit.clipFromEnd(points, limit, Vector3d::distance,
                (from, to, fraction) -> new Vector3d(from).lerp(to, fraction));
    }
    @Test void highSpeedSampleIsCutAtExactBlockDistance() {
        var points = clip(List.of(new Vector3d(-100, 0, 0), new Vector3d()), 10);
        assertEquals(2, points.size());
        assertEquals(-10, points.getFirst().x, 1E-12);
        assertEquals(new Vector3d(), points.getLast());
    }
    @Test void corneredPathUsesArcLengthAndPreservesHead() {
        var points = clip(List.of(new Vector3d(0, 0, 0), new Vector3d(6, 0, 0), new Vector3d(6, 8, 0)), 10);
        assertEquals(new Vector3d(4, 0, 0), points.getFirst());
        assertEquals(new Vector3d(6, 8, 0), points.getLast());
        double length = 0;
        for (int i = 1; i < points.size(); i++) length += points.get(i - 1).distance(points.get(i));
        assertEquals(10, length, 1E-12);
    }
    @Test void zeroAndRepeatedSamplesRemainSafe() {
        assertTrue(clip(List.of(new Vector3d(), new Vector3d(1, 0, 0)), 0).isEmpty());
        assertEquals(List.of(new Vector3d()), clip(List.of(new Vector3d(), new Vector3d()), 10));
        assertTrue(clip(List.of(), 10).isEmpty());
    }
}
