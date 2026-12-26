package com.kodu16.vsie.registries;

import com.kodu16.vsie.content.controlseat.vehicle.VehicleControlSeatBlock;

import com.kodu16.vsie.content.misc.electromagnet_rail.ElectroMagnetRailBlock;
import com.kodu16.vsie.content.misc.electromagnet_rail.structure.core.ElectroMagnetRailCoreBlock;
import com.kodu16.vsie.content.misc.electromagnet_rail.structure.top.ElectroMagnetRailTopBlock;
import com.kodu16.vsie.content.misc.enemy_cannon.EnemyCannonBlock;
import com.kodu16.vsie.content.misc.enemy_autocannon.EnemyAutocannonBlock;
import com.kodu16.vsie.content.misc.enemy_core.EnemyCoreBlock;
import com.kodu16.vsie.content.aeroie_custom.CustomThrusterBlock;
import com.kodu16.vsie.content.aeroie_custom.CustomTurretBlock;
import com.kodu16.vsie.content.aeroie_custom.CustomWeaponBlock;
import com.kodu16.vsie.content.aeroie_custom.CustomDecorationBlock;
import com.kodu16.vsie.content.turret.ciws.basicciws.BasicCIWSBlock;
import com.kodu16.vsie.content.turret.heavyturret.heavyelectromagnetturret.HeavyElectroMagnetTurretBlock;
import com.kodu16.vsie.content.turret.heavyturret.heavylaserturret.HeavyLaserTurretBlock;
import com.kodu16.vsie.content.screen.block.BasicScreenBlock;
import com.kodu16.vsie.content.shield.ShieldGeneratorBlock;
import com.kodu16.vsie.content.storage.ammobox.AmmoBoxBlock;
import com.kodu16.vsie.content.storage.energybattery.block.LargeEnergyBatteryBlock;
import com.kodu16.vsie.content.storage.energybattery.block.MediumEnergyBatteryBlock;
import com.kodu16.vsie.content.storage.energybattery.block.SmallEnergyBatteryBlock;
import com.kodu16.vsie.content.storage.fueltank.block.LargeFuelTankBlock;
import com.kodu16.vsie.content.storage.fueltank.block.MediumFuelTankBlock;
import com.kodu16.vsie.content.storage.fueltank.block.SmallFuelTankBlock;
import com.kodu16.vsie.content.thruster.block.LargeThrusterBlock;
import com.kodu16.vsie.content.thruster.block.MediumThrusterBlock;
import com.kodu16.vsie.content.turret.block.MediumLaserTurretBlock;
import com.kodu16.vsie.content.turret.block.ParticleTurretBlock;
import com.kodu16.vsie.content.turret.block.SmallLaserTurretBlock;
import com.kodu16.vsie.content.vectorthruster.block.BasicVectorThrusterBlock;
import com.kodu16.vsie.content.weapon.arc_emitter.ArcEmitterBlock;
import com.kodu16.vsie.content.weapon.cenix_plasma_cannon.CenixPlasmaCannonBlock;
import com.kodu16.vsie.content.weapon.electro_magnet_rail_accelerator.ElectromagnetRailAcceleratorBlock;
import com.kodu16.vsie.content.weapon.electro_magnet_rail_cannon.ElectroMagnetRailCannonBlock;
import com.kodu16.vsie.content.weapon.infra_knife_accelerator.InfraKnifeAcceleratorBlock;
import com.kodu16.vsie.content.weapon.missile_launcher.block.BasicMissileLauncherBlock;
import com.kodu16.vsie.content.weapon.missile_launcher.block.VerticleLaunchingSlotBlock;
import com.kodu16.vsie.content.weapon.missile_launcher.block.VerticleLaunchingSlotCoreBlock;
import com.kodu16.vsie.content.weapon.redstone_relay.RedstoneRelayBlock;
import com.kodu16.vsie.vsie;
import com.kodu16.vsie.content.controlseat.block.ControlSeatBlock;
import com.kodu16.vsie.content.thruster.block.BasicThrusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;
import com.simibubi.create.foundation.data.CreateRegistrate;
import com.tterrag.registrate.util.entry.BlockEntry;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;


