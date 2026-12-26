package com.kodu16.vsie.registries;

import com.kodu16.vsie.content.controlseat.vehicle.VehicleControlSeatBlockEntity;

import com.kodu16.vsie.content.controlseat.client.AbstractControlSeatGeoRenderer;
import com.kodu16.vsie.content.aeroie_custom.CustomThrusterBlockEntity;
import com.kodu16.vsie.content.aeroie_custom.CustomTurretBlockEntity;
import com.kodu16.vsie.content.aeroie_custom.CustomWeaponBlockEntity;
import com.kodu16.vsie.content.aeroie_custom.CustomDecorationBlockEntity;
import com.kodu16.vsie.content.aeroie_custom.client.CustomDeviceGeoRenderer;
import com.kodu16.vsie.content.aeroie_custom.client.CustomTurretGeoRenderer;
import com.kodu16.vsie.content.misc.electromagnet_rail.structure.core.ElectroMagnetRailCoreBlockEntity;
import com.kodu16.vsie.content.misc.electromagnet_rail.structure.core.ElectroMagnetRailCoreGeoRenderer;
import com.kodu16.vsie.content.misc.electromagnet_rail.structure.top.ElectroMagnetRailTopBlockEntity;
import com.kodu16.vsie.content.misc.electromagnet_rail.structure.top.ElectroMagnetRailTopGeoRenderer;
import com.kodu16.vsie.content.misc.enemy_cannon.EnemyCannonBlockEntity;
import com.kodu16.vsie.content.misc.enemy_autocannon.EnemyAutocannonBlockEntity;
import com.kodu16.vsie.content.misc.enemy_core.EnemyCoreBlockEntity;
import com.kodu16.vsie.content.turret.ciws.basicciws.BasicCIWSBlockEntity;
import com.kodu16.vsie.content.turret.heavyturret.heavyelectromagnetturret.HeavyElectroMagnetTurretBlockEntity;
import com.kodu16.vsie.content.turret.heavyturret.heavyelectromagnetturret.HeavyElectroMagnetTurretGeoRenderer;
import com.kodu16.vsie.content.turret.heavyturret.heavylaserturret.HeavyLaserTurretBlockEntity;
import com.kodu16.vsie.content.turret.heavyturret.heavylaserturret.HeavyLaserTurretGeoRenderer;
import com.kodu16.vsie.content.screen.client.AbstractScreenGeoRenderer;
import com.kodu16.vsie.content.screen.block.BasicScreenBlockEntity;
import com.kodu16.vsie.content.shield.ShieldGeneratorBlockEntity;
import com.kodu16.vsie.content.storage.ammobox.AmmoBoxBlockEntity;
import com.kodu16.vsie.content.storage.energybattery.AbstractEnergyBatteryBlockEntity;
import com.kodu16.vsie.content.storage.energybattery.AbstractEnergyBatteryGeoRenderer;
import com.kodu16.vsie.content.storage.energybattery.block.LargeEnergyBatteryBlockEntity;
import com.kodu16.vsie.content.storage.energybattery.block.MediumEnergyBatteryBlockEntity;
import com.kodu16.vsie.content.storage.energybattery.block.SmallEnergyBatteryBlockEntity;
import com.kodu16.vsie.content.storage.fueltank.AbstractFuelTankBlockEntity;
import com.kodu16.vsie.content.storage.fueltank.AbstractFuelTankGeoRenderer;
import com.kodu16.vsie.content.storage.fueltank.block.LargeFuelTankBlockEntity;
import com.kodu16.vsie.content.storage.fueltank.block.MediumFuelTankBlockEntity;
import com.kodu16.vsie.content.storage.fueltank.block.SmallFuelTankBlockEntity;
import com.kodu16.vsie.content.thruster.block.BasicThrusterBlockEntity;
import com.kodu16.vsie.content.thruster.block.LargeThrusterBlockEntity;
import com.kodu16.vsie.content.thruster.block.MediumThrusterBlockEntity;
import com.kodu16.vsie.content.thruster.client.AbstractThrusterGeoRenderer;
import com.kodu16.vsie.content.turret.block.MediumLaserTurretBlockEntity;
import com.kodu16.vsie.content.turret.block.ParticleTurretBlockEntity;
import com.kodu16.vsie.content.turret.block.SmallLaserTurretBlockEntity;
import com.kodu16.vsie.content.vectorthruster.block.BasicVectorThrusterBlockEntity;
import com.kodu16.vsie.content.vectorthruster.client.AbstractVectorThrusterGeoRenderer;
import com.kodu16.vsie.content.weapon.arc_emitter.ArcEmitterBlockEntity;
import com.kodu16.vsie.content.weapon.cenix_plasma_cannon.CenixPlasmaCannonBlockEntity;
import com.kodu16.vsie.content.weapon.client.AbstractWeaponGeoRenderer;
import com.kodu16.vsie.content.weapon.electro_magnet_rail_accelerator.ElectromagnetRailAcceleratorBlockEntity;
import com.kodu16.vsie.content.weapon.missile_launcher.client.VerticleLaunchingSlotGeoRenderer;
import com.kodu16.vsie.content.weapon.electro_magnet_rail_cannon.ElectroMagnetRailCannonBlockEntity;
import com.kodu16.vsie.content.weapon.infra_knife_accelerator.InfraKnifeAcceleratorBlockEntity;
import com.kodu16.vsie.content.weapon.redstone_relay.RedstoneRelayBlockEntity;
import com.kodu16.vsie.content.turret.client.AbstractTurretGeoRenderer;
import com.kodu16.vsie.content.weapon.missile_launcher.block.BasicMissileLauncherBlockEntity;
import com.kodu16.vsie.content.weapon.missile_launcher.block.VerticleLaunchingSlotBlockEntity;
import com.kodu16.vsie.content.weapon.missile_launcher.block.VerticleLaunchingSlotCoreBlockEntity;

