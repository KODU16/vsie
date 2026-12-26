package com.kodu16.vsie.content.controlseat;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Stateful world-space angular acceleration shaping, independent of input sampling and inertia. */
public final class SeatAngularResponse {
    private static final double HANDOFF_SECONDS = 0.12;
    private static final double BUILD_SLEW_SECONDS = 0.04;
    private static final double BRAKE_SLEW_SECONDS = 0.012;
    private final Vector3d applied = new Vector3d();
    private final Vector3d transfer = new Vector3d();
    private boolean seeded;
    private int previousMode;

    public void reset() {
        applied.zero();
        transfer.zero();
        seeded = false;
    }

    public Vector3d shape(Vector3dc request, Vector3dc omega, double maxAcceleration,
                          double dt, int mode) {
        if (!request.isFinite() || !omega.isFinite() || !Double.isFinite(dt)
                || !Double.isFinite(maxAcceleration) || dt <= 0 || maxAcceleration <= 0) {
            reset();
            return new Vector3d();
        }
        // Settled targets must not be restarted by a lingering slew or handoff history.
        if (request.lengthSquared() < 1E-20) {
            applied.zero(); transfer.zero(); previousMode = mode; seeded = true;
            return new Vector3d();
        }
        // Radial tanh preserves the requested axis and remains linear around fine corrections.
        Vector3d target = new Vector3d(request);
        double magnitude = target.length();
        if (magnitude > 1E-12)
            target.mul(maxAcceleration * Math.tanh(magnitude / maxAcceleration) / magnitude);

        if (!seeded) {
            applied.zero();
            transfer.zero();
            seeded = true;
        } else if (mode != previousMode) {
            // Carry the last achieved acceleration across control owners, rather than resetting motion.
            transfer.set(applied).sub(target);
        }
        previousMode = mode;
        transfer.mul(Math.exp(-dt / HANDOFF_SECONDS));
        target.add(transfer);

        // Braking may change acceleration faster than turn build-up, keeping quick reversals responsive.
        boolean braking = target.dot(omega) < -1E-10;
        Vector3d change = target.sub(applied, new Vector3d());
        double step = maxAcceleration * dt / (braking ? BRAKE_SLEW_SECONDS : BUILD_SLEW_SECONDS);
        if (change.length() > step) change.mul(step / change.length());
        Vector3d output = new Vector3d(applied).add(change);
        double length = output.length();
        if (length > maxAcceleration) output.mul(maxAcceleration / length);

        // When braking, never inject an opposite spin just because a stored command outlived its error.
        if (request.dot(omega) <= 0 && omega.lengthSquared() > 1E-16) {
            double along = output.dot(omega) / omega.lengthSquared();
            if (along < -1.0 / dt) output.fma(-1.0 / dt - along, omega);
        }
        return output;
    }

    /** Remember actual acceleration after physical clipping, so hidden demand cannot wind up. */
    public void recordApplied(Vector3dc acceleration) {
        if (acceleration.isFinite()) applied.set(acceleration);
        else reset();
    }
}
