package com.kodu16.vsie.content.shield;

import com.kodu16.vsie.vsie;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** One candidate-list snapshot per active dimension/tick; motion stays live and no route chunks are loaded. */
@EventBusSubscriber(modid=vsie.ID)
public final class ShieldProjectileIndex {
    private static final Map<ServerLevel,ShieldProjectileIndex> LEVELS=new HashMap<>();
    private record Entry(Entity entity) {}
    private final ArrayList<Entry> entries=new ArrayList<>();
    private long tick=Long.MIN_VALUE;
    public static void intercept(ServerLevel level,Vec3 center,Vec3 centerMovement,double radius,
                                 Predicate<ShieldInterception.Hit> consume) {
        ShieldProjectileIndex index=LEVELS.computeIfAbsent(level,ignored -> new ShieldProjectileIndex());
        if (index.tick!=level.getGameTime()) {
            index.tick=level.getGameTime();
            index.entries.clear();
            for (Entity entity : level.getAllEntities()) if (ShieldInterception.isCandidate(entity))
                index.entries.add(new Entry(entity));
        }
        for (Entry entry : index.entries) {
            if (entry.entity.isRemoved()) continue;
            // Share candidates, not velocities: another tick callback/mod may have steered the projectile meanwhile.
            var motion=ShieldInterception.worldMotion(entry.entity);
            var hit=ShieldInterception.findRecentHit(entry.entity,motion,center,centerMovement,radius);
            if (hit==null) hit=ShieldInterception.findHit(motion.position(),motion.velocity(),center,centerMovement,radius);
            if (hit != null && consume.test(hit)) entry.entity.discard();
        }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) { LEVELS.remove(event.getLevel()); }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { LEVELS.clear(); }
    @SubscribeEvent public static void endTick(ServerTickEvent.Post event) {
        // Release entity references even if every shield is switched off before the next tick.
        for (var index : LEVELS.values()) { index.entries.clear(); index.tick=Long.MIN_VALUE; }
    }
}
