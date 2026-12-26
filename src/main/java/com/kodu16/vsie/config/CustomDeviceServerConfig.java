package com.kodu16.vsie.config;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

/** The destination server decides whether Photomancy may restore blueprint-owned custom assets. */
public final class CustomDeviceServerConfig {
    public static final String FILE_NAME = "aeroie-custom-server.toml";
    private static final ModConfigSpec.BooleanValue EMBED, DIAGNOSTICS;
    private static final int DEFAULT_OBJ_BONES = 64;
    private static final int DEFAULT_GECKO_BONES = 1024;
    private static final ModConfigSpec.IntValue INTERVAL, OBJ_BONES, GECKO_BONES;
    private static volatile int objBones = DEFAULT_OBJ_BONES;
    private static volatile int geckoBones = DEFAULT_GECKO_BONES;
    public static final ModConfigSpec SPEC;
    // Detailed per-frame traces are opt-in after diagnosis, preventing routine log spam.
    private static volatile boolean embed = true, diagnostics = false;
    private static volatile int diagnosticInterval = 1;
    static {
        var builder = new ModConfigSpec.Builder();
        EMBED = builder.comment("Embed custom device assets in Photomancy blueprints and restore them on placement.",
                "False requires the destination server to have the matching component installed. Save-local structures are unaffected.")
                .define("embedCustomAssetsInBlueprints", true);
        DIAGNOSTICS = builder.comment("Write per-custom-turret server/client aiming traces to AeroIE/logs/custom_turrets.")
                .define("customTurretDiagnostics", false);
        INTERVAL = builder.comment("Ticks between diagnostic frames; 1 captures rapid target loss and rotation rollback.")
                .defineInRange("customTurretDiagnosticIntervalTicks", 1, 1, 200);
        // SERVER config is synced by NeoForge, so item tooltips use the destination server's policy.
        OBJ_BONES = builder.comment("Maximum bones in a newly placed OBJ custom component.")
                .defineInRange("maxObjBones", DEFAULT_OBJ_BONES, 1, Integer.MAX_VALUE);
        GECKO_BONES = builder.comment("Maximum bones in a newly placed native GeckoLib custom component.")
                .defineInRange("maxGeckoLibBones", DEFAULT_GECKO_BONES, 1, Integer.MAX_VALUE);
        SPEC = builder.build();
    }
    private CustomDeviceServerConfig() { }
    public static void register(ModContainer container, IEventBus bus) {
        container.registerConfig(ModConfig.Type.SERVER, SPEC, FILE_NAME);
        bus.addListener((ModConfigEvent.Loading event) -> refresh(event));
        bus.addListener((ModConfigEvent.Reloading event) -> refresh(event));
        bus.addListener((ModConfigEvent.Unloading event) -> {
            if (event.getConfig().getSpec() == SPEC) {
                objBones = DEFAULT_OBJ_BONES;
                geckoBones = DEFAULT_GECKO_BONES;
            }
        });
    }
    private static void refresh(ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC) {
            embed = EMBED.get(); diagnostics = DIAGNOSTICS.get(); diagnosticInterval = INTERVAL.get();
            objBones = OBJ_BONES.get();
            geckoBones = GECKO_BONES.get();
        }
    }
    public static int placementBoneLimit(boolean gecko) { return gecko ? geckoBones : objBones; }
    public static boolean embedCustomAssetsInBlueprints() { return embed; }
    public static boolean customTurretDiagnostics() { return diagnostics; }
    public static int customTurretDiagnosticIntervalTicks() { return diagnosticInterval; }
}
