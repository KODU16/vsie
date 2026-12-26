package com.kodu16.vsie.content.shield;

import com.kodu16.vsie.vsie;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Predict the next flight tick before collision callbacks can damage anything inside a small shield. */
@EventBusSubscriber(modid = vsie.ID)
public final class ShieldPreflight {
    private static final Map<ServerLevel, Map<BlockEntity, Supplier<Target>>> SOURCES = new LinkedHashMap<>();
    private static final java.util.Set<Entity> INTERCEPTED=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    /** A successful interception is terminal even when a collision engine is already inside its tick. */
    public static boolean wasIntercepted(Entity entity) { return INTERCEPTED.contains(entity); }

    public static void terminate(Entity entity) {
        INTERCEPTED.add(entity);
        com.kodu16.vsie.foundation.projectile.ProjectileFlightManager.untrack(entity);
        entity.discard();
    }
    public record Target(Vec3 center, Vec3 movement, double radius, Predicate<ShieldInterception.Hit> consume) { }
    private record Contact(Target target, ShieldInterception.Hit hit, double distance) { }
    private ShieldPreflight() { }

    public static void register(BlockEntity owner, Supplier<Target> target) {
        if (owner.getLevel() instanceof ServerLevel level)
            SOURCES.computeIfAbsent(level, ignored -> new LinkedHashMap<>()).put(owner, target);
    }

    /** Providers read current power, overload, pose and energy; no previous tick's callback state is reused. */
    public static ShieldInterception.Hit intercept(ServerLevel level, Vec3 position, Vec3 velocity) {
        var sources = SOURCES.get(level);
        if (sources == null || sources.isEmpty()) return null;
        var contacts = new ArrayList<Contact>();
        for (var entry : sources.entrySet()) {
            if (entry.getKey().isRemoved() || entry.getKey().getLevel() != level) continue;
            Target target = entry.getValue().get();
            if (target == null) continue;
            var hit = ShieldInterception.findHit(position, velocity, target.center, target.movement, target.radius);
            if (hit != null) contacts.add(new Contact(target, hit, position.distanceToSqr(hit.point())));
        }
        // With overlapping shields, spend energy on the first surface along the predicted path.
        contacts.sort(Comparator.comparingDouble(Contact::distance));
        for (var contact : contacts) if (contact.target.consume.test(contact.hit)) return contact.hit;
        return null;
    }

    /** Shared guard for entity ticks and collision engines that compute a fresh sweep inside the tick. */
    public static boolean stopBeforeSweep(Entity entity, Vec3 displacement) {
        // Never reinterpret an already consumed projectile as a new, unblocked sweep.
        if (wasIntercepted(entity)) return true;
        if (!(entity.level() instanceof ServerLevel level) || !ShieldInterception.isCandidate(entity)
                || !SOURCES.containsKey(level)) return false;
        var motion = ShieldInterception.worldMotion(entity, displacement);
        if (intercept(level, motion.position(), motion.velocity()) == null) return false;
        terminate(entity);
        return true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeNativeFlight(EntityTickEvent.Pre event) {
        Entity entity = event.getEntity();
        if (stopBeforeSweep(entity, entity.getDeltaMovement())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeReportedImpact(net.neoforged.neoforge.event.entity.ProjectileImpactEvent event) {
        Entity entity = event.getEntity();
        // NeoForge reports the actual contact before the projectile invokes its impact callback.
        if (stopBeforeSweep(entity, event.getRayTraceResult().getLocation().subtract(entity.position())))
            event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void forecastNextTick(ServerTickEvent.Post event) {
        for (var dimension : SOURCES.entrySet()) {
            ServerLevel level = dimension.getKey();
            if (level.getServer() != event.getServer()) continue;
            dimension.getValue().entrySet().removeIf(entry -> entry.getKey().isRemoved() || entry.getKey().getLevel() != level);
            for (var provider : dimension.getValue().values()) {
                Target target = provider.get();
                if (target == null) continue;
                // Finished-tick positions forecast exactly one upcoming tick; FX and removal happen immediately.
                ShieldProjectileIndex.intercept(level, target.center, target.movement, target.radius, target.consume);
                com.kodu16.vsie.foundation.projectile.ProjectileFlightManager.intercept(
                        level, target.center, target.movement, target.radius, target.consume);
            }
        }
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) { SOURCES.remove(event.getLevel()); }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { SOURCES.clear(); INTERCEPTED.clear(); }
}
