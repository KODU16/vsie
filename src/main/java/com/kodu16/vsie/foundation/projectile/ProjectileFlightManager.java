package com.kodu16.vsie.foundation.projectile;

import com.kodu16.vsie.content.missile.AbstractMissileEntity;
import com.kodu16.vsie.content.warpprojectile.WarpProjecTileEntity;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.network.fx.ProjectileSpawnS2CPacket;
import com.kodu16.vsie.network.fx.ProjectileVisualS2CPacket;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3d;
import java.util.*;
import java.util.function.Predicate;

/** Sole flight owner: plain data advances every server tick, regardless of chunk/entity tracking. */
public final class ProjectileFlightManager {
    private static final org.slf4j.Logger MISSILE_LOGGER = com.mojang.logging.LogUtils.getLogger();
    private static final Map<MinecraftServer, FlightTable<UUID, ManagedProjectile>> FLIGHTS = new WeakHashMap<>();
    // Queries run serially on the server thread; reuse primitive ids instead of boxing a set per shot.
    private static final IntOpenHashSet CHECKED = new IntOpenHashSet();

    public static boolean spawn(Entity template) {
        if (!(template.level() instanceof ServerLevel level) || !(template instanceof CachedFlightProjectile source) || template.isRemoved()) return false;
        var table = FLIGHTS.computeIfAbsent(level.getServer(), ignored -> new FlightTable<>());
        if (table.get(template.getUUID()) != null) return false;
        ManagedProjectile flight = source.managedFlight();
        if (flight.lifetime.remaining() == 0) return false;
        flight.effects = ManagedProjectileData.effects(flight.effects);
        table.put(flight.id,flight);
        logMissile(flight, "SPAWN", "managed data flight registered");
        ProjectileSpawnS2CPacket.send(flight,null);
        return true;
    }

    // Compatibility for old tick paths/callback adapters; no native entity is attached or revived.
    public static void beginTick(Entity entity) { }
    public static boolean isDetached(Entity entity) { return !entity.level().isClientSide(); }
    public static boolean isDetaching(Entity entity) { return false; }
    public static void move(Entity entity, Vec3 destination) { entity.setPos(destination); }
    public static void unloaded(Entity entity) { }
    public static void untrack(Entity entity) {
        if (!(entity.level() instanceof ServerLevel level)) return;
        var table = FLIGHTS.get(level.getServer());
        ManagedProjectile flight = table == null ? null : table.get(entity.getUUID());
        if (flight != null && flight.alive) {
            logMissile(flight, "CARRIER_REMOVED", "callback or launcher removed its carrier");
            flight.alive = false;
        }
    }

    /** Only loaded impact chunks permit callbacks; cached obstacles elsewhere silently end flight. */
    public static boolean impactReady(Entity entity, BlockHitResult hit) {
        ServerLevel level = (ServerLevel)entity.level();
        ChunkPos pos = new ChunkPos(hit.getBlockPos());
        if (level.getChunkSource().getChunkNow(pos.x, pos.z) != null) return true;
        entity.discard(); untrack(entity); return false;
    }