public class vsieBlocks {
    public static final CreateRegistrate REGISTRATE = vsie.registrate();
    public static void register() {} //Loads this class
    private static final int SMALL_AMMOBOX_DURABILITY = 1000;
    // Public survival station uses the authored Java model and a standard synchronized inventory menu.
    public static final BlockEntry<com.kodu16.vsie.content.aeroie_custom.crafting.CustomCraftingBenchBlock> CUSTOM_CRAFTING_BENCH =
            REGISTRATE.block("aeroie_custom_crafting_bench", com.kodu16.vsie.content.aeroie_custom.crafting.CustomCraftingBenchBlock::new)
                    .properties(p -> p.mapColor(MapColor.METAL).sound(SoundType.METAL).strength(4.0F).noOcclusion())
                    .simpleItem().register();

    // This invisible anchor has no item, collision, inventory, ticking or reusable definition.
    public static final BlockEntry<com.kodu16.vsie.content.worldobj.WorldObjBlock> WORLD_OBJ_BLOCK =
            REGISTRATE.block("world_obj", com.kodu16.vsie.content.worldobj.WorldObjBlock::new)
                    // A save-local decoration can be broken normally and never drops an item.
                    .properties(p -> p.strength(0.5F, 0.5F).noOcclusion().noCollission().noLootTable())
                    .register();

    // Function: the custom turret's single anchor block is rendered entirely by its Gecko block entity.
    public static final BlockEntry<CustomTurretBlock> CUSTOM_TURRET_BLOCK =
            REGISTRATE.block("custom_turret", CustomTurretBlock::new)
                    .properties(p -> p.mapColor(MapColor.METAL))
                    .properties(p -> p.sound(SoundType.METAL))
                    .properties(p -> p.strength(5.5F, 4.0F))
                    .properties(BlockBehaviour.Properties::noOcclusion)
                    .register();

    // Function: custom weapons use AeroIE's common weapon block state and control-seat binding surface.
    public static final BlockEntry<CustomWeaponBlock> CUSTOM_WEAPON_BLOCK =
            REGISTRATE.block("custom_weapon", CustomWeaponBlock::new)
                    .properties(p -> p.mapColor(MapColor.METAL))
                    .properties(p -> p.sound(SoundType.METAL))
                    .properties(p -> p.strength(5.5F, 4.0F))
                    .properties(BlockBehaviour.Properties::noOcclusion)
                    .register();

    // Function: custom thrusters use AeroIE's common directional thruster physics surface.
    public static final BlockEntry<CustomThrusterBlock> CUSTOM_THRUSTER_BLOCK =
            REGISTRATE.block("custom_thruster", CustomThrusterBlock::new)
                    .properties(p -> p.mapColor(MapColor.METAL))
                    .properties(p -> p.sound(SoundType.METAL))
                    .properties(p -> p.strength(5.5F, 4.0F))
                    .properties(BlockBehaviour.Properties::noOcclusion)
                    .register();

    // Function: decorations are passive entity-rendered blocks and intentionally expose no simple block item.
    public static final BlockEntry<CustomDecorationBlock> CUSTOM_DECORATION_BLOCK =
            REGISTRATE.block("custom_decoration", CustomDecorationBlock::new)
                    .properties(p -> p.mapColor(MapColor.METAL))
                    .properties(p -> p.sound(SoundType.METAL))
                    .properties(p -> p.strength(5.5F, 4.0F))
                    .properties(BlockBehaviour.Properties::noOcclusion)
                    .register();

