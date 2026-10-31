package com.kodu16.vsie.content.vectorthruster;

import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Per-block, game-time quaternion interpolation; duplicate render/shadow passes cannot accelerate steering. */
public final class VectorThrusterPose {
    public static final double SPEED_RADIANS_PER_SECOND = Math.toRadians(270);
    private final Quaterniond rotation = new Quaterniond();
    private VectorThrusterAim.Angles angles = new VectorThrusterAim.Angles(0,0);
    private double lastTime = Double.NaN;

    public void reset() { lastTime = Double.NaN; }
    public VectorThrusterAim.Angles angles() { return angles; }
    public VectorThrusterAim.Angles sample(double roll, double pitch, double gameTicks) {
        roll = VectorThrusterLimits.clampAngle(roll); pitch = VectorThrusterLimits.clampAngle(pitch);
        if (!Double.isFinite(gameTicks)) return angles;
        Vector3d direction = VectorThrusterAim.nozzleDirection(roll,pitch);
        if (Double.isNaN(lastTime)) {
            // Match the first authoritative pose immediately, rather than inventing a neutral-frame startup lag.
            rotation.rotationTo(0,-1,0,direction.x,direction.y,direction.z);
            angles = new VectorThrusterAim.Angles(roll,pitch); lastTime = gameTicks; return angles;
        }
        if (gameTicks <= lastTime) return angles;
        // Game time already excludes pauses: do not cap each frame to one tick and slow steering below 20 FPS.
        double seconds = (gameTicks-lastTime)/20;
        lastTime = gameTicks;
        Quaterniond target = new Quaterniond().rotationTo(0,-1,0,direction.x,direction.y,direction.z);
        double distance = 2*Math.acos(Math.min(1,Math.abs(rotation.dot(target))));
        if (distance > 1E-12) rotation.slerp(target,Math.min(1,SPEED_RADIANS_PER_SECOND*seconds/distance)).normalize();
        else rotation.set(target);
        Vector3d emitted = rotation.transform(new Vector3d(0,-1,0));
        double[] limited = VectorThrusterAim.nozzleAngles(emitted);
        Vector3d clamped = VectorThrusterAim.nozzleDirection(limited[0],limited[1]);
        // A shortest arc between two legal corners can bulge outside a mechanical axis stop.
        if (emitted.distanceSquared(clamped) > 1E-20) rotation.rotationTo(0,-1,0,clamped.x,clamped.y,clamped.z);
        angles = new VectorThrusterAim.Angles(limited[0],limited[1]); return angles;
    }
}
