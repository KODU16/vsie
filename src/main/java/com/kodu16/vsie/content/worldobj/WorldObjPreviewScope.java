package com.kodu16.vsie.content.worldobj;

/** Rendering copied neighbors must never synchronize GUI-space poses back into the actual world. */
public final class WorldObjPreviewScope implements AutoCloseable {
    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);
    public WorldObjPreviewScope() { DEPTH.set(DEPTH.get() + 1); }
    public static boolean active() { return DEPTH.get() > 0; }
    @Override public void close() { DEPTH.set(Math.max(0, DEPTH.get() - 1)); }
}
