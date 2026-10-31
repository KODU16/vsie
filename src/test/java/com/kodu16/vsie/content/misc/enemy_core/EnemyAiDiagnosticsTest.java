package com.kodu16.vsie.content.misc.enemy_core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Deduplicate unchanged AI states without hiding rapid A-B-A reversals or changes of target. */
class EnemyAiDiagnosticsTest {
    private static EnemyAiDiagnostics.State state(String target, String motion) {
        return new EnemyAiDiagnostics.State("ship", target, motion, "CLOSING", "AIMING", "NONE", "NOT_ALIGNED", "TRACKING", "NONE");
    }

    @Test void firstObservationIsReportedAndUnchangedTicksRemainSilent() {
        var log = new EnemyAiDiagnostics();
        var state = state("player", "NORMAL_APPROACH");
        assertNull(log.observe(state, 10).previous());
        for (int tick = 11; tick < 1000; tick++) assertNull(log.observe(state, tick));
    }

    @Test void stateDurationCountsAllSilentTicksAndReversalsArePreserved() {
        var log = new EnemyAiDiagnostics();
        var approach = state("player", "NORMAL_APPROACH");
        var retreat = state("player", "NORMAL_RETREAT");
        log.observe(approach, 100);
        assertNull(log.observe(approach, 110));
        var transition = log.observe(retreat, 130);
        assertEquals(30, transition.previousStateTicks());
        assertEquals(approach, transition.previous());
        assertEquals(retreat, transition.current());
        assertEquals(1, log.observe(approach, 131).previousStateTicks());
    }

    @Test void aTargetChangeIsVisibleEvenWhenTheMovementDoesNotChange() {
        var log = new EnemyAiDiagnostics();
        log.observe(state("player-a", "NORMAL_APPROACH"), 10);
        assertNotNull(log.observe(state("ship-b", "NORMAL_APPROACH"), 11));
    }

    @Test void actualTravelDirectionReversalsAreVisibleEvenWithinOneAiPhase() {
        var target = new org.joml.Vector3d(0,0,1);
        assertEquals("CLOSING", EnemyAiDiagnostics.travelState(new org.joml.Vector3d(0,0,8), new org.joml.Vector3d(0,0,8), target));
        assertEquals("OPENING", EnemyAiDiagnostics.travelState(new org.joml.Vector3d(0,0,-8), new org.joml.Vector3d(0,0,-8), target));
        assertEquals("REVERSING", EnemyAiDiagnostics.travelState(new org.joml.Vector3d(0,0,8), new org.joml.Vector3d(0,0,-8), target));
        assertEquals("STOPPED", EnemyAiDiagnostics.travelState(new org.joml.Vector3d(), new org.joml.Vector3d(0,0,8), target));
    }

    @Test void worldTimeRollbackCannotProduceNegativeDurations() {
        var log = new EnemyAiDiagnostics();
        log.observe(state("player", "NORMAL_APPROACH"), 100);
        assertEquals(0, log.observe(state("player", "NORMAL_RETREAT"), 50).previousStateTicks());
    }
}
