package com.kodu16.vsie.content.thruster;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Shared fixed-thruster throttle distribution; physics remains owned by the controller. */
public final class ThrusterVisualDemand {
    private ThrusterVisualDemand() { }
    public static double throttle(Vector3dc direction, Vector3dc lever, Vector3dc force, Vector3dc torque,
                                  double forceCapacity, double torqueCapacity, double sameFacingCapacity) {
        if (!finite(direction) || !finite(lever) || !finite(force) || !finite(torque)
                || direction.lengthSquared() < 1E-12 || !Double.isFinite(forceCapacity)
                || !Double.isFinite(torqueCapacity) || !Double.isFinite(sameFacingCapacity)) return 0;
        Vector3d axis = new Vector3d(direction).normalize();
        Vector3d turnAxis = new Vector3d(lever).cross(axis);
        double turnLength = turnAxis.length();
        if (turnLength > 1E-6) turnAxis.div(turnLength); else turnAxis.zero();
        double forceLength = force.length(), torqueLength = torque.length();
        double linearAlignment = forceLength > 1E-6 ? Math.max(0, -axis.dot(force) / forceLength) : 0;
        double angularAlignment = torqueLength > 1E-6 ? Math.max(0, turnAxis.dot(torque) / torqueLength) : 0;
        double peers = Math.max(forceCapacity, sameFacingCapacity);
        double demandRatio = forceLength > 1E-6 && peers > 1E-6 ? Math.min(1, forceLength / peers) : 0;
        double torqueRatio = forceCapacity > 1E-6 ? torqueCapacity / forceCapacity : 0;
        // Matching nozzles share one facing-group budget, rather than dividing each engine's share twice.
        return Math.max(0, Math.min(1, linearAlignment * demandRatio + angularAlignment * torqueRatio));
    }
    public static float flameLength(float current, float target, float maxStep) {
        float safeTarget = Float.isFinite(target) ? Math.max(0, target) : 0;
        float safeCurrent = Float.isFinite(current) ? Math.max(0, current) : 0;
        float step = Float.isFinite(maxStep) ? Math.max(0, maxStep) : 0;
        float delta = safeTarget - safeCurrent;
        return Math.abs(delta) <= step ? safeTarget : safeCurrent + Math.signum(delta) * step;
    }
    private static boolean finite(Vector3dc vector) {
        return vector != null && Double.isFinite(vector.x()) && Double.isFinite(vector.y()) && Double.isFinite(vector.z());
    }
}
