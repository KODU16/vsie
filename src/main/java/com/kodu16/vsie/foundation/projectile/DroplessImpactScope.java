package com.kodu16.vsie.foundation.projectile;

/** Blocks synchronous item/XP spawns from inventory removal as well as ordinary block loot. */
public final class DroplessImpactScope implements AutoCloseable {
    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);
    private boolean closed;

    private DroplessImpactScope() { DEPTH.set(DEPTH.get() + 1); }
    public static DroplessImpactScope enter() { return new DroplessImpactScope(); }
    public static boolean active() { return DEPTH.get() > 0; }

    @Override public void close() {
        // Nested callbacks must not leak drop suppression into unrelated gameplay.
        if (!closed) {
            int depth = DEPTH.get() - 1;
            if (depth == 0) DEPTH.remove(); else DEPTH.set(depth);
            closed = true;
        }
    }
}
