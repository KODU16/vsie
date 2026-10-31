package com.kodu16.vsie.content.vectorthruster;

import org.joml.Matrix3dc;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.joml.Vector3d;

/** Separates engine utilization from the nozzle pose and its interpolation. */
public final class VectorThrusterThrottle {
    private VectorThrusterThrottle() {}

    public static double calculate(Vector3dc force, Vector3dc torque, Vector3dc lever,
                                   Quaterniondc rotation, Vector3dc scale, Matrix3dc installation,
                                   double selfCapacity, double facingCapacity, double torqueLimitRatio) {
        double capacity = Math.max(selfCapacity, facingCapacity);
        if (!Double.isFinite(capacity)) capacity = selfCapacity;
        // Thrust is still along the installed axis; gimbal pose is visual-only in AeroIE.
        Vector3d axis = rotation.transform(new Vector3d(installation.m10(),installation.m11(),installation.m12()).mul(scale));
        if (!finite(axis) || axis.lengthSquared() < 1E-12) return 0;
        axis.normalize();
        double linear = 0;
        if (finite(force) && force.lengthSquared() > 1E-12 && capacity > 1E-6) {
            double length = force.length();
            linear = Math.max(0, axis.dot(force)/length) * Math.min(1,length/capacity);
        }
        // Match fixed thrusters: angular impulse selects a torque direction, not a force magnitude.
        // Dividing that impulse by thrust capacity incorrectly includes timestep and lever-arm attenuation.
        Vector3d torqueAxis = rotation.transform(new Vector3d(lever).mul(scale)).cross(axis);
        double angular = 0;
        if (finite(torqueAxis) && torqueAxis.lengthSquared() > 1E-12 && finite(torque) && torque.lengthSquared() > 1E-12) {
            angular = Math.max(0,torqueAxis.normalize().dot(new Vector3d(torque).normalize())) * clamp(torqueLimitRatio);
        }
        return clamp(linear + angular);
    }

    private static boolean finite(Vector3dc vector) {
        return vector != null && Double.isFinite(vector.x()) && Double.isFinite(vector.y()) && Double.isFinite(vector.z());
    }

    private static double clamp(double value) {
        return Double.isFinite(value) ? Math.max(0, Math.min(1,value)) : 0;
    }
}
