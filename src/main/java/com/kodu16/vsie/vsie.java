package com.kodu16.vsie;

import com.kodu16.vsie.content.screen.server.ServerInfoGetter;
import com.kodu16.vsie.foundation.VsieModelBakeryLogFilter;
import com.kodu16.vsie.foundation.projectile.ProjectileFlightManager;
import com.kodu16.vsie.foundation.projectile.TerrainCollisionCache;
import com.kodu16.vsie.registries.ModMenuTypes;
import com.kodu16.vsie.registries.ModNetworking;
import com.kodu16.vsie.registries.ModParticleTypes;
import com.kodu16.vsie.registries.vsieBlockEntities;
import com.kodu16.vsie.registries.vsieBlocks;
import com.kodu16.vsie.registries.vsieCreativeTab;
import com.kodu16.vsie.registries.vsieDataTickets;
import com.kodu16.vsie.registries.vsieEntities;
import com.kodu16.vsie.registries.vsieFluids;
import com.kodu16.vsie.registries.vsieItems;
import com.kodu16.vsie.registries.vsieSounds;
import com.simibubi.create.foundation.data.CreateRegistrate;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import software.bernie.geckolib.GeckoLib;

@Mod(vsie.ID)
@SuppressWarnings({"removal"})
public class vsie {
    public static final String ID = "vsie";
    public static final CreateRegistrate REGISTRATE = CreateRegistrate.create(ID)
            .defaultCreativeTab((ResourceKey<CreativeModeTab>) null);
    public static CreateRegistrate registrate() { return REGISTRATE; }

    public static boolean debug = false;
    public static final boolean constDebug = false;

    public vsie(IEventBus modBus, net.neoforged.fml.ModContainer modContainer) {
        // Client-only pilot preferences are loaded by NeoForge, never read from a dedicated server config.
        com.kodu16.vsie.config.SeatControlClientConfig.register(modContainer, modBus);
        com.kodu16.vsie.config.EnemyAiServerConfig.register(modContainer, modBus);
        // Blueprint portability is controlled by the destination server, never by a client toggle.
        com.kodu16.vsie.config.CustomDeviceServerConfig.register(modContainer, modBus);
        VsieModelBakeryLogFilter.install();
        // Install shared libraries before any world loads its saved custom devices.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerAboutToStartEvent event) -> {
            // Read the ordered damage table once for this server.
            com.kodu16.vsie.config.CombatDamage.load();
            for (String error : com.kodu16.vsie.content.aeroie_custom.CustomLibraryPackages.refresh())
                org.slf4j.LoggerFactory.getLogger(vsie.class).warn("AeroIE library: {}", error);
        });
        // Register combat loading leases before Sable restores saved tickets, and clear stale leases at startup.
        com.kodu16.vsie.content.misc.enemy_core.EnemyTargetIndex.registerLoadingTicket();
        NeoForge.EVENT_BUS.addListener(com.kodu16.vsie.content.misc.enemy_core.EnemyTargetIndex::clearSavedLeases);
        REGISTRATE.registerEventListeners(modBus);

        vsieBlocks.register();
        vsieBlockEntities.register();
        vsieEntities.register();
        vsieFluids.register();
        // Register flavor components before recipe decoding and native fluid capability setup.
        com.kodu16.vsie.content.fluid.IceCreamFlavor.register(modBus);
        vsieItems.register();
        vsieSounds.SOUND_EVENTS.register(modBus);
        vsieCreativeTab.register(modBus);
        vsieDataTickets.registerDataTickets();
        ModMenuTypes.MENUS.register(modBus);
        ModParticleTypes.register(modBus);
        modBus.addListener(vsieBlockEntities::registerCapabilities);
        ModNetworking.register(modBus);
        // Public blueprint hooks are registered only when the optional schematic mod is installed.
        modBus.addListener(com.kodu16.vsie.integration.blueprint.SableBlueprintCompat::setup);
        // Optional ship-destruction notifications must be ready before the server starts.
        modBus.addListener(com.kodu16.vsie.integration.spawner.SpawnerDestructionCompat::setup);

        NeoForge.EVENT_BUS.addListener(ServerInfoGetter::onSablePostPhysicsTick);
        // Timing observes existing ticks only and cannot generate or force-load world chunks.
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST,
                com.kodu16.vsie.foundation.ServerPerformanceDiagnostics::beforeLevel);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,
                com.kodu16.vsie.foundation.ServerPerformanceDiagnostics::afterLevel);
        NeoForge.EVENT_BUS.addListener(com.kodu16.vsie.foundation.ServerPerformanceDiagnostics::stopped);
        // Blueprint label definitions are server-side and shared by HUD and radar snapshots.
        NeoForge.EVENT_BUS.addListener(com.kodu16.vsie.integration.spawner.SpawnerShipLabels::onServerStarting);
        // Capture terrain independently of weapon activity, including normal world exploration.
        NeoForge.EVENT_BUS.addListener(TerrainCollisionCache::onChunkLoad);
        NeoForge.EVENT_BUS.addListener(TerrainCollisionCache::onChunkUnload);
        NeoForge.EVENT_BUS.addListener(TerrainCollisionCache::onTick);
        NeoForge.EVENT_BUS.addListener(TerrainCollisionCache::onStopped);
        NeoForge.EVENT_BUS.addListener(TerrainCollisionCache::onStopping);
        NeoForge.EVENT_BUS.addListener(ProjectileFlightManager::onServerTick);
        NeoForge.EVENT_BUS.addListener(ProjectileFlightManager::onEntityJoin);
        // Late joiners receive one-time model/FX setup without adding route chunk tickets.
        NeoForge.EVENT_BUS.addListener(ProjectileFlightManager::playerJoined);
        NeoForge.EVENT_BUS.addListener(ProjectileFlightManager::playerChangedDimension);
        NeoForge.EVENT_BUS.addListener(ProjectileFlightManager::onServerStopped);
    }
}
