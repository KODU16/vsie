package com.kodu16.vsie.content.misc.enemy_cannon;

/** Normalizes a stored weapon deadline against the current world's clock and configured interval. */
public final class EnemyWeaponCooldown {
    private EnemyWeaponCooldown() { }
    public static long deadline(long stored, long now, long interval) {
        long allowance = Math.max(0, interval);
        long latest = now > Long.MAX_VALUE - allowance ? Long.MAX_VALUE : now + allowance;
        return Math.min(Math.max(0, stored), latest);
    }
}
