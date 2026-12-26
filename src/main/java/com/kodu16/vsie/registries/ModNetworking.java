package com.kodu16.vsie.registries;

import com.kodu16.vsie.network.IFF.IFFC2SPacket;
import com.kodu16.vsie.network.controlseat.C2S.ControlSeatC2SPacket;
import com.kodu16.vsie.network.controlseat.C2S.ControlSeatInputC2SPacket;
import com.kodu16.vsie.network.controlseat.C2S.ControlSeatWarpCancelC2SPacket;
import com.kodu16.vsie.network.controlseat.C2S.ControlSeatWarpTargetC2SPacket;
import com.kodu16.vsie.network.controlseat.S2C.ControlSeatInputS2CPacket;
import com.kodu16.vsie.network.controlseat.S2C.ControlSeatS2CPacket;
import com.kodu16.vsie.network.controlseat.S2C.ControlSeatStatusS2CPacket;
import com.kodu16.vsie.network.controlseat.S2C.NearbyShipsS2CPacket;
import com.kodu16.vsie.network.aeroie_custom.SelectCustomDeviceC2SPacket;
import com.kodu16.vsie.network.fuel.SyncThrusterFuelsPacket;
import com.kodu16.vsie.network.fx.FxBlockS2CPacket;
import com.kodu16.vsie.network.fx.FxEntityS2CPacket;
import com.kodu16.vsie.network.fx.FxPositionS2CPacket;
import com.kodu16.vsie.network.misc.EnemyCoreSettingsC2SPacket;
import com.kodu16.vsie.network.misc.EnemyCannonSettingsC2SPacket;
import com.kodu16.vsie.network.misc.EnemyAutocannonSettingsC2SPacket;
import com.kodu16.vsie.network.rail.ElectroMagnetRailCoreDetectC2SPacket;
import com.kodu16.vsie.network.screen.ScreenC2SPacket;
import com.kodu16.vsie.network.screen.ScreentypeC2SPacket;
import com.kodu16.vsie.network.sound.RailCannonFireSoundS2CPacket;
import com.kodu16.vsie.network.storage.AmmoBoxRefillMarkerS2CPacket;
import com.kodu16.vsie.network.thruster.ThrusterS2CPacket;
import com.kodu16.vsie.network.thruster.ThrusterLimitC2SPacket;
import com.kodu16.vsie.network.thruster.VectorThrusterS2CPacket;
import com.kodu16.vsie.network.turret.HeavyTurretC2SPacket;
import com.kodu16.vsie.network.turret.TurretC2SPacket;
import com.kodu16.vsie.network.turret.TurretDefaultSpinC2SPacket;
import com.kodu16.vsie.network.turret.TurretFirePointC2SPacket;
import com.kodu16.vsie.network.weapon.WeaponC2SPacket;
import com.kodu16.vsie.network.weapon.WeaponDisplayNameC2SPacket;
import com.kodu16.vsie.network.weapon.WeaponLaunchIntervalC2SPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ModNetworking {
    // Nearby ship snapshots include explicit wreck classification; both endpoints use this protocol.
    // Coupling status adds a mode mask to the seat status payload.
    // Nearby ship snapshots now include speed; reject peers using the previous payload layout.
    // Enemy-core menu/settings payloads add an acceleration ceiling.
    // Enemy-core skills add per-enemy energy and per-skill probability/cost settings.
    // Skill activation flags require matching client/server settings behavior.
    // Enemy-core settings and opening snapshots now carry separate cruise and pursuit speeds.
    // Pilot control packets add bounded per-client turn-rate preferences.
    // Enemy propulsion adds trail settings and a core design-count field to menu/settings payloads.
    // Mass-change notifications are an additional server-to-client gameplay payload.
    // Authoring tool cycling adds a server-authoritative switch payload.
    // Server library offers and bounded file transfers require matching clients.
    public static final String PROTOCOL = "21";

    private ModNetworking() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(ModNetworking::registerPayloads);
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL);
        // Definitions, native models and library dependencies are offered automatically on login.
        registrar.playToClient(com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryPackets.Offer.TYPE,
                com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryPackets.Offer.CODEC, com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryPackets.Offer::handle);
        registrar.playToClient(com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryPackets.Chunk.TYPE,
                com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryPackets.Chunk.CODEC, com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryPackets.Chunk::handle);
        registrar.playToServer(com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryPackets.Request.TYPE,
                com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryPackets.Request.CODEC, com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryPackets.Request::handle);
        // Blueprint resources are synchronized separately from small block-entity definition updates.
        registrar.playToServer(com.kodu16.vsie.integration.blueprint.BlueprintAssetPackets.Request.TYPE,
                com.kodu16.vsie.integration.blueprint.BlueprintAssetPackets.Request.CODEC,
                com.kodu16.vsie.integration.blueprint.BlueprintAssetPackets.Request::handle);
        registrar.playToClient(com.kodu16.vsie.integration.blueprint.BlueprintAssetPackets.Chunk.TYPE,
                com.kodu16.vsie.integration.blueprint.BlueprintAssetPackets.Chunk.CODEC,
                com.kodu16.vsie.integration.blueprint.BlueprintAssetPackets.Chunk::handle);

        // Embedded meshes use bounded transfers; transform edits remain small authoritative updates.
        registrar.playToClient(com.kodu16.vsie.content.worldobj.WorldObjPackets.Capture.TYPE,
                com.kodu16.vsie.content.worldobj.WorldObjPackets.Capture.CODEC, com.kodu16.vsie.content.worldobj.WorldObjPackets.Capture::handle);
        registrar.playToClient(com.kodu16.vsie.content.worldobj.WorldObjPackets.Asset.TYPE,
                com.kodu16.vsie.content.worldobj.WorldObjPackets.Asset.CODEC, com.kodu16.vsie.content.worldobj.WorldObjPackets.Asset::handle);
        registrar.playToClient(com.kodu16.vsie.content.worldobj.WorldObjPackets.Removed.TYPE,
                com.kodu16.vsie.content.worldobj.WorldObjPackets.Removed.CODEC, com.kodu16.vsie.content.worldobj.WorldObjPackets.Removed::handle);
        registrar.playToServer(com.kodu16.vsie.content.worldobj.WorldObjPackets.Upload.TYPE,
                com.kodu16.vsie.content.worldobj.WorldObjPackets.Upload.CODEC, com.kodu16.vsie.content.worldobj.WorldObjPackets.Upload::handle);
        registrar.playToServer(com.kodu16.vsie.content.worldobj.WorldObjPackets.Request.TYPE,
                com.kodu16.vsie.content.worldobj.WorldObjPackets.Request.CODEC, com.kodu16.vsie.content.worldobj.WorldObjPackets.Request::handle);
        registrar.playToServer(com.kodu16.vsie.content.worldobj.WorldObjPackets.Edit.TYPE,
                com.kodu16.vsie.content.worldobj.WorldObjPackets.Edit.CODEC, com.kodu16.vsie.content.worldobj.WorldObjPackets.Edit::handle);
        registrar.playToServer(com.kodu16.vsie.content.worldobj.WorldObjPackets.Part.TYPE,
                com.kodu16.vsie.content.worldobj.WorldObjPackets.Part.CODEC, com.kodu16.vsie.content.worldobj.WorldObjPackets.Part::handle);

        registrar.playToServer(ControlSeatC2SPacket.TYPE, ControlSeatC2SPacket.STREAM_CODEC, ControlSeatC2SPacket::handle);
        registrar.playToServer(ControlSeatInputC2SPacket.TYPE, ControlSeatInputC2SPacket.STREAM_CODEC, ControlSeatInputC2SPacket::handle);
        registrar.playToServer(ControlSeatWarpTargetC2SPacket.TYPE, ControlSeatWarpTargetC2SPacket.STREAM_CODEC, ControlSeatWarpTargetC2SPacket::handle);
        registrar.playToServer(ControlSeatWarpCancelC2SPacket.TYPE, ControlSeatWarpCancelC2SPacket.STREAM_CODEC, ControlSeatWarpCancelC2SPacket::handle);
        registrar.playToServer(TurretC2SPacket.TYPE, TurretC2SPacket.STREAM_CODEC, TurretC2SPacket::handle);
        registrar.playToServer(TurretDefaultSpinC2SPacket.TYPE, TurretDefaultSpinC2SPacket.STREAM_CODEC, TurretDefaultSpinC2SPacket::handle);
        registrar.playToServer(TurretFirePointC2SPacket.TYPE, TurretFirePointC2SPacket.STREAM_CODEC, TurretFirePointC2SPacket::handle);
        registrar.playToServer(HeavyTurretC2SPacket.TYPE, HeavyTurretC2SPacket.STREAM_CODEC, HeavyTurretC2SPacket::handle);
        registrar.playToServer(WeaponC2SPacket.TYPE, WeaponC2SPacket.STREAM_CODEC, WeaponC2SPacket::handle);
        registrar.playToServer(WeaponDisplayNameC2SPacket.TYPE, WeaponDisplayNameC2SPacket.STREAM_CODEC, WeaponDisplayNameC2SPacket::handle);
        registrar.playToServer(WeaponLaunchIntervalC2SPacket.TYPE, WeaponLaunchIntervalC2SPacket.STREAM_CODEC, WeaponLaunchIntervalC2SPacket::handle);
        registrar.playToServer(com.kodu16.vsie.content.controlseat.automatic.AutomaticSeatSettingsPacket.TYPE,
                com.kodu16.vsie.content.controlseat.automatic.AutomaticSeatSettingsPacket.CODEC,
                com.kodu16.vsie.content.controlseat.automatic.AutomaticSeatSettingsPacket::handle);
        registrar.playToServer(IFFC2SPacket.TYPE, IFFC2SPacket.STREAM_CODEC, IFFC2SPacket::handle);
        registrar.playToServer(ScreenC2SPacket.TYPE, ScreenC2SPacket.STREAM_CODEC, ScreenC2SPacket::handle);
        registrar.playToServer(ScreentypeC2SPacket.TYPE, ScreentypeC2SPacket.STREAM_CODEC, ScreentypeC2SPacket::handle);
        registrar.playToServer(ElectroMagnetRailCoreDetectC2SPacket.TYPE, ElectroMagnetRailCoreDetectC2SPacket.STREAM_CODEC, ElectroMagnetRailCoreDetectC2SPacket::handle);
        registrar.playToServer(ThrusterLimitC2SPacket.TYPE, ThrusterLimitC2SPacket.STREAM_CODEC, ThrusterLimitC2SPacket::handle);
        // Server validates the active settings menu before accepting enemy trail changes.
        registrar.playToServer(com.kodu16.vsie.network.misc.EnemyThrusterSettingsC2SPacket.TYPE,
                com.kodu16.vsie.network.misc.EnemyThrusterSettingsC2SPacket.STREAM_CODEC,
                com.kodu16.vsie.network.misc.EnemyThrusterSettingsC2SPacket::handle);
        registrar.playToServer(EnemyCoreSettingsC2SPacket.TYPE, EnemyCoreSettingsC2SPacket.STREAM_CODEC, EnemyCoreSettingsC2SPacket::handle);
        registrar.playToServer(EnemyCannonSettingsC2SPacket.TYPE, EnemyCannonSettingsC2SPacket.STREAM_CODEC, EnemyCannonSettingsC2SPacket::handle);
        registrar.playToServer(EnemyAutocannonSettingsC2SPacket.TYPE, EnemyAutocannonSettingsC2SPacket.STREAM_CODEC, EnemyAutocannonSettingsC2SPacket::handle);
        // Only operators publish definitions; every workbench selection is a server catalog index.
        registrar.playToServer(com.kodu16.vsie.network.aeroie_custom.CustomCraftingPackets.Publish.TYPE,
                com.kodu16.vsie.network.aeroie_custom.CustomCraftingPackets.Publish.CODEC,
                com.kodu16.vsie.network.aeroie_custom.CustomCraftingPackets.Publish::handle);
        registrar.playToClient(com.kodu16.vsie.network.aeroie_custom.CustomCraftingPackets.Entry.TYPE,
                com.kodu16.vsie.network.aeroie_custom.CustomCraftingPackets.Entry.CODEC,
                com.kodu16.vsie.network.aeroie_custom.CustomCraftingPackets.Entry::handle);
        registrar.playToServer(SelectCustomDeviceC2SPacket.TYPE, SelectCustomDeviceC2SPacket.STREAM_CODEC, SelectCustomDeviceC2SPacket::handle);
        registrar.playToServer(com.kodu16.vsie.network.aeroie_custom.ClearRegionExportSelectionC2SPacket.TYPE,
                com.kodu16.vsie.network.aeroie_custom.ClearRegionExportSelectionC2SPacket.CODEC,
                com.kodu16.vsie.network.aeroie_custom.ClearRegionExportSelectionC2SPacket::handle);
        // The authoring wheel requests only a validated variant of the currently held tool.
        registrar.playToServer(com.kodu16.vsie.network.aeroie_custom.SwitchCustomToolC2SPacket.TYPE,
                com.kodu16.vsie.network.aeroie_custom.SwitchCustomToolC2SPacket.CODEC,
                com.kodu16.vsie.network.aeroie_custom.SwitchCustomToolC2SPacket::handle);

        registrar.playToClient(ControlSeatS2CPacket.TYPE, ControlSeatS2CPacket.STREAM_CODEC, ControlSeatS2CPacket::handle);
        registrar.playToClient(ControlSeatInputS2CPacket.TYPE, ControlSeatInputS2CPacket.STREAM_CODEC, ControlSeatInputS2CPacket::handle);
        registrar.playToClient(ControlSeatStatusS2CPacket.TYPE, ControlSeatStatusS2CPacket.STREAM_CODEC, ControlSeatStatusS2CPacket::handle);
        registrar.playToClient(NearbyShipsS2CPacket.TYPE, NearbyShipsS2CPacket.STREAM_CODEC, NearbyShipsS2CPacket::handle);
        registrar.playToClient(com.kodu16.vsie.network.misc.EnemyMassChangeS2CPacket.TYPE,
                com.kodu16.vsie.network.misc.EnemyMassChangeS2CPacket.CODEC,
                com.kodu16.vsie.network.misc.EnemyMassChangeS2CPacket::handle);
        registrar.playToClient(FxBlockS2CPacket.TYPE, FxBlockS2CPacket.STREAM_CODEC, FxBlockS2CPacket::handle);
        registrar.playToClient(FxEntityS2CPacket.TYPE, FxEntityS2CPacket.STREAM_CODEC, FxEntityS2CPacket::handle);
        // Projectile FX poses bypass vanilla entity/chunk tracking distance.
        registrar.playToClient(com.kodu16.vsie.network.fx.ProjectileVisualS2CPacket.TYPE,
                com.kodu16.vsie.network.fx.ProjectileVisualS2CPacket.CODEC, com.kodu16.vsie.network.fx.ProjectileVisualS2CPacket::handle);
        registrar.playToClient(com.kodu16.vsie.network.fx.EnemyCannonVisualS2CPacket.TYPE,
                com.kodu16.vsie.network.fx.EnemyCannonVisualS2CPacket.CODEC, com.kodu16.vsie.network.fx.EnemyCannonVisualS2CPacket::handle);
        registrar.playToClient(com.kodu16.vsie.network.fx.EnemyDestructionS2CPacket.TYPE,
                com.kodu16.vsie.network.fx.EnemyDestructionS2CPacket.CODEC, com.kodu16.vsie.network.fx.EnemyDestructionS2CPacket::handle);
        registrar.playToClient(com.kodu16.vsie.network.fx.ProjectileSpawnS2CPacket.TYPE,
                com.kodu16.vsie.network.fx.ProjectileSpawnS2CPacket.CODEC, com.kodu16.vsie.network.fx.ProjectileSpawnS2CPacket::handle);
        registrar.playToClient(FxPositionS2CPacket.TYPE, FxPositionS2CPacket.STREAM_CODEC, FxPositionS2CPacket::handle);
        registrar.playToClient(ThrusterS2CPacket.TYPE, ThrusterS2CPacket.STREAM_CODEC, ThrusterS2CPacket::handle);
        registrar.playToClient(VectorThrusterS2CPacket.TYPE, VectorThrusterS2CPacket.STREAM_CODEC, VectorThrusterS2CPacket::handle);
        registrar.playToClient(SyncThrusterFuelsPacket.TYPE, SyncThrusterFuelsPacket.STREAM_CODEC, SyncThrusterFuelsPacket::handle);
        registrar.playToClient(AmmoBoxRefillMarkerS2CPacket.TYPE, AmmoBoxRefillMarkerS2CPacket.STREAM_CODEC, AmmoBoxRefillMarkerS2CPacket::handle);
        // Actual custom discharges use one dimension-scoped positional audio packet.
        registrar.playToClient(com.kodu16.vsie.network.sound.CustomDeviceSoundS2CPacket.TYPE,
                com.kodu16.vsie.network.sound.CustomDeviceSoundS2CPacket.CODEC,
                com.kodu16.vsie.network.sound.CustomDeviceSoundS2CPacket::handle);
        registrar.playToClient(RailCannonFireSoundS2CPacket.TYPE, RailCannonFireSoundS2CPacket.STREAM_CODEC, RailCannonFireSoundS2CPacket::handle);
    }

    public static void sendToServer(CustomPacketPayload payload) {
        // Neighbor previews use copied block entities and cannot publish their GUI-space gameplay points.
        if (com.kodu16.vsie.content.worldobj.WorldObjPreviewScope.active()) return;
        // Replay rendering can sample muzzle and exhaust points without publishing them to a synthetic connection.
        if (com.kodu16.vsie.integration.replay.ReplayAssets.active()) return;
        PacketDistributor.sendToServer(payload);
    }

    public static void sendToAll(CustomPacketPayload payload) {
        PacketDistributor.sendToAllPlayers(payload);
    }

    public static void sendToPlayer(CustomPacketPayload payload, ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, payload);
    }
}
