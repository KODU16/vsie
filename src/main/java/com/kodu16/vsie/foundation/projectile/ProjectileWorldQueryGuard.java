package com.kodu16.vsie.foundation.projectile;

import net.minecraft.world.level.Level;

/** Prevents vanilla impact/explosion helpers from implicitly loading adjacent terrain. */
public final class ProjectileWorldQueryGuard implements AutoCloseable {
    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);
    private final boolean active;

    private ProjectileWorldQueryGuard(boolean active) {
        this.active = active;
        if (active) DEPTH.set(DEPTH.get() + 1);
    }

    public static ProjectileWorldQueryGuard enter(Level level) { return new ProjectileWorldQueryGuard(!level.isClientSide()); }
    public static boolean active() { return DEPTH.get() > 0; }
    @Override public void close() { if (active) DEPTH.set(DEPTH.get() - 1); }
}