    public static final BlockEntry<BasicThrusterBlock> BASIC_THRUSTER_BLOCK = REGISTRATE.block("basic_thruster", BasicThrusterBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();

    public static final BlockEntry<ControlSeatBlock> CONTROL_SEAT_BLOCK = REGISTRATE.block("control_seat", ControlSeatBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();

    // Ground seat shares the normal seat's single-controller policy.
    public static final BlockEntry<VehicleControlSeatBlock> VEHICLE_CONTROL_SEAT_BLOCK = REGISTRATE.block("vehicle_control_seat", VehicleControlSeatBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL).requiresCorrectToolForDrops()
                    .sound(SoundType.METAL).strength(5.5f, 4.0f).noOcclusion())
            .simpleItem().register();

    // Unmanned patrol controller uses a vanilla iron-block model.
    public static final BlockEntry<com.kodu16.vsie.content.controlseat.automatic.AutomaticControlSeatBlock> AUTOMATIC_CONTROL_SEAT =
            REGISTRATE.block("automatic_control_seat", com.kodu16.vsie.content.controlseat.automatic.AutomaticControlSeatBlock::new)
                    .properties(p -> p.mapColor(MapColor.METAL).sound(SoundType.METAL).strength(5.5F))
                    .simpleItem().register();

    // Function: register the autonomous orbit controller in the misc content group.
    public static final BlockEntry<EnemyCoreBlock> ENEMY_CORE_BLOCK = REGISTRATE.block("enemy_core", EnemyCoreBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(2.5F, 3.0F))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();

    // Function: omit enemy cannon registration entirely when its Create Big Cannons textures are unavailable.
    // Enemy propulsion uses only bundled textures and is also available without CBC.
    public static final BlockEntry<com.kodu16.vsie.content.misc.enemy_thruster.EnemyThrusterBlock> ENEMY_THRUSTER_BLOCK =
            REGISTRATE.block("enemy_thruster", com.kodu16.vsie.content.misc.enemy_thruster.EnemyThrusterBlock::new)
                    .properties(p -> p.mapColor(MapColor.METAL).sound(SoundType.METAL).strength(3.5F).noOcclusion())
                    .simpleItem().register();
    public static final @Nullable BlockEntry<EnemyCannonBlock> ENEMY_CANNON_BLOCK = registerEnemyCannon();
    public static final @Nullable BlockEntry<EnemyAutocannonBlock> ENEMY_AUTOCANNON_BLOCK = registerEnemyAutocannon();

    private static @Nullable BlockEntry<EnemyCannonBlock> registerEnemyCannon() {
        if (!ModList.get().isLoaded("createbigcannons")) {
            return null;
        }
        return REGISTRATE.block("enemy_cannon", EnemyCannonBlock::new)
                .properties(p -> p.mapColor(MapColor.METAL))
                .properties(p -> p.requiresCorrectToolForDrops())
                .properties(p -> p.sound(SoundType.METAL))
                .properties(p -> p.strength(5.5F, 4.0F))
                .properties(p -> p.noOcclusion())
                .simpleItem()
                .register();
    }

    private static @Nullable BlockEntry<EnemyAutocannonBlock> registerEnemyAutocannon() {
        if (!ModList.get().isLoaded("createbigcannons")) {
            return null;
        }
        // Function: the enemy autocannon is available only alongside its CBC projectile API and texture.
        return REGISTRATE.block("enemy_autocannon", EnemyAutocannonBlock::new)
                .properties(p -> p.mapColor(MapColor.METAL))
                .properties(p -> p.requiresCorrectToolForDrops())
                .properties(p -> p.sound(SoundType.METAL))
                .properties(p -> p.strength(5.5F, 4.0F))
                .properties(p -> p.noOcclusion())
                .simpleItem()
                .register();
    }

    public static final BlockEntry<MediumLaserTurretBlock> MEDIUM_LASER_TURRET_BLOCK = REGISTRATE.block("medium_laser_turret", MediumLaserTurretBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();

    public static final BlockEntry<SmallLaserTurretBlock> SMALL_LASER_TURRET_BLOCK = REGISTRATE.block("small_laser_turret", SmallLaserTurretBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();

    public static final BlockEntry<ShieldGeneratorBlock> SHIELD_GENERATOR_BLOCK = REGISTRATE.block("shield_generator", ShieldGeneratorBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();

    public static final BlockEntry<BasicVectorThrusterBlock> BASIC_VECTOR_THRUSTER_BLOCK = REGISTRATE.block("basic_vector_thruster", BasicVectorThrusterBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();

    public static final BlockEntry<InfraKnifeAcceleratorBlock> INFRA_KNIFE_ACCELERATOR_BLOCK = REGISTRATE.block("infra_knife_accelerator", InfraKnifeAcceleratorBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    // Function: register the linker-bound rail accelerator weapon block without introducing visual assets yet.
    public static final BlockEntry<ElectromagnetRailAcceleratorBlock> ELECTRO_MAGNET_RAIL_ACCELERATOR_BLOCK = REGISTRATE.block("electro_magnet_rail_accelerator", ElectromagnetRailAcceleratorBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();

    public static final BlockEntry<BasicMissileLauncherBlock> BASIC_MISSILE_LAUNCHER_BLOCK = REGISTRATE.block("basic_missile_launcher", BasicMissileLauncherBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    // Function: register the upward-only Gecko launch slot as a passive weapon-model block.
    public static final BlockEntry<VerticleLaunchingSlotBlock> VERTICLE_LAUNCHING_SLOT_BLOCK = REGISTRATE.block("verticle_launching_slot", VerticleLaunchingSlotBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    // Function: register the Java-model launch slot core that stores ordered slot links.
    public static final BlockEntry<VerticleLaunchingSlotCoreBlock> VERTICLE_LAUNCHING_SLOT_CORE_BLOCK = REGISTRATE.block("verticle_launching_slot_core", VerticleLaunchingSlotCoreBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<CenixPlasmaCannonBlock> CENIX_PLASMA_CANNON_BLOCK = REGISTRATE.block("cenix_plasma_cannon", CenixPlasmaCannonBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    // 功能：注册电磁导轨炮方块。
    public static final BlockEntry<ElectroMagnetRailCannonBlock> ELECTRO_MAGNET_RAIL_CANNON_BLOCK = REGISTRATE.block("electro_magnet_rail_cannon", ElectroMagnetRailCannonBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<ArcEmitterBlock> ARC_EMITTER_BLOCK = REGISTRATE.block("arc_emitter", ArcEmitterBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<RedstoneRelayBlock> REDSTONE_RELAY_BLOCK = REGISTRATE.block("redstone_relay", RedstoneRelayBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<MediumThrusterBlock> MEDIUM_THRUSTER_BLOCK = REGISTRATE.block("medium_thruster", MediumThrusterBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<LargeThrusterBlock> LARGE_THRUSTER_BLOCK = REGISTRATE.block("large_thruster", LargeThrusterBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<ParticleTurretBlock> PARTICLE_TURRET_BLOCK = REGISTRATE.block("particle_turret", ParticleTurretBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<HeavyElectroMagnetTurretBlock> HEAVY_ELECTROMAGNET_TURRET_BLOCK = REGISTRATE.block("heavy_electromagnet_turret", HeavyElectroMagnetTurretBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<HeavyLaserTurretBlock> HEAVY_LASER_TURRET_BLOCK = REGISTRATE.block("heavy_laser_turret", HeavyLaserTurretBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<BasicCIWSBlock> BASIC_CIWS_BLOCK = REGISTRATE.block("basic_ciws", BasicCIWSBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<SmallEnergyBatteryBlock> SMALL_ENERGY_BATTERY_BLOCK = REGISTRATE.block("small_energy_battery", SmallEnergyBatteryBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<MediumEnergyBatteryBlock> MEDIUM_ENERGY_BATTERY_BLOCK = REGISTRATE.block("medium_energy_battery", MediumEnergyBatteryBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<LargeEnergyBatteryBlock> LARGE_ENERGY_BATTERY_BLOCK = REGISTRATE.block("large_energy_battery", LargeEnergyBatteryBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<SmallFuelTankBlock> SMALL_FUELTANK_BLOCK = REGISTRATE.block("small_fueltank", SmallFuelTankBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<MediumFuelTankBlock> MEDIUM_FUELTANK_BLOCK = REGISTRATE.block("medium_fueltank", MediumFuelTankBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<LargeFuelTankBlock> LARGE_FUELTANK_BLOCK = REGISTRATE.block("large_fueltank", LargeFuelTankBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<BasicScreenBlock> BASIC_SCREEN_BLOCK = REGISTRATE.block("basic_screen", BasicScreenBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<AmmoBoxBlock> AMMO_BOX_BLOCK = REGISTRATE.block("ammo_box", AmmoBoxBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    // Function: small ammobox is a placeable durable ammo cartridge consumed by CIWS fire.
    public static final BlockEntry<Block> SMALL_AMMOBOX_BLOCK = REGISTRATE.block("small_ammobox", Block::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .item()
            .properties(p -> p.durability(SMALL_AMMOBOX_DURABILITY))
            .build()
            .register();
    // Function: electromagnet shell is a placeable block item so later edits can add real block behavior without replacing the ammo id.
    public static final BlockEntry<Block> ELECTRO_MAGNET_SHELL_BLOCK = REGISTRATE.block("electro_magnet_shell", Block::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<ElectroMagnetRailCoreBlock> ELECTRO_MAGNET_RAIL_CORE_BLOCK = REGISTRATE.block("electro_magnet_rail_core", ElectroMagnetRailCoreBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<ElectroMagnetRailTopBlock> ELECTRO_MAGNET_RAIL_TOP_BLOCK = REGISTRATE.block("electro_magnet_rail_top", ElectroMagnetRailTopBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();
    public static final BlockEntry<ElectroMagnetRailBlock> ELECTRO_MAGNET_RAIL_BLOCK = REGISTRATE.block("electro_magnet_rail", ElectroMagnetRailBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL))
            .properties(p -> p.requiresCorrectToolForDrops())
            .properties(p -> p.sound(SoundType.METAL))
            .properties(p -> p.strength(5.5f, 4.0f))
            .properties(p -> p.noOcclusion())
            .simpleItem()
            .register();

}
