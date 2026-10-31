package com.kodu16.vsie.content.controlseat.client.HUD;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Packet changes are smoothed in world velocity, without delaying camera motion in screen space. */
class HudVelocityCueTest {
    @Test void changedPacketsProduceIntermediateRenderFramesInsteadOfASingleJump() {
        var cue = new HudVelocityCue();
        cue.sample(new Vector3d(0, 0, -100), 1.0 / 60);
        double previous = 0;
        for (int frame = 0; frame < 6; frame++) {
            double x = cue.sample(new Vector3d(20, 0, -100), 1.0 / 60).x();
            assertTrue(x > previous && x < 20);
            previous = x;
        }
    }

    @Test void smoothingIsTimeBasedAndResetDropsThePreviousSeatsVelocity() {
        for (int fps : new int[] {20, 60, 144}) {
            var cue = new HudVelocityCue();
            cue.sample(new Vector3d(0, 0, -100), 0);
            for (int i = 0; i < fps; i++) cue.sample(new Vector3d(20, 0, -100), 1.0 / fps);
            assertEquals(20 * (1 - Math.exp(-20)), cue.sample(new Vector3d(20, 0, -100), 0).x(), 1E-10);
            cue.reset();
            assertEquals(new Vector3d(-50, 0, 0), cue.sample(new Vector3d(-50, 0, 0), 0));
        }
    }
}
