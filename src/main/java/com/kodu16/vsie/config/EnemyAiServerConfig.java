package com.kodu16.vsie.config;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Reversible server-side AI switches; blueprint settings and ordinary ship physics are preserved. */
public final class EnemyAiServerConfig {
    public static final String FILE_NAME = "aeroie-enemy.toml";
    private static final ModConfigSpec.BooleanValue AVOIDANCE;
    private static final ModConfigSpec.BooleanValue FLIGHT_SMOKE;
    public static final ModConfigSpec SPEC;
    private static volatile boolean avoidanceEnabled = true;
    private static volatile boolean flightSmokeEnabled;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        AVOIDANCE = builder.comment("Enable enemy AI obstacle scanning and steering. False preserves navigation, attacks and physical collisions.")
                .define("avoidanceEnabled", true);
        FLIGHT_SMOKE = builder.comment("Enable native CBC flight smoke for enemy cannon shells. Impact particles are independent.")
                .define("enemyCannonFlightSmoke", false);
        SPEC = builder.build();
    }

    private EnemyAiServerConfig() { }

    public static void register(ModContainer container, IEventBus modBus) {
        container.registerConfig(ModConfig.Type.COMMON, SPEC, FILE_NAME);
        modBus.addListener((ModConfigEvent.Loading event) -> refresh(event));
        modBus.addListener((ModConfigEvent.Reloading event) -> refresh(event));
    }

    private static void refresh(ModConfigEvent event) {
        if (event.getConfig().getSpec() != SPEC) return;
        avoidanceEnabled = AVOIDANCE.get();
        flightSmokeEnabled = FLIGHT_SMOKE.get();
        LogUtils.getLogger().info("[AeroIE EnemyAI] avoidanceEnabled={}", avoidanceEnabled);
    }

    public static boolean avoidanceEnabled() { return avoidanceEnabled; }
    public static boolean flightSmokeEnabled() { return flightSmokeEnabled; }
}
