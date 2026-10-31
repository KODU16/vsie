package com.kodu16.vsie.content.misc.enemy_core;

import org.joml.Vector3dc;

/** Separates ordinary attack passes with an actual orbit interval; skills retain their own decision clock. */
public final class EnemyAttackCadence {
    public static final int ORBIT_TICKS = 60;
    private int remaining = ORBIT_TICKS;
    public void tick() { if (remaining > 0) remaining--; }
    // Returning to orbit must create a real dwell period rather than a one-tick phase label.
    public void beginOrbit() { remaining = ORBIT_TICKS; }
    public boolean canBeginAttack(boolean hasReadyWeapon) { return remaining == 0 && hasReadyWeapon; }
    public static boolean orbitVelocitySettled(Vector3dc actual, Vector3dc desired, double pathSpeed) {
        // Returning with a high outward velocity is still retreating, even after reaching the orbit radius.
        double tolerance = Math.max(1, pathSpeed * 0.25);
        return actual.distanceSquared(desired) <= tolerance * tolerance;
    }
    public int remainingTicks() { return remaining; }
}
