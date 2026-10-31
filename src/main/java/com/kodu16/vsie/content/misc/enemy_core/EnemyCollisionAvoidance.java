package com.kodu16.vsie.content.misc.enemy_core;

import org.joml.Vector3d;
import org.joml.Vector3dc;
import java.util.List;

/** Swept Minkowski boxes reject unsafe velocities, including moving obstacles and high-speed tunneling. */
public final class EnemyCollisionAvoidance {
    public static final double LOOKAHEAD_SECONDS = 0.75;
    private EnemyCollisionAvoidance() { }

    public record Obstacle(Vector3dc min, Vector3dc max, Vector3dc velocity, String diagnosticLabel) {
        // Retain the geometry-only constructor used by isolated movement tests.
        public Obstacle(Vector3dc min, Vector3dc max, Vector3dc velocity) { this(min, max, velocity, "UNKNOWN"); }
    }

    public static @org.jetbrains.annotations.Nullable Obstacle firstThreat(
            Vector3dc position, Vector3dc velocity, Vector3dc halfSize, List<Obstacle> obstacles) {
        if (!com.kodu16.vsie.config.EnemyAiServerConfig.avoidanceEnabled()) return null;
        // Diagnostic probe reuses the exact collision predicate and never changes the selected velocity.
        Vector3d min = new Vector3d(), max = new Vector3d(), relative = new Vector3d();
        for (var obstacle : obstacles)
            if (!safeObstacle(position, velocity, halfSize, obstacle, min, max, relative)) return obstacle;
        return null;
    }

    public static Vector3d steer(Vector3dc position, Vector3dc desired, Vector3dc halfSize,
                                 List<Obstacle> obstacles, double maxSpeed) {
        Vector3d requested = capped(new Vector3d(desired), maxSpeed);
        // Bypass all swept tests and direction probes while retaining the normal flight speed limit.
        if (!com.kodu16.vsie.config.EnemyAiServerConfig.avoidanceEnabled()) return requested;
        if (safe(position, requested, halfSize, obstacles)) return requested;
        Vector3d best = null;
        double bestScore = -Double.MAX_VALUE;
        // Test zero and the 26 neighboring directions only when the original course is obstructed.
        for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
            Vector3d candidate = new Vector3d(x, y, z);
            if (candidate.lengthSquared() > 0) candidate.normalize().mul(maxSpeed);
            if (!safe(position, candidate, halfSize, obstacles)) continue;
            double score = -candidate.distanceSquared(requested);
            if (score > bestScore) { best = candidate; bestScore = score; }
        }
        // No collision-free velocity may exist when externally surrounded; braking minimizes further displacement.
        return best == null ? new Vector3d() : best;
    }

    public static boolean safe(Vector3dc position, Vector3dc velocity, Vector3dc halfSize, List<Obstacle> obstacles) {
        if (!com.kodu16.vsie.config.EnemyAiServerConfig.avoidanceEnabled()) return true;
        // Reuse scratch vectors across thousands of terrain boxes and all direction probes.
        Vector3d min = new Vector3d(), max = new Vector3d(), relative = new Vector3d();
        for (var obstacle : obstacles) {
            if (!safeObstacle(position, velocity, halfSize, obstacle, min, max, relative)) return false;
        }
        return true;
    }

    private static boolean safeObstacle(Vector3dc position, Vector3dc velocity, Vector3dc halfSize,
                                        Obstacle obstacle, Vector3d min, Vector3d max, Vector3d relative) {
        min.set(obstacle.min).sub(halfSize).sub(1.5, 1.5, 1.5);
        max.set(obstacle.max).add(halfSize).add(1.5, 1.5, 1.5);
        relative.set(velocity).sub(obstacle.velocity);
        if (inside(position, min, max)) {
            // When spawned in overlapping safety margins, allow escape through the nearest face.
            int face = nearestFace(position, min, max);
            double outward = relative.get(face / 2) * (face % 2 == 0 ? -1 : 1);
            if (outward <= 1E-8) return false;
        } else if (intersects(position, relative.mul(LOOKAHEAD_SECONDS), min, max)) return false;
        return true;
    }

    private static boolean inside(Vector3dc p, Vector3dc min, Vector3dc max) {
        return p.x() > min.x() && p.x() < max.x() && p.y() > min.y() && p.y() < max.y()
                && p.z() > min.z() && p.z() < max.z();
    }

    private static int nearestFace(Vector3dc p, Vector3dc min, Vector3dc max) {
        int face = 0;
        double nearest = Double.MAX_VALUE;
        for (int axis = 0; axis < 3; axis++) {
            double low = p.get(axis) - min.get(axis), high = max.get(axis) - p.get(axis);
            if (low < nearest) { nearest = low; face = axis * 2; }
            if (high < nearest) { nearest = high; face = axis * 2 + 1; }
        }
        return face;
    }

    private static boolean intersects(Vector3dc start, Vector3dc delta, Vector3dc min, Vector3dc max) {
        double enter = 0, exit = 1;
        for (int axis = 0; axis < 3; axis++) {
            double speed = delta.get(axis), coordinate = start.get(axis);
            if (Math.abs(speed) < 1E-8) {
                if (coordinate < min.get(axis) || coordinate > max.get(axis)) return false;
            } else {
                double a = (min.get(axis) - coordinate) / speed, b = (max.get(axis) - coordinate) / speed;
                enter = Math.max(enter, Math.min(a, b));
                exit = Math.min(exit, Math.max(a, b));
                if (enter > exit) return false;
            }
        }
        // Touching a boundary while moving away is an escape, not a new impact.
        return exit > 1E-8 && enter < 1;
    }

    private static Vector3d capped(Vector3d velocity, double maximum) {
        if (velocity.lengthSquared() > maximum * maximum) velocity.normalize().mul(maximum);
        return velocity;
    }
}