    public static HitResult trace(Entity entity, Vec3 from, Vec3 to, UUID launchShip, Predicate<Entity> canHit) {
        return trace((ServerLevel)entity.level(),from,to,launchShip,Math.max(.3,entity.getBbWidth()*.5),canHit);
    }
    private static HitResult trace(ServerLevel level, Vec3 from, Vec3 to, UUID launchShip, double radius, Predicate<Entity> canHit) {
        BlockHitResult terrain = SpaceProjectileTerrain.clip(level, from, to);
        // Null context avoids constructing a Minecraft projectile merely to raycast Sable ships.
        ClipContext context = new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,(Entity)null);
        ClipContextExtension extension = (ClipContextExtension)(Object)context;
        extension.sable$setIgnoreMainLevel(true);
        extension.sable$setSubLevelIgnoring(ship -> launchShip != null && launchShip.equals(ship.getUniqueId()));
        BlockHitResult shipHit = level.clip(context);
        if (shipHit.getType() != HitResult.Type.MISS) {
            var ship = ServerShipUtils.getSubLevelAtBlockPos(level,shipHit.getBlockPos());
            if (ship != null) {
                Vector3d world = ship.logicalPose().transformPosition(new Vector3d(shipHit.getLocation().x,shipHit.getLocation().y,shipHit.getLocation().z),new Vector3d());
                shipHit = new BlockHitResult(new Vec3(world.x,world.y,world.z),shipHit.getDirection(), shipHit.getBlockPos(),shipHit.isInside());
            }
            shipHit = refineSableContact(level,from,to,shipHit);
            if (shipHit.getType() != HitResult.Type.MISS && (terrain.getType() == HitResult.Type.MISS
                    || from.distanceToSqr(shipHit.getLocation()) < from.distanceToSqr(terrain.getLocation()))) terrain = shipHit;
        }
        Vec3 end = terrain.getType() == HitResult.Type.MISS ? to : terrain.getLocation();
        EntityHitResult entityHit = traceLoadedEntities(level,from,end,radius,canHit);
        return entityHit == null ? terrain : entityHit;
    }

    /** Vanilla's inside-hit sample advances by .001 of the whole ray; recompute contact without that speed-dependent nudge. */
    private static BlockHitResult refineSableContact(ServerLevel level, Vec3 worldFrom, Vec3 worldTo, BlockHitResult hit) {
        var ship=ServerShipUtils.getSubLevelAtBlockPos(level,hit.getBlockPos());
        if (ship == null || level.getChunkSource().getChunkNow(hit.getBlockPos().getX()>>4,hit.getBlockPos().getZ()>>4) == null) return hit;
        Vec3 from=ship.logicalPose().transformPositionInverse(worldFrom);
        Vec3 to=ship.logicalPose().transformPositionInverse(worldTo);
        BlockPos pos=hit.getBlockPos();
        var shape=level.getBlockState(pos).getCollisionShape(level,pos);
        double fraction=Double.POSITIVE_INFINITY;
        for (AABB box : shape.toAabbs()) {
            double t=SegmentHitMath.forwardEntry(from.x,from.y,from.z,to.x,to.y,to.z,
                    pos.getX()+box.minX,pos.getY()+box.minY,pos.getZ()+box.minZ,
                    pos.getX()+box.maxX,pos.getY()+box.maxY,pos.getZ()+box.maxZ);
            if (Double.isFinite(t)) fraction=Math.min(fraction,t);
        }
        if (!Double.isFinite(fraction)) return miss(worldFrom,worldTo);
        // Preserve the affine ray fraction and interpolate in world space only once, avoiding large-plot round trips.
        return new BlockHitResult(worldFrom.lerp(worldTo,fraction),hit.getDirection(),pos,fraction == 0);
    }

    /** Existing entity sections only; short overlapping broadphase segments bound diagonal queries. */
    private static EntityHitResult traceLoadedEntities(ServerLevel level, Vec3 from, Vec3 to, double radius, Predicate<Entity> canHit) {
        int steps = Math.max(1,(int)Math.ceil(from.distanceTo(to)/16.0));
        CHECKED.clear();
        EntityHitResult nearest = null;
        double nearestDistance = from.distanceToSqr(to)+1E-7;
        for (int step=0; step<steps; step++) {
            Vec3 a = from.lerp(to,(double)step/steps), b = from.lerp(to,(double)(step+1)/steps);
            for (Entity target : level.getEntities((Entity)null,new AABB(a,b).inflate(radius+2),canHit)) {
                if (!CHECKED.add(target.getId())) continue;
                Vec3 start = from, end = to;
                var ship = Sable.HELPER.getContaining(level,target.position());
                if (ship != null) {
                    start = ship.logicalPose().transformPositionInverse(start);
                    end = ship.logicalPose().transformPositionInverse(end);
                }
                AABB bounds = target.getBoundingBox().expandTowards(target.getDeltaMovement().scale(-1)).inflate(radius+target.getPickRadius());
                double fraction = SegmentHitMath.entry(start.x,start.y,start.z,end.x,end.y,end.z,
                        bounds.minX,bounds.minY,bounds.minZ,bounds.maxX,bounds.maxY,bounds.maxZ);
                if (Double.isNaN(fraction)) continue;
                Vec3 point = start.lerp(end,fraction);
                Vec3 worldHit = ship == null ? point : ship.logicalPose().transformPosition(point);
                double distance = from.distanceToSqr(worldHit);
                if (distance < nearestDistance) { nearestDistance = distance; nearest = new EntityHitResult(target,worldHit); }
            }
        }
        return nearest;
    }
    public static BlockHitResult miss(Vec3 from, Vec3 to) {
        Vec3 direction = from.subtract(to);
        return BlockHitResult.miss(to,Direction.getNearest(direction.x,direction.y,direction.z),BlockPos.containing(to));
    }

    private static Entity callback(ManagedProjectile flight) {
        // Only impact/expiry callbacks allocate adapters; penetration never keeps one alive after block contact.
        Entity entity = flight.type.create(flight.level);
        if (!(entity instanceof CachedFlightProjectile source)) throw new IllegalStateException("Invalid managed projectile type");
        source.restoreManaged(flight.configuration,flight.lifetime.age());
        source.managedLaunchShip(flight.launchShip);
        entity.setUUID(flight.id); entity.setPos(flight.position); entity.setDeltaMovement(flight.velocity);
        entity.setYRot(flight.yaw()); entity.setXRot(flight.pitch());
        if (entity instanceof Projectile projectile && flight.owner != null) projectile.setOwner(flight.level.getEntity(flight.owner));
        return entity;
    }
    private static void hit(ManagedProjectile flight, HitResult hit) {
        if (!flight.alive) return; // A shield can terminate flight while a collision result is being resolved.
        // Callbacks, destruction sounds and terminal FX all originate at the precise contact, never the tick start.
        flight.position = hit.getLocation();
        logMissile(flight, "COLLISION", hit instanceof BlockHitResult block
                ? "block=" + block.getBlockPos().toShortString()
                : "entity=" + ((EntityHitResult) hit).getEntity().getUUID());
        Entity entity = callback(flight);
        ((CachedFlightProjectile)entity).managedHit(hit);
        if (entity.isRemoved()) { flight.position = hit.getLocation(); flight.alive = false; }
        else {
            flight.configuration = ManagedProjectileData.configuration(((CachedFlightProjectile)entity).managedData());
        }
    }
    private static boolean tick(ManagedProjectile flight) {
        if (!flight.alive) { ProjectileVisualS2CPacket.send(flight,true); return false; }
        boolean expired = flight.lifetime.advance();
        try (var ignored = ProjectileWorldQueryGuard.enter(flight.level)) {
            if (flight.kind == ManagedProjectile.Kind.WARP) {
                double step = Math.min(WarpProjecTileEntity.SPEED_PER_TICK,Math.max(0,flight.range-flight.traveled));
                if (flight.velocity.lengthSqr() > 1E-10) {
                    flight.velocity = flight.velocity.normalize().scale(step);
                    if (interceptBeforeMovement(flight, flight.velocity)) return false;
                    flight.position = flight.position.add(flight.velocity); flight.traveled += step;
                }
                if (flight.traveled >= flight.range-1E-6) {
                    WarpProjecTileEntity.playFinalFxAt(flight.position,flight.velocity,flight.sourceSize); flight.alive = false;
                }
            } else {
                Vec3 fuse = flight.kind == ManagedProjectile.Kind.MISSILE ? AbstractMissileEntity.guideManaged(flight) : null;
                // Use post-guidance motion and intercept before tracing armor, entities or a proximity detonation.
                // Trace the full approach before detonating a proximity fuse, including intervening ship armor.
                Vec3 end = fuse == null ? flight.position.add(flight.velocity) : fuse;
                if (interceptBeforeMovement(flight, end.subtract(flight.position))) return false;
                try {
                    HitResult result = trace(flight.level,flight.position,end,flight.launchShip,flight.radius,
                            target -> target.canBeHitByProjectile() && (flight.owner == null || !flight.owner.equals(target.getUUID())));
                    if (flight.kind != ManagedProjectile.Kind.MISSILE
                            && result instanceof BlockHitResult block && result.getType() == HitResult.Type.BLOCK
                            && flight.level.getChunkSource().getChunkNow(block.getBlockPos().getX()>>4,block.getBlockPos().getZ()>>4) == null) {
                        flight.position = block.getLocation();
                        flight.alive = false; // No adapter, sound, explosion or ticket for an unloaded cached hit.
                    } else if (result.getType() != HitResult.Type.MISS) hit(flight,result);
                    if (flight.alive) {
                        flight.position = end;
                        if (fuse != null) {
                            // Missile detonation edits loaded blocks only, so empty world chunks cannot suppress it.
                            logMissile(flight, "PROXIMITY", "continuous relative-motion fuse");
                            ((CachedFlightProjectile) callback(flight)).managedExpire();
                            flight.alive = false;
                        }
                    }
                } catch (TerrainCollisionCache.PendingRead pending) {
                    // Local disk latency pauses position, never age and never the server thread.
                }
            }
            if (expired && flight.alive) {
                logMissile(flight, "LIFETIME_EXPIRED", "configured flight age reached");
                if (flight.kind == ManagedProjectile.Kind.MISSILE
                        || flight.kind != ManagedProjectile.Kind.WARP && loadedPoint(flight,flight.position))
                    ((CachedFlightProjectile)callback(flight)).managedExpire();
                flight.alive = false;
            }
        }
        if (!flight.alive || (flight.level.getServer().getTickCount() & 1) == 0) ProjectileVisualS2CPacket.send(flight,!flight.alive);
        return flight.alive;
    }
    private static boolean interceptBeforeMovement(ManagedProjectile flight, Vec3 displacement) {
        // All managed movement kinds use the same geometric rule, without shield-specific type exclusions.
        var hit = com.kodu16.vsie.content.shield.ShieldPreflight.intercept(flight.level, flight.position, displacement);
        if (hit == null) return false;
        flight.position = hit.point();
        logMissile(flight, "SHIELD_INTERCEPT", "shield consumed incoming flight before collision");
        flight.alive = false;
        ProjectileVisualS2CPacket.send(flight, true);
        return true;
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        long performanceStart = com.kodu16.vsie.foundation.ServerPerformanceDiagnostics.start();
        try {
            var flights = FLIGHTS.get(event.getServer());
            if (flights != null) flights.tick(ProjectileFlightManager::tick);
        } finally {
            com.kodu16.vsie.foundation.ServerPerformanceDiagnostics.record(event.getServer(), "managed_projectiles", performanceStart);
        }
    }

    private static boolean loadedPoint(ManagedProjectile flight, Vec3 world) {
        BlockPos pos = BlockPos.containing(world);
        if (flight.level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4) != null) return true;
        // DeepSpace may omit all ordinary galaxy chunks while the Sable plot is fully loaded.
        var container = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(flight.level);
        if (container != null) for (var ship : container.getAllSubLevels()) {
            if (ship.isRemoved()) continue;
            var local = ship.logicalPose().transformPositionInverse(world);
            var bounds = ship.getPlot().getBoundingBox();
            if (bounds == null || local.x < bounds.minX() || local.x > bounds.maxX()+1
                    || local.y < bounds.minY() || local.y > bounds.maxY()+1 || local.z < bounds.minZ() || local.z > bounds.maxZ()+1) continue;
            BlockPos plot = BlockPos.containing(local);
            if (flight.level.getChunkSource().getChunkNow(plot.getX()>>4,plot.getZ()>>4) != null) return true;
        }
        return false;
    }
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        // External/legacy spawn calls are migrated too; AeroIE launch sites use spawn directly.
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof CachedFlightProjectile && !event.isCanceled()) {
            spawn(event.getEntity()); event.setCanceled(true);
        }
    }
    public static void playerJoined(PlayerEvent.PlayerLoggedInEvent event) { syncPlayer(event.getEntity()); }
    public static void playerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) { syncPlayer(event.getEntity()); }
    private static void syncPlayer(net.minecraft.world.entity.player.Player player) {
        if (!(player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)) return;
        var flights = FLIGHTS.get(serverPlayer.server);
        if (flights != null) for (var flight : flights.values())
            if (flight.alive && flight.level == serverPlayer.serverLevel()) ProjectileSpawnS2CPacket.send(flight,serverPlayer);
    }
    /** Supply plain flights to the CIWS index without allocating temporary Minecraft entities. */
    public static void visitCiws(ServerLevel level, java.util.function.Consumer<ManagedProjectile> visitor) {
        var table = FLIGHTS.get(level.getServer());
        if (table == null) return;
        for (var flight : table.values()) {
            if (flight.alive && flight.level == level && flight.kind != ManagedProjectile.Kind.WARP)
                visitor.accept(flight);
        }
    }

    /** The flight tick checks alive before guidance, collision, fuse and expiration callbacks. */
    public static void interceptCiws(ManagedProjectile flight) {
        if (!flight.alive) return;
        flight.alive = false;
        logMissile(flight, "CIWS_INTERCEPT", "intercepted before flight update");
    }

    /** Shield entry point for projectiles no longer present in vanilla entity queries. */
    public static void intercept(ServerLevel level, Vec3 center, double radius,
                                 Predicate<com.kodu16.vsie.content.shield.ShieldInterception.Hit> consume) {
        intercept(level,center,Vec3.ZERO,radius,consume);
    }

    public static void intercept(ServerLevel level,Vec3 center,Vec3 centerMovement,double radius,
                                 Predicate<com.kodu16.vsie.content.shield.ShieldInterception.Hit> consume) {
        var flights = FLIGHTS.get(level.getServer());
        if (flights == null) return;
        flights.visit(flight -> {
            if (!flight.alive || flight.level != level) return;
            // The same one-tick entry calculation applies to every managed movement kind.
            var hit = com.kodu16.vsie.content.shield.ShieldInterception.findHit(flight.position,flight.velocity,center,centerMovement,radius);
            if (hit != null && consume.test(hit)) {
                flight.position = hit.point(); flight.alive = false;
                logMissile(flight, "SHIELD_INTERCEPT", "shield forecast consumed incoming flight");
                // Forecast interception also ends the visual stream in this tick, rather than on the next flight tick.
                ProjectileVisualS2CPacket.send(flight, true);
            }
        });
    }
    public static void onServerStopped(ServerStoppedEvent event) { FLIGHTS.remove(event.getServer()); CHECKED.clear(); }

    private static void logMissile(ManagedProjectile flight, String event, String detail) {
        if (flight.kind != ManagedProjectile.Kind.MISSILE) return;
        // Lifecycle-only diagnostics distinguish impact, expiry and interception without per-tick log traffic.
        MISSILE_LOGGER.info("[AeroIE Missile] event={} id={} age={} dimension={} world={} speedPerTick={} target={} detail={}",
                event, flight.id, flight.lifetime.age(), flight.level.dimension().location(),
                flight.position, flight.velocity.length(), flight.targetShip, detail);
    }
}
