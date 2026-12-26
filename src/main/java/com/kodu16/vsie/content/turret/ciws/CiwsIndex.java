package com.kodu16.vsie.content.turret.ciws;

import com.kodu16.vsie.content.shield.ShieldInterception;
import com.kodu16.vsie.content.shield.ShieldPreflight;
import com.kodu16.vsie.foundation.projectile.ManagedProjectile;
import com.kodu16.vsie.foundation.projectile.ProjectileBallistics;
import com.kodu16.vsie.foundation.projectile.ProjectileFlightManager;
import com.kodu16.vsie.vsie;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.*;

/** Shared per-dimension snapshot. Each speed band visits only the 27 cells around the turret. */
@EventBusSubscriber(modid = vsie.ID)
public final class CiwsIndex {
    private static final Map<ServerLevel, CiwsIndex> LEVELS = new IdentityHashMap<>();
    private static final int TURN_AND_TICK_MARGIN = 14;
    private static final int MIN_FIRE_TICKS = 5;
    private static final double BASE_RANGE = 256;
    private static final double SPEED_PER_FIRE_TICK = 100.0 / 20;
    private final Map<Integer, Map<Cell, List<Target>>> bands = new HashMap<>();
    private final Map<UUID, Target> byId = new HashMap<>();
    private long tick = Long.MIN_VALUE;

    private record Cell(int x, int y, int z) {
        static Cell at(Vec3 point, int size) {
            return new Cell((int)Math.floor(point.x / size), (int)Math.floor(point.y / size),
                    (int)Math.floor(point.z / size));
        }
    }

    public record Target(UUID id, Entity nativeShot, ManagedProjectile flight, Vec3 position,
                         Vec3 velocity, int fireTicks, double range) {
        public boolean alive() {
            return flight != null ? flight.alive : !nativeShot.isRemoved();
        }

        public void remove() {
            if (flight != null) ProjectileFlightManager.interceptCiws(flight);
            else ShieldPreflight.terminate(nativeShot);
        }
    }

    private void add(Entity entity, ManagedProjectile flight, Vec3 position, Vec3 velocity) {
        double speed = velocity.length();
        if (!(speed >= .1) || !Double.isFinite(speed) || !Double.isFinite(position.lengthSqr())) return;
        int ticks = Math.max(MIN_FIRE_TICKS, (int)Math.ceil(speed / SPEED_PER_FIRE_TICK));
        double range = BASE_RANGE + speed * (ticks + (double) TURN_AND_TICK_MARGIN);
        // Include acceleration over the response window, but bill only the actual current speed.
        if (flight != null && flight.kind == ManagedProjectile.Kind.MISSILE
                && flight.lifetime.age() < ProjectileBallistics.MISSILE_ACCELERATION_TICKS) {
            double later = ProjectileBallistics.missileSpeedAtAge(flight.lifetime.age() + ticks + TURN_AND_TICK_MARGIN);
            int window = TURN_AND_TICK_MARGIN + Math.max(MIN_FIRE_TICKS, (int)Math.ceil(later / SPEED_PER_FIRE_TICK));
            range = BASE_RANGE;
            for (int i = 1; i <= window; i++)
                range += ProjectileBallistics.missileSpeedAtAge(flight.lifetime.age() + i);
        }
        int size = 512;
        while (size < range && size < (1 << 27)) size *= 2;
        var target = new Target(entity == null ? flight.id : entity.getUUID(), entity, flight,
                position, velocity, ticks, range);
        byId.put(target.id(), target);
        bands.computeIfAbsent(size, ignored -> new HashMap<>())
                .computeIfAbsent(Cell.at(position, size), ignored -> new ArrayList<>()).add(target);
    }

    static CiwsIndex current(ServerLevel level) {
        var index = LEVELS.computeIfAbsent(level, ignored -> new CiwsIndex());
        long now = level.getServer().getTickCount();
        if (index.tick == now) return index;
        index.tick = now;
        index.bands.clear();
        index.byId.clear();
        // Keep support for modded non-living rounds that do not extend vanilla Projectile.
        for (Entity e : level.getAllEntities()) {
            if (e instanceof LivingEntity || e instanceof ItemEntity || !ShieldInterception.isCandidate(e)
                    || e.getDeltaMovement().lengthSqr() < .01) continue;
            var motion = ShieldInterception.worldMotion(e);
            index.add(e, null, motion.position(), motion.velocity());
        }
        ProjectileFlightManager.visitCiws(level, flight -> index.add(null, flight, flight.position, flight.velocity));
        return index;
    }

    // Recheck a continuing burst against this tick's velocity without rebuilding the priority queue.
    Target locked(UUID id, Vec3 origin, Vec3 movement, UUID ship) {
        Target target = byId.get(id);
        return target != null && Double.isFinite(priority(target, origin, movement, ship)) ? target : null;
    }

    private static double priority(Target target, Vec3 origin, Vec3 movement, UUID ship) {
        if (!target.alive() || (ship != null && target.flight != null && ship.equals(target.flight.launchShip)))
            return Double.POSITIVE_INFINITY;
        Vec3 offset = origin.subtract(target.position);
        double distanceSq = offset.lengthSqr();
        if (distanceSq > target.range * target.range) return Double.POSITIVE_INFINITY;
        Vec3 relative = target.velocity.subtract(movement);
        double approach = relative.dot(offset);
        if (!(approach > 0)) return Double.POSITIVE_INFINITY;
        double time = approach / relative.lengthSqr();
        double missSq = Math.max(0, distanceSq - time * approach);
        if (missSq > BASE_RANGE * BASE_RANGE) return Double.POSITIVE_INFINITY;
        return time - target.fireTicks;
    }

    record Candidate(Target target, double priority) implements Comparable<Candidate> {
        @Override public int compareTo(Candidate other) { return Double.compare(priority, other.priority); }
    }

    PriorityQueue<Candidate> nearby(Vec3 origin, Vec3 movement, UUID ship, UUID locked) {
        var result = new PriorityQueue<Candidate>();
        for (var band : bands.entrySet()) {
            var cell = Cell.at(origin, band.getKey());
            for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
                var group = band.getValue().get(new Cell(cell.x+x, cell.y+y, cell.z+z));
                if (group == null) continue;
                for (var target : group) {
                    if (target.id.equals(locked)) continue;
                    double priority = priority(target, origin, movement, ship);
                    if (Double.isFinite(priority)) result.add(new Candidate(target, priority));
                }
            }
        }
        return result;
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) { LEVELS.remove(event.getLevel()); }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { LEVELS.clear(); }
}
