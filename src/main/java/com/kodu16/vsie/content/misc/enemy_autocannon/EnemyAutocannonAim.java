package com.kodu16.vsie.content.misc.enemy_autocannon;

import com.kodu16.vsie.content.turret.TurretAimPrediction;
import com.kodu16.vsie.content.misc.enemy_core.EnemyWeaponGeometry;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Matches tick-based CBC flight, including its instantaneous launch advance and inherited speed magnitude. */
public final class EnemyAutocannonAim {
    // One-block radius at two kilometres gives a two-block full dispersion diameter.
    public static final double XIR_SPREAD_HALF_ANGLE = Math.toDegrees(Math.atan(1.0 / 2000));
    private EnemyAutocannonAim() { }
    public record Ballistics(double gravity, double drag, boolean quadratic) {
        public static final Ballistics VACUUM = new Ballistics(0, 0, false);
    }
    private record Flight(Vector3d position, Vector3d velocity) { }

    public static Vector3d predict(Vector3dc muzzle, Vector3dc target, Vector3dc targetVelocityPerSecond,
                                   double effectiveSpeedPerTick, int lifetime, Ballistics ballistics) {
        var velocity = new Vector3d(targetVelocityPerSecond).mul(1.0 / 20);
        var offset = new Vector3d(target).sub(muzzle);
        if (!offset.isFinite() || !velocity.isFinite() || offset.lengthSquared() < 1E-12
                || !Double.isFinite(effectiveSpeedPerTick) || !(effectiveSpeedPerTick > 0)) return new Vector3d(target);
        double time = TurretAimPrediction.interceptTime(offset, velocity, effectiveSpeedPerTick,
                EnemyWeaponGeometry.SPAWN_ADVANCE_TICKS * effectiveSpeedPerTick);
        if (!(time > 0)) time = Math.max(0, offset.length() / effectiveSpeedPerTick - EnemyWeaponGeometry.SPAWN_ADVANCE_TICKS);
        time = Math.min(time, lifetime);
        Vector3d direction = new Vector3d(offset).fma(time, velocity).normalize();
        // Pure arithmetic only: no entities, world reads, or collision sweeps are created during prediction.
        for (int iteration = 0; iteration < 8; iteration++) {
            Flight flight = integrate(direction, effectiveSpeedPerTick, time, ballistics);
            Vector3d error = new Vector3d(offset).fma(time, velocity).sub(flight.position);
            if (error.lengthSquared() < 1E-6) break;
            double along = error.dot(direction);
            double closing = new Vector3d(flight.velocity).sub(velocity).dot(direction);
            double reach = Math.max(1, flight.position.dot(direction));
            direction.mul(reach).add(error).normalize();
            if (closing > 1E-6) time = Math.clamp(time + along / closing, 0, lifetime);
        }
        return new Vector3d(muzzle).fma(Math.max(1, offset.length()), direction);
    }

    private static Flight integrate(Vector3dc direction, double speed, double time, Ballistics ballistics) {
        Vector3d position = new Vector3d(direction).mul(speed * EnemyWeaponGeometry.SPAWN_ADVANCE_TICKS);
        Vector3d velocity = new Vector3d(direction).mul(speed);
        for (double elapsed = 0; elapsed < time; elapsed += 1) {
            double step = Math.min(1, time - elapsed), length = velocity.length();
            double drag = Math.min(length, ballistics.drag * length * (ballistics.quadratic ? length : 1));
            Vector3d force = length > 1E-12 ? new Vector3d(velocity).mul(-drag / length) : new Vector3d();
            force.y += ballistics.gravity;
            position.fma(step, velocity).fma(.5 * step * step, force);
            velocity.fma(step, force);
        }
        return new Flight(position, velocity);
    }

    /** Samples a bounded circular cone. The configured angle is its maximum off-axis half-angle in degrees. */
    public static Vector3d spread(Vector3dc forward, double degrees, double radialSample, double azimuthSample) {
        Vector3d axis = new Vector3d(forward).normalize();
        Vector3d right = axis.cross(Math.abs(axis.y) < .9 ? new Vector3d(0, 1, 0) : new Vector3d(1, 0, 0), new Vector3d()).normalize();
        Vector3d up = right.cross(axis, new Vector3d()).normalize();
        double cosine = 1 - Math.clamp(radialSample, 0, 1) * (1 - Math.cos(Math.toRadians(Math.clamp(degrees, 0, 180))));
        double sine = Math.sqrt(Math.max(0, 1 - cosine * cosine)), azimuth = azimuthSample * Math.PI * 2;
        return axis.mul(cosine).fma(sine * Math.cos(azimuth), right).fma(sine * Math.sin(azimuth), up).normalize();
    }
}
