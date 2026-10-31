package com.kodu16.vsie.foundation.projectile;

/** Dependency-free prediction limits shared by fast projectile rendering and regression tests. */
public final class ProjectileVisualMath {
    private ProjectileVisualMath() { }

    public static double snapDistanceSquared(double speed) {
        // Ordinary packet latency must not become a teleport just because a shot moves >48 blocks/tick.
        double distance = Math.max(48.0, speed * 4.0);
        return distance * distance;
    }

    public static double correction(double error, double speed) {
        double limit = Math.max(speed * 0.45, 0.25);
        return Math.max(-limit, Math.min(limit, error * 0.18));
    }
}
