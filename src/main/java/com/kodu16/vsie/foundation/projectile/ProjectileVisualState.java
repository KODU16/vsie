package com.kodu16.vsie.foundation.projectile;

/** Network-owned visual motion; chunk tracking never decides whether the flight is still alive. */
public final class ProjectileVisualState {
    public record Pose(double x, double y, double z) { }
    private long serverTick = Long.MIN_VALUE;
    private int receivedTick;
    private double x, y, z, vx, vy, vz;
    private boolean stopped;

    public boolean update(long stamp, int clientTick, Pose position, Pose velocity) {
        if (stopped || stamp <= serverTick) return false;
        serverTick = stamp;
        receivedTick = clientTick;
        x = position.x; y = position.y; z = position.z;
        vx = velocity.x; vy = velocity.y; vz = velocity.z;
        return true;
    }

    public Pose position(int clientTick) {
        // Bridge normal packet intervals, but never invent an indefinitely flying projectile after connection loss.
        int elapsed = Math.clamp(clientTick - receivedTick, 0, 4);
        return new Pose(x + vx * elapsed, y + vy * elapsed, z + vz * elapsed);
    }

    public boolean expired(int clientTick) { return stopped || clientTick - receivedTick > 100; }
    public void stop() { stopped = true; }
}
