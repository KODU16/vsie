package com.kodu16.vsie.foundation.projectile;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.UUID;

/** Authoritative flight data only: no entity, entity callback, renderer or owner object is retained. */
public final class ManagedProjectile {
    public enum Kind { BULLET, MISSILE, WARP }
    public final UUID id;
    public final ServerLevel level;
    public final EntityType<?> type;
    public final Kind kind;
    public final FlightLifetime lifetime;
    public CompoundTag configuration;
    public Vec3 position, velocity;
    public UUID owner, launchShip, targetShip;
    public double radius, eyeHeight, turnRate, range, traveled, sourceSize;
    public int fxStart, fxEnd;
    public List<ProjectileFxSpec> effects = List.of();
    public boolean alive = true;
    public ManagedProjectile(UUID id, ServerLevel level, EntityType<?> type, Kind kind,
                             Vec3 position, Vec3 velocity, int age, int limit, CompoundTag configuration) {
        this.id = id; this.level = level; this.type = type; this.kind = kind;
        this.position = position; this.velocity = velocity;
        this.lifetime = new FlightLifetime(age,limit); this.configuration = ManagedProjectileData.configuration(configuration);
    }
    public float yaw() { return (float)Math.toDegrees(Math.atan2(velocity.x,velocity.z)); }
    public float pitch() { return (float)Math.toDegrees(Math.atan2(velocity.y,velocity.horizontalDistance())); }
    public Vec3 visualPosition() { return position.add(0,eyeHeight,0); }
}
