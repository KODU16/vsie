package com.kodu16.vsie.foundation.client;

import java.util.Collection;
import java.util.ArrayList;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/** Separates render-distance policy from the OpenGL backend for offline regression checks. */
public final class AeroIEEffectRenderPolicy {
    private AeroIEEffectRenderPolicy() { }
    private record Scope(State state, boolean clampDepth) { }
    private static final ThreadLocal<Scope> ACTIVE = new ThreadLocal<>();
    public static boolean active(State state) {
        var scope = ACTIVE.get();
        return scope != null && scope.state == state;
    }

    public interface State {
        float fogStart();
        float fogEnd();
        boolean depthClamp();
        int depthFunction();
        void fog(float start, float end);
        void depthClamp(boolean enabled);
        void depthFunction(int function);
    }

    public static void renderUnlimited(State state, Runnable draw) {
        renderUnlimited(state, true, draw);
    }

    public static void renderUnlimited(State state, boolean clampDepth, Runnable draw) {
        // A renderer inside Sable's unlimited batch must not query/reset the same OpenGL state again.
        Scope previous = ACTIVE.get();
        if (previous != null && previous.state == state && previous.clampDepth == clampDepth) { draw.run(); return; }
        float start = state.fogStart(), end = state.fogEnd();
        boolean clamp = state.depthClamp();
        int depthFunction = state.depthFunction();
        ACTIVE.set(new Scope(state, clampDepth));
        try {
            // Finite uniforms avoid NaNs in custom shaders; neither bound depends on the chunk view distance.
            state.fog(1.0E30F, 2.0E30F);
            // Near-camera ship geometry must retain native near clipping while distant batches may clamp depth.
            state.depthClamp(clampDepth);
            // Far-clamped fragments have depth 1, equal to untouched sky; LESS would discard them again.
            state.depthFunction(0x0203); // GL_LEQUAL, keeping terrain occlusion and the original projection intact.
            draw.run();
        } finally {
            try {
                state.depthFunction(depthFunction);
                state.depthClamp(clamp);
                state.fog(start, end);
            } finally {
                if (previous == null) ACTIVE.remove(); else ACTIVE.set(previous);
            }
        }
    }

    public static <T> void renderBatches(Collection<T> particles, Predicate<T> unlimited,
                                         BiConsumer<Collection<T>, Boolean> draw) {
        Boolean first = null;
        boolean mixed = false;
        for (T particle : particles) {
            boolean owned = unlimited.test(particle);
            if (first == null) first = owned;
            else if (first != owned) { mixed = true; break; }
        }
        if (first == null) return;
        if (!mixed) {
            // Most batches have one owner; avoid allocating/copying thousands of particles every frame.
            draw.accept(particles, first);
            return;
        }
        var owned = new ArrayList<T>();
        var foreign = new ArrayList<T>();
        for (T particle : particles) (unlimited.test(particle) ? owned : foreign).add(particle);
        // Photon may batch equal materials from different mods; never remove another mod's distance/fog policy.
        draw.accept(foreign, false);
        draw.accept(owned, true);
    }
}
