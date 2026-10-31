package com.kodu16.vsie.content.controlseat;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Assisted rate tracking or inertial manual acceleration within the same physical torque budget. */
public final class SeatSteeringController {
    private SeatSteeringController() { }

    public static Vector3d deltaOmega(Vector3dc input, Vector3dc omega, SeatSteeringSettings settings,
                                      double maxAcceleration, double seconds, boolean assisted) {
        if (!(seconds > 0) || !(maxAcceleration > 0)) return new Vector3d();
        Vector3d error;
        if (assisted) {
            // Exponential rate tracking gives consistent braking across physics substep frequencies.
            error = new Vector3d(
                    command(input.x()) * Math.toRadians(settings.rollDegrees()) - omega.x(),
                    command(input.y()) * Math.toRadians(settings.yawDegrees()) - omega.y(),
                    command(input.z()) * Math.toRadians(settings.pitchDegrees()) - omega.z());
            error.mul(-Math.expm1(-settings.response() * seconds));
        } else {
            // Without assist, stick deflection controls acceleration; only the full configured rate caps it.
            double responseStep = settings.response() * seconds;
            error = new Vector3d(
                    manualDelta(input.x(), omega.x(), settings.rollDegrees(), responseStep),
                    manualDelta(input.y(), omega.y(), settings.yawDegrees(), responseStep),
                    manualDelta(input.z(), omega.z(), settings.pitchDegrees(), responseStep));
        }
        double limit = maxAcceleration * seconds, length = error.length();
        if (length > limit) error.mul(limit / length);
        return error;
    }

    private static double manualDelta(double input, double omega, float degrees, double responseStep) {
        double command = command(input);
        if (command == 0) return 0;
        double limit = Math.toRadians(degrees);
        double direction = Math.signum(command);
        // Never brake existing overspeed automatically, and do not overshoot the opposite cap when braking manually.
        double available = Math.max(0, limit - direction * omega);
        return direction * Math.min(Math.abs(command) * limit * responseStep, available);
    }

    private static double command(double input) {
        return Double.isFinite(input) ? Math.max(-1, Math.min(1, input)) : 0;
    }
}
