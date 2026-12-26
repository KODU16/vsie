package com.kodu16.vsie.content.misc.enemy_core;

import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.network.misc.EnemyMassChangeS2CPacket;
import com.kodu16.vsie.registries.ModNetworking;
import com.kodu16.vsie.vsie;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Sample physical mass once per hull/tick, independent of damage source or surviving controller. */
@EventBusSubscriber(modid = vsie.ID)
public final class EnemyMassChangeBroadcast {
    private static final Map<ServerLevel,Map<UUID,State>> LEVELS = new HashMap<>();
    private static final class State {
        final EnemyMassChangeTracker changes = new EnemyMassChangeTracker();
        BlockPos core = BlockPos.ZERO;
    }
    private EnemyMassChangeBroadcast() { }

    public static void watch(ServerLevel level, ServerSubLevel ship, BlockPos core) {
        // Keep custom enemy-core ships registered even when their name has no XIR prefix.
        LEVELS.computeIfAbsent(level, ignored -> new HashMap<>())
                .computeIfAbsent(ship.getUniqueId(), ignored -> new State()).core = core.immutable();
    }

    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        for (ServerLevel level : event.getServer().getAllLevels()) {
            var container = SubLevelContainer.getContainer(level);
            if (container == null) continue;
            var states = LEVELS.computeIfAbsent(level, ignored -> new HashMap<>());
            var present = new HashSet<UUID>();
            for (ServerSubLevel ship : container.getAllSubLevels()) {
                if (ship.isRemoved()) continue;
                UUID id = ship.getUniqueId();
                var tag = ship.getUserDataTag();
                boolean stock = ship.getName() != null && ship.getName().startsWith("[XIR]")
                        || tag != null && tag.getCompound("vsie:spawner_ship_label").getString("Pack").startsWith("ebl_xir_")
                        || tag != null && "enemy".equals(tag.getCompound("sablespawner:lifecycle").getString("Kind"));
                if (!stock && !states.containsKey(id)) continue;
                present.add(id);
                State state = states.computeIfAbsent(id, ignored -> new State());
                var mass = ship.getMassTracker();
                if (mass == null || mass.isInvalid()) { state.changes.reset(); continue; }
                double delta = state.changes.sample(id,mass.getMass());
                if (delta == 0) continue;
                var center = ServerShipUtils.getStructureCenterWorld(ship);
                if (center == null) continue;
                var packet = new EnemyMassChangeS2CPacket(level.dimension().location(),id,state.core,
                        level.getGameTime(),delta,center);
                // No attacker, range or player plot-coordinate filters: all dimension players receive it.
                for (var player : level.players()) ModNetworking.sendToPlayer(packet,player);
            }
            // Loading a hull again starts a new baseline, rather than displaying offline damage.
            states.keySet().retainAll(present);
        }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) { LEVELS.remove(event.getLevel()); }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { LEVELS.clear(); }
}
