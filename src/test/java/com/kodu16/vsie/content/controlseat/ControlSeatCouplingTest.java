package com.kodu16.vsie.content.controlseat;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Coupling behavior uses server ticks, never elapsed wall-clock time or incoming packet count. */
class ControlSeatCouplingTest {
    @Test void modeSwitchesAreIndependentPersistentToggles() {
        var state=new ControlSeatCoupling();
        assertEquals(0,state.modes());
        state.toggle(ControlSeatCoupling.THROTTLE);
        state.toggle(ControlSeatCoupling.FORCE);
        assertEquals(5,state.modes());
        state.clearInput();
        assertEquals(5,state.modes());
        state.toggle(ControlSeatCoupling.THROTTLE);
        assertEquals(4,state.modes());
        state.setModes(0xFF);
        assertEquals(7,state.modes());
    }

    @Test void bothDirectionsHoldFullThrottleAndReleaseInExactlyTwentyTicks() {
        for (int direction : new int[]{-1,1}) {
            var state=new ControlSeatCoupling();
            state.setModes(ControlSeatCoupling.THROTTLE);
            int throttle=0;
            for (int tick=0;tick<40;tick++) {
                state.input(direction>0,direction<0,false,false,tick);
                throttle=state.tickThrottle(throttle,tick);
                assertEquals(direction*100,throttle);
            }
            state.input(false,false,false,false,40);
            for (int release=1;release<=20;release++) {
                throttle=state.tickThrottle(throttle,39+release);
                assertEquals(direction*(100-release*5),throttle);
            }
        }
    }

    @Test void receivingMorePacketsOrDuplicateTickCallsCannotAccelerateTheReturn() {
        var state=new ControlSeatCoupling(); state.setModes(1);
        int throttle=100;
        for (int tick=1;tick<=20;tick++) {
            for (int packet=0;packet<30;packet++) state.input(false,false,false,false,tick);
            throttle=state.tickThrottle(throttle,tick);
            for (int pass=0;pass<10;pass++) assertEquals(throttle,state.tickThrottle(throttle,tick));
            assertEquals(100-tick*5,throttle);
        }
    }

    @Test void opposingInputsNeutralizeAndChangingDirectionImmediatelyReversesFullThrottle() {
        var state=new ControlSeatCoupling(); state.setModes(1);
        state.input(true,false,false,false,0);
        assertEquals(100,state.tickThrottle(0,0));
        state.input(false,true,false,false,1);
        assertEquals(-100,state.tickThrottle(100,1));
        state.input(true,true,false,false,2);
        assertEquals(-95,state.tickThrottle(-100,2));
        state.setModes(0);
        assertEquals(37,state.tickThrottle(37,3));
    }

    @Test void assistCouplingDisablesOnlyWhileHeldAndHonorsAcceleratorSafety() {
        var state=new ControlSeatCoupling(); state.setModes(6);
        assertTrue(state.forceAssist(false,false));
        assertTrue(state.torqueAssist(false));
        state.input(false,false,true,true,0);
        assertFalse(state.forceAssist(true,false));
        assertFalse(state.torqueAssist(true));
        state.input(false,false,false,false,1);
        assertTrue(state.forceAssist(false,false));
        assertTrue(state.torqueAssist(false));
        assertFalse(state.forceAssist(true,true));
        state.setModes(0);
        assertFalse(state.forceAssist(false,false));
        assertFalse(state.torqueAssist(false));
    }

    @Test void lostInputAndDimensionClockChangesReleaseHeldOverridesWithoutClearingModes() {
        var state=new ControlSeatCoupling(); state.setModes(7);
        state.input(true,false,true,true,100);
        assertEquals(100,state.tickThrottle(0,100));
        assertEquals(95,state.tickThrottle(100,111));
        assertTrue(state.forceAssist(false,false));
        assertTrue(state.torqueAssist(false));
        state.input(false,true,true,true,200);
        assertEquals(45,state.tickThrottle(50,1));
        assertEquals(7,state.modes());
    }
}
