package com.kodu16.vsie.content.controlseat;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Assisted rate tracking or inertial manual acceleration within the same physical torque budget. */
public final class SeatSteeringController {
    private SeatSteeringController() { }

    public static Vector3d deltaOmega(Vector3dc input, Vector3dc omega, SeatSteeringSettings settings,
                                      double maxAcceleration, double seconds, boolean assisted) {
        if (!Double.isFinite(seconds) || !Double.isFinite(maxAcceleration)
                || !(seconds > 0) || !(maxAcceleration > 0) || !input.isFinite() || !omega.isFinite()) return new Vector3d();
        Vector3d error;
        if (assisted) {
            // Build turns at the personal response; brake three times faster before reversing direction.
            double build = -Math.expm1(-settings.response() * seconds);
            double brake = -Math.expm1(-3.0 * settings.response() * seconds);
            error = new Vector3d(
                    assistedDelta(omega.x(), command(input.x()) * Math.toRadians(settings.rollDegrees()), build, brake),
                    assistedDelta(omega.y(), command(input.y()) * Math.toRadians(settings.yawDegrees()), build, brake),
                    assistedDelta(omega.z(), command(input.z()) * Math.toRadians(settings.pitchDegrees()), build, brake));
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

    // Split at zero so reversal first cancels existing rotation, then builds the opposite turn.
    private static double assistedDelta(double now, double wanted, double build, double brake) {
        double middle = Math.max(Math.min(0, now), Math.min(Math.max(0, now), wanted));
        return brake * (middle - now) + build * (wanted - middle);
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
