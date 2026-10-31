package com.kodu16.vsie.content.misc.enemy_core;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/** A normal attack owns a finite approach budget, independent of whether any weapon is ready. */
public final class EnemyAttackRun {
    private final double initialDistance;
    private final double clearance;
    private final Vector3d previousPosition;
    private double traveled;

    public EnemyAttackRun(Vector3dc position, double initialDistance, double clearance) {
        previousPosition = new Vector3d(position);
        this.initialDistance = initialDistance;
        this.clearance = clearance;
    }

    public static Vector3d approachVelocity(Vector3dc targetVelocity, Vector3dc attackDirection,
                                             double maxSpeed, boolean aligned) {
        // Preserve the approach distance while turning; otherwise a fast ship retreats before it can aim once.
        return new Vector3d(targetVelocity).fma(aligned ? maxSpeed : 0, attackDirection);
    }

    public boolean shouldRetreat(Vector3dc position, double currentDistance) {
        traveled += previousPosition.distance(position);
        previousPosition.set(position);
        // Either closing half the original gap or traveling half its length ends the pass, even if shots fail.
        return currentDistance <= Math.max(initialDistance * 0.5, clearance) || traveled >= initialDistance * 0.5;
    }

    // Expose approach progress for transition logs without advancing the maneuver a second time.
    public double initialDistance() { return initialDistance; }
    public double traveled() { return traveled; }
    public double turnDistance() { return Math.max(initialDistance * 0.5, clearance); }

    public boolean permitsShot(Vector3dc position, double currentDistance) {
        return currentDistance > Math.max(initialDistance * 0.5, clearance)
                && traveled + previousPosition.distance(position) < initialDistance * 0.5;
    }
}
