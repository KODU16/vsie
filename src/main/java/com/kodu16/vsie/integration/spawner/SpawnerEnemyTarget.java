package com.kodu16.vsie.integration.spawner;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

/** Resolves the actual spawn-owner player without making Spawner a required dependency. */
public final class SpawnerEnemyTarget {
    private static boolean reportedFailure;
    private SpawnerEnemyTarget() {}

    public static @Nullable ServerPlayer find(ServerLevel level, ServerSubLevel ship) {
        if (!ModList.get().isLoaded("sablespawner")) return null;
        try {
            // Resolve once on escape activation, never on every physics tick.
            Object global = Class.forName("dev.sablespawner.util.AccessUtil")
                    .getMethod("getGlobalControl").invoke(null);
            if (global == null) return null;
            Map<?, ?> controllers = (Map<?, ?>) global.getClass().getField("CONTROLLERS").get(global);
            Object controller = controllers.get(level.dimension().location().toString());
            if (controller == null) return null;
            Object tracker = controller.getClass().getMethod("getENEMY_TRACKER").invoke(controller);
            Object entry = tracker.getClass().getMethod("get", UUID.class).invoke(tracker, ship.getUniqueId());
            if (entry == null) return null;
            UUID player = (UUID) entry.getClass().getMethod("getTarget").invoke(entry);
            return player != null && level.getPlayerByUUID(player) instanceof ServerPlayer found ? found : null;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            if (!reportedFailure) {
                reportedFailure = true;
                LogUtils.getLogger().warn("Unable to resolve Spawner escape owner; using combat target player", exception);
            }
            return null;
        }
    }
}
