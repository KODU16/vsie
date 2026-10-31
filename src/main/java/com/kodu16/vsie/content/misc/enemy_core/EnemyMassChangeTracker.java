package com.kodu16.vsie.content.misc.enemy_core;

import java.util.UUID;

/** Runtime-only mass baseline; loading or changing host ships never counts as damage or repair. */
public final class EnemyMassChangeTracker {
    private UUID host;
    private double previous = Double.NaN;

    public double sample(UUID ship, double mass) {
        if (ship == null || !Double.isFinite(mass) || mass <= 0) { reset(); return 0; }
        if (!ship.equals(host) || !Double.isFinite(previous)) {
            host = ship;
            previous = mass;
            return 0;
        }
        double delta = mass - previous;
        // Ignore rigid-body floating-point noise, retaining small changes until they reach a visible amount.
        if (Math.abs(delta) < Math.max(0.0001, Math.ulp(mass) * 8)) return 0;
        previous = mass;
        return delta;
    }

    public void reset() { host = null; previous = Double.NaN; }
}
