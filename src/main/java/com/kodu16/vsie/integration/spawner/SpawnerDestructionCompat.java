package com.kodu16.vsie.integration.spawner;

import com.kodu16.vsie.content.misc.enemy_core.EnemyCoreBlockEntity;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.lang.reflect.Method;
import java.util.List;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Optional Spawner event integration; no Spawner classes are required when the mod is absent. */
public final class SpawnerDestructionCompat {
    private static final String DESTROYED_TAG = "sablespawner:destroyed";
    private SpawnerDestructionCompat() {}

    public static boolean isDestroyed(ServerSubLevel ship) {
        return ship.getUserDataTag() != null && ship.getUserDataTag().getBoolean(DESTROYED_TAG);
    }

    public static void setup(FMLCommonSetupEvent event) {
        if (ModList.get().isLoaded("sablespawner")) event.enqueueWork(SpawnerDestructionCompat::register);
    }

    private static void register() {
        try {
            // Resolve the public event once, retaining compatibility with instances without Spawner.
            Class<? extends Event> type = Class.forName("dev.sablespawner.api.event.EnemyShipDestroyedEvent").asSubclass(Event.class);
            listen(type, type.getMethod("getShip"));
        } catch (ReflectiveOperationException exception) {
            LogUtils.getLogger().warn("Spawner has no destruction event API; persistent wreck checks remain active", exception);
        }
    }

    private static <T extends Event> void listen(Class<T> type, Method getShip) {
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, type, event -> {
            try {
                disableCores((ServerSubLevel) getShip.invoke(event));
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("Unable to read Spawner ship destruction event", exception);
            }
        });
    }

    private static void disableCores(ServerSubLevel ship) {
        // Plot chunks can contain multiple cores; stop every core belonging to this exact ship.
        for (var holder : ship.getPlot().getLoadedChunks()) {
            var chunk = holder.getChunk();
            if (chunk == null) continue;
            for (var block : List.copyOf(chunk.getBlockEntities().values())) {
                if (block instanceof EnemyCoreBlockEntity core
                        && ship == ServerShipUtils.getSubLevelAtBlockPos(ship.getLevel(), core.getBlockPos()))
                    core.markSpawnerDestroyed();
            }
        }
    }
}
