package com.kodu16.vsie.foundation.projectile;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Scope only CBC flight reads; native impact/explosion reads regain normal world access. */
public final class CbcCachedContext implements AutoCloseable {
    private static final ThreadLocal<CbcCachedContext> CURRENT = new ThreadLocal<>();
    private final CbcCachedContext previous;
    private final ServerLevel level;
    private final ProjectileWorldQueryGuard guard;
    private int rayDepth;
    private boolean impact;
    private CbcCachedContext(ServerLevel level) {
        this.level = level; previous = CURRENT.get(); guard=ProjectileWorldQueryGuard.enter(level); CURRENT.set(this);
    }
    public static CbcCachedContext enter(ServerLevel level) { return new CbcCachedContext(level); }
    public static boolean active() { return CURRENT.get() != null; }
    public static void beginImpact() { var c = CURRENT.get(); if (c != null) c.impact = true; }
    public static void beginRay() { var c = CURRENT.get(); if (c != null) c.rayDepth++; }
    public static void endRay() { var c = CURRENT.get(); if (c != null) c.rayDepth--; }
    public static boolean nonLoadingRead(ServerLevel level, BlockPos pos) {
        var c = CURRENT.get();
        return c != null && c.level == level && (c.rayDepth > 0 || !c.impact)
                && level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null;
    }
    @Override public void close() {
        guard.close();
        if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
    }
}
