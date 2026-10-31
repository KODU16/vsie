package com.kodu16.vsie.content.misc.enemy_core;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/** A two-leg flank route using player view or ship travel direction, with a live rear-attack check. */
public final class EnemyBackstabManeuver {
    public static final int APPROACH_TIMEOUT_TICKS = 100;
    private final Vector3d behind;
    private final Vector3d flank;
    private boolean flanked;
    private final boolean front;

    public EnemyBackstabManeuver(Vector3dc playerLook, Vector3dc relativeShipPosition) {
        this(playerLook, relativeShipPosition, false);
    }

    public EnemyBackstabManeuver(Vector3dc playerLook, Vector3dc relativeShipPosition, boolean front) {
        this.front = front;
        // Frontal attack mirrors only the destination hemisphere; it retains the safe two-leg flank route.
        behind = new Vector3d(playerLook).normalize().mul(front ? 1 : -1);
        flank = new Vector3d(playerLook).cross(0, 1, 0);
        if (flank.lengthSquared() < 1E-8) flank.set(playerLook).cross(1, 0, 0);
        flank.normalize();
        if (flank.dot(relativeShipPosition) < 0) flank.negate();
        flanked = relativeShipPosition.dot(behind) > 0;
    }

    public void retargetShipTravel(Vector3dc direction) {
        retarget(direction);
    }

    public void retarget(Vector3dc direction) {
        Vector3d nextBehind = new Vector3d(direction).normalize().mul(front ? 1 : -1);
        // A sharp heading reversal needs another flank leg instead of a shortcut through the target.
        if (behind.dot(nextBehind) < 0.5) flanked = false;
        behind.set(nextBehind);
        Vector3d nextFlank = new Vector3d(direction).cross(0, 1, 0);
        if (nextFlank.lengthSquared() < 1E-8) nextFlank.set(direction).cross(1, 0, 0);
        nextFlank.normalize();
        if (nextFlank.dot(flank) < 0) nextFlank.negate();
        flank.set(nextFlank);
    }

    public static int timeBudgetTicks(double radius, double maxSpeed) {
        // Include final braking with the same gain and tolerance as the actual maneuver.
        double routeSeconds = 2 * Math.sqrt(2) * Math.max(0, radius) / Math.max(0.1, maxSpeed);
        double tolerance = arrivalTolerance(radius);
        double settlingSeconds = 2 * Math.log(Math.max(1, Math.sqrt(2) * radius / tolerance)) / positionGain(radius, maxSpeed);
        return (int) Math.ceil(Math.max(20, Math.min(120, 2 * routeSeconds + settlingSeconds + 2)) * 20);
    }

    private static double positionGain(double radius, double maxSpeed) {
        // Use configured speed on long legs, with bounded gain to brake without oscillating.
        return Math.max(0.8, Math.min(2, 2 * maxSpeed / Math.max(1, radius)));
    }

    private static double arrivalTolerance(double radius) {
        // A large orbit must not count a point tens of blocks from the rear waypoint as arrived.
        return Math.max(1, Math.min(4, radius * 0.05));
    }

    public static Vector3d approachVelocity(Vector3dc destination, Vector3dc position,
                                             double radius, double maxSpeed) {
        Vector3d correction = new Vector3d(destination).sub(position).mul(positionGain(radius, maxSpeed));
        double speed = correction.length();
        if (speed > maxSpeed) correction.mul(maxSpeed / speed);
        return correction;
    }

    public static Vector3d shipTravelDirection(Vector3dc velocity, Vector3dc previousDirection) {
        // A stopped ship retains its latest travel direction rather than switching to a pilot's view.
        if (velocity.lengthSquared() > 1E-8) return new Vector3d(velocity).normalize();
        if (previousDirection.lengthSquared() > 1E-8) return new Vector3d(previousDirection).normalize();
        return new Vector3d(0, 0, 1);
    }

    public Vector3d waypoint(Vector3dc playerPosition, Vector3dc shipPosition, double radius) {
        Vector3d side = new Vector3d(playerPosition).fma(radius, flank);
        if (side.distance(shipPosition) <= Math.max(4, radius * 0.15)) flanked = true;
        // The caller refreshes the reference heading so turning players cannot leave an obsolete rear waypoint.
        return flanked ? new Vector3d(playerPosition).fma(radius, behind) : side;
    }

    public Vector3d rearPosition(Vector3dc playerPosition, double radius) {
        return new Vector3d(playerPosition).fma(radius, behind);
    }

    public boolean ready(Vector3dc playerPosition, Vector3dc shipPosition, Vector3dc liveLook, double radius) {
        Vector3d destination = new Vector3d(playerPosition).fma(radius, behind);
        return destination.distance(shipPosition) <= arrivalTolerance(radius)
                && isOnAttackSide(playerPosition, shipPosition, liveLook);
    }

    public boolean isOnAttackSide(Vector3dc target, Vector3dc position, Vector3dc look) {
        return isBehind(target, position, front ? new Vector3d(look).negate() : look);
    }

    public static boolean isBehind(Vector3dc playerPosition, Vector3dc shipPosition, Vector3dc liveLook) {
        Vector3d offset = new Vector3d(shipPosition).sub(playerPosition);
        double length = offset.length();
        double lookLength = liveLook.length();
        // At least 120 degrees from the current view; never fire merely because an old waypoint was behind.
        return length > 1E-8 && lookLength > 1E-8 && offset.dot(liveLook) / (length * lookLength) <= -0.5;
    }
}
