package com.kodu16.vsie.foundation.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Enemy BERs may nest inside Sable's unlimited scope without re-reading GPU state or leaking it. */
class AeroIEEffectRenderPolicyTest {
    @Test void nearCameraGeometryKeepsNearClippingAcrossNestedRenderScopes() {
        var state = new State();
        AeroIEEffectRenderPolicy.renderUnlimited(state, false, () -> {
            assertFalse(state.clamp);
            AeroIEEffectRenderPolicy.renderUnlimited(state, true, () -> assertTrue(state.clamp));
            assertFalse(state.clamp, "A distant nested effect must restore the cockpit near-clipping mode");
            AeroIEEffectRenderPolicy.renderUnlimited(state, false, () -> assertFalse(state.clamp));
        });
        assertFalse(state.clamp);
        assertFalse(AeroIEEffectRenderPolicy.active(state));
    }

    @Test void nearCameraModeRestoresAnAlreadyClampedOuterCallerAfterAnException() {
        var state = new State();
        state.clamp = true;
        assertThrows(IllegalStateException.class, () -> AeroIEEffectRenderPolicy.renderUnlimited(state, false, () -> {
            assertFalse(state.clamp);
            throw new IllegalStateException("near draw failure");
        }));
        assertTrue(state.clamp);
        assertEquals(0x0201, state.function);
        assertFalse(AeroIEEffectRenderPolicy.active(state));
    }
    private static final class State implements AeroIEEffectRenderPolicy.State {
        float start = 20, end = 256;
        boolean clamp;
        int function = 0x0201, reads;
        public float fogStart() { reads++; return start; }
        public float fogEnd() { reads++; return end; }
        public boolean depthClamp() { reads++; return clamp; }
        public int depthFunction() { reads++; return function; }
        public void fog(float a, float b) { start = a; end = b; }
        public void depthClamp(boolean value) { clamp = value; }
        public void depthFunction(int value) { function = value; }
    }
    @Test void nestedDrawingRestoresOuterAndOriginalStateEvenWhenDrawingThrows() {
        var state = new State();
        assertThrows(IllegalStateException.class, () -> AeroIEEffectRenderPolicy.renderUnlimited(state, () -> {
            assertTrue(state.clamp);
            AeroIEEffectRenderPolicy.renderUnlimited(state, () -> assertTrue(AeroIEEffectRenderPolicy.active(state)));
            assertEquals(4, state.reads);
            throw new IllegalStateException("draw failure");
        }));
        assertEquals(20, state.start);
        assertEquals(256, state.end);
        assertFalse(state.clamp);
        assertEquals(0x0201, state.function);
        assertFalse(AeroIEEffectRenderPolicy.active(state));
    }
}
