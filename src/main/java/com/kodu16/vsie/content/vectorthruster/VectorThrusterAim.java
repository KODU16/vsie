package com.kodu16.vsie.content.vectorthruster;

import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Let It Walk yaw/pitch order, adapted from its +Z jet frame to VSIE's neutral -Y nozzle. */
public final class VectorThrusterAim {
    private static final double EPSILON = 1E-12;
    private static final double HALF_PI = Math.PI / 2;
    private static final double SPINNER_Y = 4.195D / 16;
    private static final double SPINNER_Z = 0.00001D / 16;
    private static final double NOZZLE_Y = 6.39588D / 16;
    private static final double EMITTER_Y = 10.39588D / 16;
    // Keep the existing accessor/sync format: roll is the jet yaw mapped onto model Z.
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

    /** Like Let It Walk, transform the nozzle axis without translation and normalize it. */
    public static Vector3d nozzleDirection(double yaw, double pitch) {
        return nozzleTransform(yaw, pitch).transformDirection(new Vector3d(0, 1, 0)).normalize();
    }

    /** The emitter position uses the same transform as its direction, retaining VSIE's authored pivots. */
    public static Vector3d nozzleOrigin(double yaw, double pitch) {
        return nozzleTransform(yaw, pitch).transformPosition(new Vector3d(0, EMITTER_Y - NOZZLE_Y, 0));
    }

    /** Shared model transform: adapt the jet frame once, then apply yaw before local pitch. */
    private static Matrix4d nozzleTransform(double yaw, double pitch) {
        yaw = VectorThrusterLimits.clampAngle(yaw);
        pitch = VectorThrusterLimits.clampAngle(pitch);
        return new Matrix4d().translate(0, SPINNER_Y - 0.5D, SPINNER_Z)
                // RX(90) maps Let It Walk's +Z neutral axis to this model's -Y axis.
                .rotateX(HALF_PI).rotateY(yaw).rotateX(-HALF_PI)
                // Preserve the mesh's neutral half-turns and the separate spinner/nozzle pivots.
                .rotateY(Math.PI).translate(0, NOZZLE_Y - SPINNER_Y, -SPINNER_Z)
                .rotateX(Math.PI - pitch);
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
        // Invert the same RX(90) frame adapter before solving Let It Walk's RY(yaw) RX(pitch).
        Vector3d jetDirection = new Vector3d(nozzleInModel).rotateX(-HALF_PI);
        double yaw = Math.atan2(jetDirection.x, jetDirection.z);
        double pitch = Math.atan2(-jetDirection.y, Math.hypot(jetDirection.x, jetDirection.z));
        return new double[]{VectorThrusterLimits.clampAngle(yaw), VectorThrusterLimits.clampAngle(pitch)};
    }
}
