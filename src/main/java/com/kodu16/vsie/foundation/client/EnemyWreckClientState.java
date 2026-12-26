package com.kodu16.vsie.foundation.client;

import com.kodu16.vsie.foundation.EnemyWreckState;
import com.kodu16.vsie.vsie;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

/** Destruction state reaches distant emitters even before their next block-entity update. */
@EventBusSubscriber(modid = vsie.ID, value = Dist.CLIENT)
public final class EnemyWreckClientState {
    private static final Set<UUID> WRECKS = new HashSet<>();
    private static ClientLevel world;
    private EnemyWreckClientState() { }

    private static void observeWorld() {
        var level = Minecraft.getInstance().level;
        if (world != level) { WRECKS.clear(); world = level; }
    }
    public static void mark(UUID ship) { observeWorld(); WRECKS.add(ship); }
    public static boolean isWreck(UUID ship) { observeWorld(); return WRECKS.contains(ship); }

    public static void accept(Map<String, Object> ships) {
        for (var entry : ships.entrySet()) if (entry.getValue() instanceof Map<?, ?> attributes
                && EnemyWreckState.isWreck(attributes)) {
            try { mark(UUID.fromString(entry.getKey())); }
            catch (IllegalArgumentException ignored) { /* Legacy non-UUID contact keys cannot identify an emitter's ship. */ }
        }
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        WRECKS.clear(); world = null;
    }
}
