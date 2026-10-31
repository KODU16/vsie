package com.kodu16.vsie.content.turret;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Constant-velocity interception in world coordinates; speeds are blocks per tick. */
public final class TurretAimPrediction {
    private static final double MAX_LEAD_TICKS = 300.0D;

    private TurretAimPrediction() { }

    public static Vector3d entityVelocity(Vector3dc velocity, boolean onGround) {
        // Ground collision cancels the small stored downward gravity velocity; do not lead through the floor.
        return new Vector3d(velocity.x(), onGround ? 0 : velocity.y(), velocity.z());
    }

    /** Check the actual firing ray, not merely whether a turn-rate limiter reached its requested angles. */
    public static boolean isAligned(Vector3dc origin, Vector3dc target, Vector3dc barrel) {
        Vector3d offset = new Vector3d(target).sub(origin);
        if (!offset.isFinite() || !barrel.isFinite() || offset.lengthSquared() < 1E-12 || barrel.lengthSquared() < 1E-12) return false;
        double tolerance = Math.min(Math.toRadians(1), Math.atan2(.15, offset.length()));
        return offset.normalize().dot(new Vector3d(barrel).normalize()) >= Math.cos(tolerance);
    }

    public static Vector3d predict(Vector3dc origin, Vector3dc target, Vector3dc velocity,
                                   double projectileSpeed, double muzzleOffset) {
        Vector3d offset = new Vector3d(target).sub(origin);
        double time = interceptTime(offset, velocity, projectileSpeed, muzzleOffset);
        if (time == 0) {
            return new Vector3d(target);
        }
        // Bound near-equal-speed predictions; impossible interceptions keep the current aim point.
        return new Vector3d(target).fma(Math.min(time, MAX_LEAD_TICKS), velocity);
    }

    public static double interceptTime(Vector3dc offset, Vector3dc velocity, double speed, double muzzleOffset) {
        if (!offset.isFinite() || !velocity.isFinite() || !Double.isFinite(speed) || speed <= 0
                || !Double.isFinite(muzzleOffset)) {
            return 0;
        }
        double muzzle = Math.max(0, muzzleOffset);
        double a = velocity.lengthSquared() - speed * speed;
        double b = 2 * (offset.dot(velocity) - speed * muzzle);
        double c = offset.lengthSquared() - muzzle * muzzle;
        if (c <= 0) {
            return 0;
        }
        // Include the forward muzzle offset: |target + velocity*t - pivot| = muzzle + speed*t.
        if (Math.abs(a) <= 1.0E-10D * Math.max(1, velocity.lengthSquared() + speed * speed)) {
            return positiveTime(-c / b);
        }
        double discriminant = b * b - 4 * a * c;
        if (discriminant < 0 || !Double.isFinite(discriminant)) {
            return 0;
        }
        // Stable quadratic roots avoid cancellation for nearly equal projectile and target speeds.
        double q = -0.5D * (b + Math.copySign(Math.sqrt(discriminant), b));
        double first = positiveTime(q / a);
        double second = positiveTime(c / q);
        return first == 0 ? second : second == 0 ? first : Math.min(first, second);
    }

    private static double positiveTime(double time) {
        return Double.isFinite(time) && time > 0 ? time : 0;
    }
}
