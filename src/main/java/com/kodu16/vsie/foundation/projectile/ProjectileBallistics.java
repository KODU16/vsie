package com.kodu16.vsie.foundation.projectile;

/** Weapon settings use blocks/second, while authoritative flight advances at twenty ticks/second. */
public final class ProjectileBallistics {
    public static final double BULLET_SPEED = 800.0 / 20;
    public static final double INFRA_SPEED = 1500.0 / 20;
    public static final float MISSILE_SPEED = 0;
    // The design speed was specified in km/h; convert before advancing flight in blocks per tick.
    public static final double MISSILE_MAX_SPEED = 3500.0 / 3.6 / 20;
    public static final int MISSILE_ACCELERATION_TICKS = 2 * 20;
    public static final int MISSILE_LIFETIME = 5 * 20;
    public static final int BULLET_LIFETIME = 3 * 20;
    public static final int INFRA_LIFETIME = 30;
    /** Guidance starts immediately while speed rises uniformly from rest to its cap over two seconds. */
    public static double missileSpeedAtAge(int age) {
        double fraction = Math.clamp(age / (double) MISSILE_ACCELERATION_TICKS, 0, 1);
        return MISSILE_SPEED + (MISSILE_MAX_SPEED - MISSILE_SPEED) * fraction;
    }
    private ProjectileBallistics() { }
}
