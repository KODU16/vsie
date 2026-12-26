package com.kodu16.vsie.content.thruster.client.trailflame;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Retained emissions survive engine shutdown and fade by their individual birth time. */
class TrailRetentionTest {
    @Test void retainsSixSecondsThenFadesForOneSecond() {
        assertEquals(1, TrailRetention.opacity(5.99, 6));
        assertEquals(1, TrailRetention.opacity(6, 6));
        assertEquals(.5, TrailRetention.opacity(6.5, 6));
        assertEquals(0, TrailRetention.opacity(7, 6));
        var history = new TrailRetention<String>();
        history.record("emission", 0, .5f, 6);
        history.prune(120, 6);
        assertEquals(1, history.points().size());
        assertEquals(.25f, history.alphas(130, 6).getFirst());
        history.prune(140, 6);
        assertTrue(history.isEmpty());
    }

    @Test void changingDurationAndStoppingEmissionDoNotRenewOldSamples() {
        var history = new TrailRetention<Integer>();
        history.record(1, 0, 1, 6);
        history.record(2, 40, 1, 6);
        assertEquals(java.util.List.of(.5f, 1f), history.alphas(130, 6));
        history.prune(100, 2);
        assertTrue(history.isEmpty());
        for (int tick = 0; tick < 20000; tick++) history.record(tick, tick, 1, 1000);
        assertTrue(history.points().size() <= 256);
    }

    @Test void frameSamplesPreserveTheOldCurveWithoutTheLegacyPointCap() {
        var history = new TrailRetention<Integer>();
        // A fast renderer must retain all frame samples throughout the six-second hold.
        for (int frame = 0; frame < 600; frame++) history.recordFrame(frame, frame / 5.0, 1, 6);
        var frozen = history.points();
        assertEquals(600, frozen.size());
        history.recordFrame(600, 120, 1, 6);
        assertEquals(frozen, history.points().subList(0, 600));
        assertEquals(1f, history.alphas(120, 6).getFirst());
        assertEquals(.5f, history.alphas(130, 6).getFirst());
        history.prune(140.0, 6);
        assertEquals(1, history.points().getFirst());
    }

    @Test void frameClockRejectsDuplicateAndOutOfOrderSamples() {
        var history = new TrailRetention<String>();
        history.recordFrame("first", .25, 1, 6);
        history.recordFrame("duplicate", .25, 1, 6);
        history.recordFrame("old", .1, 1, 6);
        history.recordFrame("invalid", Double.NaN, 1, 6);
        assertEquals(java.util.List.of("first"), history.points());
    }

    @Test void interruptedEmissionStartsAnUnconnectedSegment() {
        var history = new TrailRetention<String>();
        history.recordFrame("a", 0, 1, 6);
        history.recordFrame("b", .2, 1, 6);
        history.endEmission();
        history.recordFrame("c", 40.5, 1, 6);
        var segments = history.segments();
        assertEquals(segments.get(0), segments.get(1));
        assertNotEquals(segments.get(1), segments.get(2));
        // Restarting an engine does not reset the age of the wake left behind.
        assertEquals(.5f, history.alphas(130, 6).getFirst());
    }
}
