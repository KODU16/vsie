package com.kodu16.vsie.content.controlseat;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Exercise real mouse accumulation and filtering, without creating a client or loading a world. */
class SeatMouseInputTest {
    @Test void defaultsGiveEqualAxesWithSmallFineControlAndABoundedFullScale() {
        var input = new SeatMouseInput();
        var settings = SeatMouseInput.Settings.DEFAULT;
        input.addDelta(100, 100, settings);
        var axes = input.sample(1, settings);
        assertEquals(axes.yaw(), axes.pitch(), 1E-12);
        assertTrue(axes.yaw() > 0.19 && axes.yaw() < 0.25);
        input.addDelta(10000, 10000, settings);
        axes = input.sample(1, settings);
        assertEquals(1, axes.yaw(), 1E-12);
        input.addDelta(-400, -400, settings);
        axes = input.sample(1, settings);
        assertEquals(0, axes.yaw(), 1E-12);
    }

    @Test void centerDeadzoneAndResetDoNotLeaveStoredMotion() {
        var input = new SeatMouseInput();
        input.addDelta(1, -1, SeatMouseInput.Settings.DEFAULT);
        assertEquals(new SeatMouseInput.Axes(0, 0), input.sample(0.05, SeatMouseInput.Settings.DEFAULT));
        input.addDelta(300, 300, SeatMouseInput.Settings.DEFAULT);
        input.sample(0.1, SeatMouseInput.Settings.DEFAULT);
        input.reset();
        assertEquals(new SeatMouseInput.Axes(0, 0), input.sample(0.1, SeatMouseInput.Settings.DEFAULT));
    }

    @Test void positionFilteringHasTheSameResponseAtDifferentFrameRates() {
        double expected = Double.NaN;
        for (int fps : new int[] {20, 60, 144}) {
            var input = new SeatMouseInput();
            input.addDelta(120, -80, SeatMouseInput.Settings.DEFAULT);
            SeatMouseInput.Axes axes = null;
            for (int i = 0; i < fps; i++) axes = input.sample(1.0 / fps, SeatMouseInput.Settings.DEFAULT);
            if (Double.isNaN(expected)) expected = axes.yaw();
            assertEquals(expected, axes.yaw(), 1E-12);
        }
    }

    @Test void velocityModeDependsOnMovementPerSecondAndReturnsToCenterWhenStopped() {
        var settings = new SeatMouseInput.Settings(400, 1, 1, 0.005, 1.15, 0.025, true, 600, false, false);
        for (int fps : new int[] {30, 60, 144}) {
            var input = new SeatMouseInput();
            SeatMouseInput.Axes axes = null;
            for (int i = 0; i < fps; i++) {
                input.addDelta(600.0 / fps, 600.0 / fps, settings);
                axes = input.sample(1.0 / fps, settings);
            }
            assertEquals(1, axes.yaw(), 1E-10);
            assertTrue(input.sample(0.25, settings).yaw() < 0.001);
        }
    }

    @Test void personalAxisSensitivityAndInversionAreAppliedOnce() {
        var settings = new SeatMouseInput.Settings(400, 2, 1, 0, 1, 0, false, 600, true, false);
        var input = new SeatMouseInput();
        input.addDelta(100, 100, settings);
        var axes = input.sample(0.05, settings);
        assertEquals(-0.5, axes.yaw(), 1E-12);
        assertEquals(0.25, axes.pitch(), 1E-12);
    }
}
