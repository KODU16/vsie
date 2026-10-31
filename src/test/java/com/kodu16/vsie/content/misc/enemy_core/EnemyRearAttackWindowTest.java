package com.kodu16.vsie.content.misc.enemy_core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.kodu16.vsie.content.misc.enemy_core.EnemyRearAttackWindow.State.*;

/** Rear fire lasts at most three seconds, with live aim/rear checks and no timer restarts. */
class EnemyRearAttackWindowTest {
    @Test void onlyRearAndAlignedStartsTheThreeSecondWindow() {
        var window = new EnemyRearAttackWindow();
        assertEquals(WAITING, window.update(10, false, true));
        assertEquals(WAITING, window.update(20, true, false));
        assertFalse(window.started());
        assertEquals(FIRING, window.update(100, true, true));
        assertTrue(window.started());
    }

    @Test void continuousFireHasExactlySixtyEligibleTicks() {
        var window = new EnemyRearAttackWindow();
        for (long tick = 100; tick < 160; tick++) {
            assertEquals(FIRING, window.update(tick, true, true));
            assertTrue(window.contains(tick));
        }
        assertEquals(FINISHED, window.update(160, true, true));
        assertFalse(window.contains(160));
        assertEquals(FINISHED, window.update(200, true, true));
    }

    @Test void losingAimPausesFireWithoutExtendingTheDeadline() {
        var window = new EnemyRearAttackWindow();
        assertEquals(FIRING, window.update(100, true, true));
        assertEquals(PAUSED, window.update(110, true, false));
        assertEquals(PAUSED, window.update(140, true, false));
        assertEquals(FIRING, window.update(159, true, true));
        assertEquals(FINISHED, window.update(160, true, true));
    }

    @Test void leavingTheRearEndsTheSkillInsteadOfResumingLater() {
        var window = new EnemyRearAttackWindow();
        window.update(100, true, true);
        assertEquals(FINISHED, window.update(101, false, true));
        assertFalse(window.contains(101));
        assertEquals(FINISHED, window.update(102, true, true));
    }

    @Test void perRoundChecksRejectTheExactDeadlineEvenBeforeTheCoreTicks() {
        var window = new EnemyRearAttackWindow();
        window.update(100, true, true);
        assertTrue(window.contains(159));
        assertFalse(window.contains(160));
        assertFalse(window.contains(161));
    }
}
