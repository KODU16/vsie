package com.kodu16.vsie.content.misc.enemy_core;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Count-based propulsion authority shared by cruise, pursuit, combat and emergency braking. */
public final class EnemyPropulsion {
    public static final int MAX_CONFIGURED_THRUSTERS = Integer.MAX_VALUE;
    private EnemyPropulsion() { }
    public static double fraction(int count, int maximum) {
        return count <= 0 || maximum <= 0 ? 0 : Math.min(1, count / (double) maximum);
    }
    public static Vector3d boundedDelta(Vector3dc current, Vector3dc requested, double acceleration, double seconds) {
        // Zero authority must yield an exact zero, including after external velocity changes.
        if (!(acceleration > 0) || !(seconds > 0)) return new Vector3d();
        Vector3d delta = new Vector3d(requested).sub(current);
        double limit = Math.max(0, acceleration) * Math.max(0, seconds);
        double length = delta.length();
        if (length > limit) delta.mul(limit / length);
        return delta;
    }

    /** Combat skips cruise response smoothing but still respects the configured final acceleration ceiling. */
    public static Vector3d boundedDelta(Vector3dc current, Vector3dc requested, double maxSpeed,
                                        double acceleration, double seconds, boolean accelerationUnlocked) {
        if (!accelerationUnlocked) return boundedDelta(current, requested, acceleration, seconds);
        // Lost propulsion still prevents impulses, and skills retain the world-speed ceiling.
        if (!(acceleration > 0) || !(seconds > 0)) return new Vector3d();
        Vector3d next = new Vector3d(requested);
        double length = next.length();
        if (length > maxSpeed) next.mul(Math.max(0, maxSpeed) / length);
        return boundedDelta(current, next, acceleration, seconds);
    }
}
