package com.kodu16.vsie.content.misc.enemy_core;

/** Pursuit uses a separate speed ceiling only while recovering distance outside the normal orbit. */
public final class EnemyPursuitSpeed {
    private EnemyPursuitSpeed() { }

    public static boolean requiresPursuit(double distance, double orbitRadius, boolean alreadyPursuing) {
        // Different entry/exit margins prevent speed-mode chatter near the edge of the orbit.
        double margin = alreadyPursuing ? Math.max(2, orbitRadius * 0.05) : Math.max(4, orbitRadius * 0.15);
        return distance > orbitRadius + margin;
    }

    public static double speedLimit(double normalSpeed, double maxSpeed, boolean pursuing) {
        return pursuing ? Math.max(normalSpeed, maxSpeed) : normalSpeed;
    }
}
