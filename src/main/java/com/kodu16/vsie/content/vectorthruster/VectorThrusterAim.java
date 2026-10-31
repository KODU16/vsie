package com.kodu16.vsie.content.vectorthruster;

import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Inverts GeckoLib's RZ(-roll) RY(pi) RX(pi + pitch) nozzle rotations. */
public final class VectorThrusterAim {
    private static final double EPSILON = 1E-12;
    public record Angles(double roll, double pitch) { }
    public record Aim(Angles angles, double projectedDemand) { }
    private static final Aim NEUTRAL = new Aim(new Angles(0,0),0);
    private VectorThrusterAim() {}

    /** Visual-only adaptation of direction-based aiming: forces/torques remain owned by AeroIE flight control. */
    public static Aim solve(Vector3dc forceWorld, Vector3dc torqueWorld, Vector3dc leverShip,
                            Quaterniondc shipRotation, Vector3dc shipScale, Matrix3dc installation) {
        if (!finite(leverShip) || !finite(shipScale) || shipScale.x() <= 0 || shipScale.y() <= 0 || shipScale.z() <= 0
                || shipRotation == null || !Double.isFinite(shipRotation.lengthSquared()) || shipRotation.lengthSquared() < EPSILON) return NEUTRAL;
        // Snapshot rotation once. Torque and metric lever arm share this frame, including scaled Sable ships.
        Quaterniond inverse = new Quaterniond(shipRotation).normalize().conjugate();
        Vector3d demand = inverse.transform(copyFinite(forceWorld));
        Vector3d torque = inverse.transform(copyFinite(torqueWorld));
        Vector3d lever = new Vector3d(leverShip).mul(shipScale);
        double leverSquared = lever.lengthSquared();
        if (Double.isFinite(leverSquared) && leverSquared > EPSILON) demand.add(torque.cross(lever).div(leverSquared));
        if (!finite(demand) || demand.lengthSquared() <= EPSILON) return NEUTRAL;
        // Rendering applies ship scale after block installation, so invert in the opposite order.
        Vector3d modelForce = new Matrix3d(installation).transpose().transform(new Vector3d(demand)
                .mul(1/shipScale.x(),1/shipScale.y(),1/shipScale.z()));
        double[] angles = nozzleAngles(modelForce.negate());
        Vector3d actualForce = new Matrix3d(installation).transform(nozzleDirection(angles[0],angles[1]).negate()).mul(shipScale);
        if (!finite(actualForce) || actualForce.lengthSquared() <= EPSILON) return NEUTRAL;
        double projection = demand.dot(actualForce.normalize());
        // An impossible reverse demand must not leave an inactive nozzle tilted at an arbitrary stop.
        return Double.isFinite(projection) && projection > 0 ? new Aim(new Angles(angles[0],angles[1]),projection) : NEUTRAL;
    }

    /** Exact emitted +Y after the current Gecko spinner/nozzle bone rotations. */
    public static Vector3d nozzleDirection(double roll, double pitch) {
        roll = VectorThrusterLimits.clampAngle(roll); pitch = VectorThrusterLimits.clampAngle(pitch);
        double cosine = Math.cos(pitch);
        return new Vector3d(-Math.sin(roll)*cosine,-Math.cos(roll)*cosine,Math.sin(pitch));
    }

    private static boolean finite(Vector3dc vector) {
        return vector != null && Double.isFinite(vector.x()) && Double.isFinite(vector.y()) && Double.isFinite(vector.z());
    }
    private static Vector3d copyFinite(Vector3dc vector) { return finite(vector) ? new Vector3d(vector) : new Vector3d(); }

    /** Matches the block renderer; neutral local +Y thrust opposes the supplied nozzle facing. */
    public static Matrix3d installationBasis(int x, int y, int z) {
        if (y == -1) return new Matrix3d();
        if (y == 1) return new Matrix3d(-1,0,0, 0,-1,0, 0,0,1);
        if (x == 1) return new Matrix3d(0,1,0, -1,0,0, 0,0,1);
        if (x == -1) return new Matrix3d(0,-1,0, 1,0,0, 0,0,1);
        if (z == 1) return new Matrix3d(1,0,0, 0,0,-1, 0,1,0);
        if (z == -1) return new Matrix3d(1,0,0, 0,0,1, 0,-1,0);
        throw new IllegalArgumentException("Expected an axial block facing");
    }

    public static double[] nozzleAngles(Vector3d nozzleInModel) {
        if (!Double.isFinite(nozzleInModel.x) || !Double.isFinite(nozzleInModel.y)
                || !Double.isFinite(nozzleInModel.z) || nozzleInModel.lengthSquared() < 1.0E-12D) {
            return new double[]{0.0D, 0.0D};
        }
        // Zero deflection emits along -Y; two signed tilt axes preserve every lateral quadrant.
        double roll = Math.atan2(-nozzleInModel.x, -nozzleInModel.y);
        double pitch = Math.atan2(nozzleInModel.z, Math.hypot(nozzleInModel.x, nozzleInModel.y));
        return new double[]{VectorThrusterLimits.clampAngle(roll), VectorThrusterLimits.clampAngle(pitch)};
    }
}
