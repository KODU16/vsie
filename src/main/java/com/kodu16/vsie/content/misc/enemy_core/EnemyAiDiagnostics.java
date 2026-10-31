package com.kodu16.vsie.content.misc.enemy_core;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;

/** Only categorical changes trigger logging; moving coordinates, speed and energy are context, not state keys. */
public final class EnemyAiDiagnostics {
    public record State(String host, String target, String movement, String travel, String phase, String skill,
                        String firing, String reason, String obstacle) { }
    public record Transition(@Nullable State previous, State current, long previousStateTicks) { }
    private @Nullable State previous;
    private long sinceTick;

    public static String travelState(Vector3dc velocity, Vector3dc requested, @Nullable Vector3dc towardTarget) {
        // Classify direction changes without using continuously varying vectors as deduplication keys.
        double speed = velocity.length();
        if (speed < 0.25) return "STOPPED";
        if (requested.lengthSquared() > 1E-8 && velocity.dot(requested) < -0.05 * speed * requested.length())
            return "REVERSING";
        if (towardTarget == null || towardTarget.lengthSquared() < 1E-8) return "COASTING";
        double closingSpeed = velocity.dot(towardTarget) / towardTarget.length();
        return closingSpeed > 0.25 ? "CLOSING" : closingSpeed < -0.25 ? "OPENING" : "LATERAL";
    }

    public @Nullable Transition observe(State current, long gameTick) {
        if (current.equals(previous)) return null;
        Transition transition = new Transition(previous, current, previous == null ? 0 : Math.max(0, gameTick - sinceTick));
        previous = current;
        sinceTick = gameTick;
        return transition;
    }
}