import com.kodu16.vsie.vsie;
import com.kodu16.vsie.content.controlseat.block.ControlSeatBlockEntity;
import com.simibubi.create.foundation.data.CreateRegistrate;
import com.tterrag.registrate.util.entry.BlockEntityEntry;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.ICapabilityProvider;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class vsieBlockEntities {
    public static final CreateRegistrate REGISTRATE = vsie.registrate();
    public static void register() {} //Loads this class
    private static final List<Consumer<RegisterCapabilitiesEvent>> CAPABILITY_REGISTRATIONS = new ArrayList<>();

    // Only render/save state is attached to temporary structures, with no device capabilities.
    public static final BlockEntityEntry<com.kodu16.vsie.content.worldobj.WorldObjBlockEntity> WORLD_OBJ_BLOCK_ENTITY =
            REGISTRATE.blockEntity("world_obj", com.kodu16.vsie.content.worldobj.WorldObjBlockEntity::new)
                    .validBlocks(vsieBlocks.WORLD_OBJ_BLOCK)
                    .renderer(() -> com.kodu16.vsie.content.aeroie_custom.client.WorldObjRenderer::new).register();

    // Function: preserve common turret inventory/binding capabilities through definition-driven block reconstruction.
    public static final BlockEntityEntry<CustomTurretBlockEntity> CUSTOM_TURRET_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("custom_turret_block_entity", CustomTurretBlockEntity::new)
                    .validBlocks(vsieBlocks.CUSTOM_TURRET_BLOCK)
                    .renderer(() -> CustomTurretGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.logisticsHandler());

    public static final BlockEntityEntry<CustomWeaponBlockEntity> CUSTOM_WEAPON_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("custom_weapon_block_entity", CustomWeaponBlockEntity::new)
                    .validBlocks(vsieBlocks.CUSTOM_WEAPON_BLOCK)
                    .renderer(() -> CustomDeviceGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.logisticsHandler());

    public static final BlockEntityEntry<CustomThrusterBlockEntity> CUSTOM_THRUSTER_BLOCK_ENTITY =
            REGISTRATE.blockEntity("custom_thruster_block_entity", CustomThrusterBlockEntity::new)
                    .validBlocks(vsieBlocks.CUSTOM_THRUSTER_BLOCK)
                    .renderer(() -> CustomDeviceGeoRenderer::new)
                    .register();

    public static final BlockEntityEntry<CustomDecorationBlockEntity> CUSTOM_DECORATION_BLOCK_ENTITY =
            REGISTRATE.blockEntity("custom_decoration_block_entity", CustomDecorationBlockEntity::new)
                    .validBlocks(vsieBlocks.CUSTOM_DECORATION_BLOCK)
                    .renderer(() -> CustomDeviceGeoRenderer::new)
                    .register();

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        CAPABILITY_REGISTRATIONS.forEach(registration -> registration.accept(event));
    }

    private static <BE extends BlockEntity, T, C> BlockEntityEntry<BE> withCapability(
            BlockEntityEntry<BE> entry,
            BlockCapability<T, C> capability,
            ICapabilityProvider<? super BE, C, T> provider
    ) {
        CAPABILITY_REGISTRATIONS.add(event -> event.registerBlockEntity(capability, entry.get(), provider));
        return entry;
    }

    private static IFluidHandler getFuelHandler(AbstractFuelTankBlockEntity blockEntity) {
        return blockEntity.getFluidHandler();
    }

    private static IEnergyStorage getEnergyHandler(AbstractEnergyBatteryBlockEntity blockEntity) {
        return blockEntity.getEnergyCapability();
    }

    public static final BlockEntityEntry<BasicThrusterBlockEntity> BASIC_THRUSTER_BLOCK_ENTITY =
            REGISTRATE.blockEntity("basic_thruster_block_entity", BasicThrusterBlockEntity::new)
                    .validBlocks(vsieBlocks.BASIC_THRUSTER_BLOCK)
                    .renderer(() -> AbstractThrusterGeoRenderer::new)
                    .register();
    public static final BlockEntityEntry<ControlSeatBlockEntity> CONTROL_SEAT_BLOCK_ENTITY =
            REGISTRATE.blockEntity("control_seat_block_entity", ControlSeatBlockEntity::new)
                    .validBlocks(vsieBlocks.CONTROL_SEAT_BLOCK)
                    .renderer(() -> AbstractControlSeatGeoRenderer::new)
                    .register();
    // The shared renderer selects geometry by controller capability.
    public static final BlockEntityEntry<VehicleControlSeatBlockEntity> VEHICLE_CONTROL_SEAT_BLOCK_ENTITY =
            REGISTRATE.blockEntity("vehicle_control_seat_block_entity", VehicleControlSeatBlockEntity::new)
                    .validBlocks(vsieBlocks.VEHICLE_CONTROL_SEAT_BLOCK)
                    .renderer(() -> AbstractControlSeatGeoRenderer::new)
                    .register();
    public static final BlockEntityEntry<MediumLaserTurretBlockEntity> MEDIUM_LASER_TURRET_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("medium_laser_turret_block_entity", MediumLaserTurretBlockEntity::new)
                    .validBlocks(vsieBlocks.MEDIUM_LASER_TURRET_BLOCK)
                    //.onRegister(be -> LOGGER.info("Medium Laser Turret BlockEntity registered!"))
                    .renderer(() -> AbstractTurretGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());
    public static final BlockEntityEntry<SmallLaserTurretBlockEntity> SMALL_LASER_TURRET_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("small_laser_turret_block_entity", SmallLaserTurretBlockEntity::new)
                    .validBlocks(vsieBlocks.SMALL_LASER_TURRET_BLOCK)
                    // Function: small laser temporarily reuses the generic turret renderer just like medium laser.
                    .renderer(() -> AbstractTurretGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());
    public static final BlockEntityEntry<ShieldGeneratorBlockEntity> SHIELD_GENERATOR_BLOCK_ENTITY =
            // Shields are charged only by their linked control seat, not by external FE capability networks.
            REGISTRATE.blockEntity("shield_generator_block_entity", ShieldGeneratorBlockEntity::new)
                    .validBlocks(vsieBlocks.SHIELD_GENERATOR_BLOCK)
                    .register();
    public static final BlockEntityEntry<BasicVectorThrusterBlockEntity> BASIC_VECTOR_THRUSTER_BLOCK_ENTITY =
            REGISTRATE.blockEntity("basic_vector_thruster_block_entity", BasicVectorThrusterBlockEntity::new)
                    .validBlocks(vsieBlocks.BASIC_VECTOR_THRUSTER_BLOCK)
                    .renderer(() -> AbstractVectorThrusterGeoRenderer::new)
                    .register();


    public static final BlockEntityEntry<InfraKnifeAcceleratorBlockEntity> INFRA_KNIFE_ACCELERATOR_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("infra_knife_accelerator_block_entity", InfraKnifeAcceleratorBlockEntity::new)
                    .validBlocks(vsieBlocks.INFRA_KNIFE_ACCELERATOR_BLOCK)
                    .renderer(() -> AbstractWeaponGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());
    public static final BlockEntityEntry<ElectromagnetRailAcceleratorBlockEntity> ELECTRO_MAGNET_RAIL_ACCELERATOR_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("electro_magnet_rail_accelerator_block_entity", ElectromagnetRailAcceleratorBlockEntity::new)
                    .validBlocks(vsieBlocks.ELECTRO_MAGNET_RAIL_ACCELERATOR_BLOCK)
                    .renderer(() -> AbstractWeaponGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());
    // Function: missile launcher exposes its internal ammo buffer through the item handler capability.
    public static final BlockEntityEntry<BasicMissileLauncherBlockEntity> BASIC_MISSILE_LAUNCHER_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("basic_missile_launcher_block_entity", BasicMissileLauncherBlockEntity::new)
                    .validBlocks(vsieBlocks.BASIC_MISSILE_LAUNCHER_BLOCK)
                    .renderer(() -> AbstractWeaponGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());
    // Function: vertical launch slots reuse the abstract weapon Gecko renderer but remain passive linked endpoints.
    public static final BlockEntityEntry<VerticleLaunchingSlotBlockEntity> VERTICLE_LAUNCHING_SLOT_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("verticle_launching_slot_block_entity", VerticleLaunchingSlotBlockEntity::new)
                    .validBlocks(vsieBlocks.VERTICLE_LAUNCHING_SLOT_BLOCK)
                    .renderer(() -> VerticleLaunchingSlotGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());
    // Function: the launch slot core stores ordered slot connections for linker highlighting and later launch logic.
    public static final BlockEntityEntry<VerticleLaunchingSlotCoreBlockEntity> VERTICLE_LAUNCHING_SLOT_CORE_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("verticle_launching_slot_core_block_entity", VerticleLaunchingSlotCoreBlockEntity::new)
                    .validBlocks(vsieBlocks.VERTICLE_LAUNCHING_SLOT_CORE_BLOCK)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());
    public static final BlockEntityEntry<ArcEmitterBlockEntity> ARC_EMITTER_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("arc_emitter_block_entity", ArcEmitterBlockEntity::new)
                    .validBlocks(vsieBlocks.ARC_EMITTER_BLOCK)
                    .renderer(() -> AbstractWeaponGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());
    public static final BlockEntityEntry<RedstoneRelayBlockEntity> REDSTONE_RELAY_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("redstone_relay_block_entity", RedstoneRelayBlockEntity::new)
                    .validBlocks(vsieBlocks.REDSTONE_RELAY_BLOCK)
                    .renderer(() -> AbstractWeaponGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());
    public static final BlockEntityEntry<CenixPlasmaCannonBlockEntity> CENIX_PLASMA_CANNON_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("cenix_plasma_cannon_block_entity", CenixPlasmaCannonBlockEntity::new)
                    .validBlocks(vsieBlocks.CENIX_PLASMA_CANNON_BLOCK)
                    .renderer(() -> AbstractWeaponGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());
    // 功能：注册电磁导轨炮方块实体，复用通用武器渲染器。
    public static final BlockEntityEntry<ElectroMagnetRailCannonBlockEntity> ELECTRO_MAGNET_RAIL_CANNON_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("electro_magnet_rail_cannon_block_entity", ElectroMagnetRailCannonBlockEntity::new)
                    .validBlocks(vsieBlocks.ELECTRO_MAGNET_RAIL_CANNON_BLOCK)
                    .renderer(() -> AbstractWeaponGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());


    public static final BlockEntityEntry<MediumThrusterBlockEntity> MEDIUM_THRUSTER_BLOCK_ENTITY =
            REGISTRATE.blockEntity("medium_thruster_block_entity", MediumThrusterBlockEntity::new)
                    .validBlocks(vsieBlocks.MEDIUM_THRUSTER_BLOCK)
                    .renderer(() -> AbstractThrusterGeoRenderer::new)
                    .register();
    public static final BlockEntityEntry<LargeThrusterBlockEntity> LARGE_THRUSTER_BLOCK_ENTITY =
            REGISTRATE.blockEntity("large_thruster_block_entity", LargeThrusterBlockEntity::new)
                    .validBlocks(vsieBlocks.LARGE_THRUSTER_BLOCK)
                    .renderer(() -> AbstractThrusterGeoRenderer::new)
                    .register();
    public static final BlockEntityEntry<ParticleTurretBlockEntity> PARTICLE_TURRET_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("particle_turret_block_entity", ParticleTurretBlockEntity::new)
                    .validBlocks(vsieBlocks.PARTICLE_TURRET_BLOCK)
                    .renderer(() -> AbstractTurretGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());
    public static final BlockEntityEntry<HeavyElectroMagnetTurretBlockEntity> HEAVY_ELECTROMAGNET_TURRET_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("heavy_electromagnet_turret_block_entity", HeavyElectroMagnetTurretBlockEntity::new)
                    .validBlocks(vsieBlocks.HEAVY_ELECTROMAGNET_TURRET_BLOCK)
                    .renderer(() -> HeavyElectroMagnetTurretGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());
    public static final BlockEntityEntry<HeavyLaserTurretBlockEntity> HEAVY_LASER_TURRET_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("heavy_laser_turret_block_entity", HeavyLaserTurretBlockEntity::new)
                    .validBlocks(vsieBlocks.HEAVY_LASER_TURRET_BLOCK)
                    .renderer(() -> HeavyLaserTurretGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());
    public static final BlockEntityEntry<BasicCIWSBlockEntity> BASIC_CIWS_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("basic_ciws_block_entity", BasicCIWSBlockEntity::new)
                    .validBlocks(vsieBlocks.BASIC_CIWS_BLOCK)
                    .renderer(() -> AbstractTurretGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());


    public static final BlockEntityEntry<SmallEnergyBatteryBlockEntity> SMALL_ENERGY_BATTERY_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("small_energy_battery_block_entity", SmallEnergyBatteryBlockEntity::new)
                    .validBlocks(vsieBlocks.SMALL_ENERGY_BATTERY_BLOCK)
                    .renderer(() -> AbstractEnergyBatteryGeoRenderer::new)
                    .register(),
                    Capabilities.EnergyStorage.BLOCK,
                    (blockEntity, side) -> getEnergyHandler(blockEntity));
    public static final BlockEntityEntry<MediumEnergyBatteryBlockEntity> MEDIUM_ENERGY_BATTERY_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("medium_energy_battery_block_entity", MediumEnergyBatteryBlockEntity::new)
                    .validBlocks(vsieBlocks.MEDIUM_ENERGY_BATTERY_BLOCK)
                    .renderer(() -> AbstractEnergyBatteryGeoRenderer::new)
                    .register(),
                    Capabilities.EnergyStorage.BLOCK,
                    (blockEntity, side) -> getEnergyHandler(blockEntity));
    public static final BlockEntityEntry<LargeEnergyBatteryBlockEntity> LARGE_ENERGY_BATTERY_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("large_energy_battery_block_entity", LargeEnergyBatteryBlockEntity::new)
                    .validBlocks(vsieBlocks.LARGE_ENERGY_BATTERY_BLOCK)
                    .renderer(() -> AbstractEnergyBatteryGeoRenderer::new)
                    .register(),
                    Capabilities.EnergyStorage.BLOCK,
                    (blockEntity, side) -> getEnergyHandler(blockEntity));
    public static final BlockEntityEntry<SmallFuelTankBlockEntity> SMALL_FUELTANK_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("small_fueltank_block_entity", SmallFuelTankBlockEntity::new)
                    .validBlocks(vsieBlocks.SMALL_FUELTANK_BLOCK)
                    .renderer(() -> AbstractFuelTankGeoRenderer::new)
                    .register(),
                    Capabilities.FluidHandler.BLOCK,
                    (blockEntity, side) -> getFuelHandler(blockEntity));
    public static final BlockEntityEntry<MediumFuelTankBlockEntity> MEDIUM_FUELTANK_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("medium_fueltank_block_entity", MediumFuelTankBlockEntity::new)
                    .validBlocks(vsieBlocks.MEDIUM_FUELTANK_BLOCK)
                    .renderer(() -> AbstractFuelTankGeoRenderer::new)
                    .register(),
                    Capabilities.FluidHandler.BLOCK,
                    (blockEntity, side) -> getFuelHandler(blockEntity));
    public static final BlockEntityEntry<LargeFuelTankBlockEntity> LARGE_FUELTANK_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("large_fueltank_block_entity", LargeFuelTankBlockEntity::new)
                    .validBlocks(vsieBlocks.LARGE_FUELTANK_BLOCK)
                    .renderer(() -> AbstractFuelTankGeoRenderer::new)
                    .register(),
                    Capabilities.FluidHandler.BLOCK,
                    (blockEntity, side) -> getFuelHandler(blockEntity));
    public static final BlockEntityEntry<BasicScreenBlockEntity> BASIC_SCREEN_BLOCK_ENTITY =
            REGISTRATE.blockEntity("basic_screen_block_entity", BasicScreenBlockEntity::new)
                    .validBlocks(vsieBlocks.BASIC_SCREEN_BLOCK)
                    .renderer(() -> AbstractScreenGeoRenderer::new)
                    .register();
    public static final BlockEntityEntry<AmmoBoxBlockEntity> AMMO_BOX_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("ammo_box_block_entity", AmmoBoxBlockEntity::new)
                    .validBlocks(vsieBlocks.AMMO_BOX_BLOCK)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());


    public static final BlockEntityEntry<ElectroMagnetRailCoreBlockEntity> ELECTRO_MAGNET_RAIL_CORE_BLOCK_ENTITY =
            withCapability(REGISTRATE.blockEntity("electro_magnet_rail_core_block_entity", ElectroMagnetRailCoreBlockEntity::new)
                    .validBlocks(vsieBlocks.ELECTRO_MAGNET_RAIL_CORE_BLOCK)
                    .renderer(() -> ElectroMagnetRailCoreGeoRenderer::new)
                    .register(),
                    Capabilities.ItemHandler.BLOCK,
                    (blockEntity, side) -> blockEntity.getItemHandler());
    public static final BlockEntityEntry<ElectroMagnetRailTopBlockEntity> ELECTRO_MAGNET_RAIL_TOP_BLOCK_ENTITY =
            REGISTRATE.blockEntity("electro_magnet_rail_top_block_entity", ElectroMagnetRailTopBlockEntity::new)
                    .validBlocks(vsieBlocks.ELECTRO_MAGNET_RAIL_TOP_BLOCK)
                    .renderer(() -> ElectroMagnetRailTopGeoRenderer::new)
                    .register();
    // Autonomous seats share linked ownership but have a separate persisted controller type.
    public static final BlockEntityEntry<com.kodu16.vsie.content.controlseat.automatic.AutomaticControlSeatBlockEntity> AUTOMATIC_CONTROL_SEAT =
            REGISTRATE.blockEntity("automatic_control_seat", com.kodu16.vsie.content.controlseat.automatic.AutomaticControlSeatBlockEntity::new)
                    .validBlocks(vsieBlocks.AUTOMATIC_CONTROL_SEAT).register();

    // Function: the orbit controller uses a vanilla JSON model and only needs a ticking server block entity.
    public static final BlockEntityEntry<EnemyCoreBlockEntity> ENEMY_CORE_BLOCK_ENTITY =
            REGISTRATE.blockEntity("enemy_core_block_entity", EnemyCoreBlockEntity::new)
                    .validBlocks(vsieBlocks.ENEMY_CORE_BLOCK)
                    .register();
    // The baked square nozzle only needs a renderer for its shared thruster trail.
    public static final BlockEntityEntry<com.kodu16.vsie.content.misc.enemy_thruster.EnemyThrusterBlockEntity> ENEMY_THRUSTER_BLOCK_ENTITY =
            REGISTRATE.blockEntity("enemy_thruster_block_entity", com.kodu16.vsie.content.misc.enemy_thruster.EnemyThrusterBlockEntity::new)
                    .validBlocks(vsieBlocks.ENEMY_THRUSTER_BLOCK)
                    .renderer(() -> com.kodu16.vsie.content.misc.enemy_thruster.EnemyThrusterRenderer::new)
                    .register();
    public static final @Nullable BlockEntityEntry<EnemyCannonBlockEntity> ENEMY_CANNON_BLOCK_ENTITY =
            registerEnemyCannonBlockEntity();
    public static final @Nullable BlockEntityEntry<EnemyAutocannonBlockEntity> ENEMY_AUTOCANNON_BLOCK_ENTITY =
            registerEnemyAutocannonBlockEntity();

    static {
        // Function: energy laser turrets accept external FE when mounted off-ship and powered independently of a control seat.
        withCapability(MEDIUM_LASER_TURRET_BLOCK_ENTITY,
                Capabilities.EnergyStorage.BLOCK,
                (blockEntity, side) -> blockEntity.getEnergyCapability());
        withCapability(SMALL_LASER_TURRET_BLOCK_ENTITY,
                Capabilities.EnergyStorage.BLOCK,
                (blockEntity, side) -> blockEntity.getEnergyCapability());
    }

    private static @Nullable BlockEntityEntry<EnemyCannonBlockEntity> registerEnemyCannonBlockEntity() {
        if (vsieBlocks.ENEMY_CANNON_BLOCK == null) {
            return null;
        }
        // Function: mirror the optional block registration so no dangling block-entity type exists without CBC.
        return REGISTRATE.blockEntity("enemy_cannon_block_entity", EnemyCannonBlockEntity::new)
                .validBlocks(vsieBlocks.ENEMY_CANNON_BLOCK)
                .register();
    }

    private static @Nullable BlockEntityEntry<EnemyAutocannonBlockEntity> registerEnemyAutocannonBlockEntity() {
        if (vsieBlocks.ENEMY_AUTOCANNON_BLOCK == null) {
            return null;
        }
        // Function: mirror optional block registration and provide the server burst ticker's block entity.
        return REGISTRATE.blockEntity("enemy_autocannon_block_entity", EnemyAutocannonBlockEntity::new)
                .validBlocks(vsieBlocks.ENEMY_AUTOCANNON_BLOCK)
                .register();
    }
}
