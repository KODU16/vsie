package com.kodu16.vsie.integration.blueprint;

import com.kodu16.vsie.content.aeroie_custom.*;
import com.kodu16.vsie.content.aeroie_custom.client.CustomDeviceAssetCache;
import com.kodu16.vsie.registries.ModNetworking;
import com.kodu16.vsie.integration.replay.ReplayAssets;
import com.kodu16.vsie.vsie;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import java.io.IOException;
import java.util.*;

/** Bounded session downloads materialize hash-isolated files for the existing OBJ/Gecko loaders. */
@EventBusSubscriber(value = Dist.CLIENT, modid = vsie.ID)
public final class BlueprintAssetsClient {
    private static final Map<String, Long> REQUESTED = new HashMap<>();
    private static final Set<String> READY = new HashSet<>();
    private static final Set<String> REPLAY_INVALID = new HashSet<>();
    private static String incoming;
    private static byte[] bytes;
    private static int received;
    private BlueprintAssetsClient() { }

    public static void ensure(BlockPos pos, CustomDeviceDefinition definition) {
        BlueprintCustomAssets.hash(definition).ifPresent(hash -> {
            if (ReplayAssets.active()) {
                if (READY.contains(hash) || REPLAY_INVALID.contains(hash)) return;
                byte[] bundle = ReplayAssets.blueprint(hash);
                if (bundle == null) return;
                try {
                    BlueprintCustomAssets.install(bundle, hash);
                    READY.add(hash);
                    CustomDeviceAssetCache.invalidateBlueprintMaterials();
                } catch (IOException | RuntimeException error) {
                    REPLAY_INVALID.add(hash);
                    LogUtils.getLogger().warn("Cannot restore replay blueprint assets", error);
                }
                return;
            }
            long now = System.currentTimeMillis();
            if (READY.contains(hash) || Minecraft.getInstance().getConnection() == null
                    || now - REQUESTED.getOrDefault(hash, 0L) < 5000) return;
            REQUESTED.put(hash, now); ModNetworking.sendToServer(new BlueprintAssetPackets.Request(pos, hash));
        });
    }
    public static void accept(BlueprintAssetPackets.Chunk chunk) {
        try {
            if (!REQUESTED.containsKey(chunk.hash()) || !chunk.hash().matches("[a-f0-9]{64}")) return;
            if (chunk.offset() == 0) {
                if (chunk.total() <= 0 || chunk.total() > BlueprintAssetBundle.MAX_BYTES) throw new IOException("Blueprint transfer limit");
                incoming = chunk.hash(); bytes = new byte[chunk.total()]; received = 0;
            }
            if (!chunk.hash().equals(incoming) || bytes == null || chunk.total() != bytes.length
                    || chunk.offset() != received || chunk.bytes().length == 0 || received + (long) chunk.bytes().length > bytes.length)
                throw new IOException("Invalid blueprint transfer");
            System.arraycopy(chunk.bytes(), 0, bytes, received, chunk.bytes().length); received += chunk.bytes().length;
            if (received != bytes.length) return;
            BlueprintCustomAssets.install(bytes, incoming);
            READY.add(incoming); CustomDeviceAssetCache.invalidateBlueprintMaterials();
            incoming = null; bytes = null; received = 0;
        } catch (IOException | RuntimeException e) {
            incoming = null; bytes = null; received = 0;
            LogUtils.getLogger().warn("Cannot restore downloaded blueprint custom assets", e);
        }
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    /** Recheck recorded bundles if a seek or library mount changes the active asset root. */
    public static void reset() {
        REQUESTED.clear();
        READY.clear();
        REPLAY_INVALID.clear();
        incoming = null;
        bytes = null;
        received = 0;
    }
}
