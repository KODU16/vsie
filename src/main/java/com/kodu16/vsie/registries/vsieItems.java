package com.kodu16.vsie.registries;

import com.kodu16.vsie.content.item.HUD.horizontal_mark;
import com.kodu16.vsie.content.item.HUD.screen_bg;
import com.kodu16.vsie.content.item.HUD.targetframe;
import com.kodu16.vsie.content.item.HUD.targetframe_ally;
import com.kodu16.vsie.content.item.HUD.targetframe_enemy;
import com.kodu16.vsie.content.item.HUD.targetframe_enemy_locked;
import com.kodu16.vsie.content.aeroie_custom.CustomDevicePlacerItem;
import com.kodu16.vsie.content.aeroie_custom.CustomTurretTerminalItem;
import com.kodu16.vsie.content.aeroie_custom.export.RegionObjExportToolItem;
import com.kodu16.vsie.content.item.IFF.iff;
import com.kodu16.vsie.content.item.linker.linker;
import com.kodu16.vsie.content.item.particlecontainer.ParticleContainerItem;
import com.kodu16.vsie.content.item.shieldtool.shieldtool;
import com.kodu16.vsie.content.item.warpdatachip.warp_data_chip;
import com.kodu16.vsie.vsie;
//import com.deltasf.createpropulsion.physics_assembler.AssemblyGaugeItem;
//import com.deltasf.createpropulsion.utility.BurnableItem;
//import com.deltasf.createpropulsion.design_goggles.DesignGogglesItem;
import com.kodu16.vsie.content.item.testItem.testItem;
import com.simibubi.create.foundation.data.CreateRegistrate;
import com.tterrag.registrate.util.entry.ItemEntry;
import net.minecraft.world.item.Item;

public class vsieItems {
    public static final CreateRegistrate REGISTRATE = vsie.registrate();
    // Save-local structures never enter the reusable custom-device asset library.
    public static final ItemEntry<com.kodu16.vsie.content.worldobj.WorldObjToolItem> WORLD_OBJ_TOOL =
            REGISTRATE.item("world_obj_tool", com.kodu16.vsie.content.worldobj.WorldObjToolItem::new).register();
    public static void register() {} //Loads this class

    public static final ItemEntry<testItem> TEST_ITEM = REGISTRATE.item("test_item", testItem::new).register();
    public static final ItemEntry<linker> LINKER = REGISTRATE.item("linker", linker::new).register();
    public static final ItemEntry<horizontal_mark> HORIZONTAL_MARK = REGISTRATE.item("horizontal_mark", horizontal_mark::new).register();
    public static final ItemEntry<targetframe> TARGET_FRAME = REGISTRATE.item("target_frame", targetframe::new).register();
    public static final ItemEntry<targetframe_enemy> TARGET_FRAME_ENEMY = REGISTRATE.item("target_frame_enemy", targetframe_enemy::new).register();
    public static final ItemEntry<targetframe_enemy_locked> TARGET_FRAME_ENEMY_LOCKED = REGISTRATE.item("target_frame_enemy_locked", targetframe_enemy_locked::new).register();
    public static final ItemEntry<targetframe_ally> TARGET_FRAME_ALLY = REGISTRATE.item("target_frame_ally", targetframe_ally::new).register();
    public static final ItemEntry<screen_bg> SCREEN_BG = REGISTRATE.item("screen_bg", screen_bg::new).register();
    public static final ItemEntry<ParticleContainerItem> PARTICLE_CONTAINER = REGISTRATE.item("particle_container", ParticleContainerItem::new).register();
    // Function: basic missile ammo item consumed by the Basic Missile Launcher.
    public static final ItemEntry<Item> BASIC_MISSILE_ITEM = REGISTRATE.item("basic_missile", Item::new).register();
    public static final ItemEntry<iff> IFF = REGISTRATE.item("iff", iff::new).register();
    public static final ItemEntry<shieldtool> SHIELD_TOOL = REGISTRATE.item("shield_tool", shieldtool::new).register();
    public static final ItemEntry<warp_data_chip> WARP_DATA_CHIP = REGISTRATE.item("warp_data_chip", warp_data_chip::new).register();
    // Function: solid E-710 is a simple crafting ingredient reserved for future recipes.
    public static final ItemEntry<Item> SOLID_E710 = REGISTRATE.item("solid_e710", Item::new).register();
    // Function: advanced material items used by later crafting recipes.
    public static final ItemEntry<Item> COMPUTRONIC_SUBSTRATE = REGISTRATE.item("computronic_substrate", Item::new).register();
    public static final ItemEntry<Item> METALIC_MICROLATTICE = REGISTRATE.item("metalic_microlattice", Item::new).register();
    public static final ItemEntry<Item> SILICON_CARBIDE = REGISTRATE.item("silicon_carbide", Item::new).register();
    // Survival components hold their own definitions and stack only with identical components.
    public static final ItemEntry<com.kodu16.vsie.content.aeroie_custom.CustomDevicePartItem> CUSTOM_DEVICE_PART =
            REGISTRATE.item("custom_device_part", com.kodu16.vsie.content.aeroie_custom.CustomDevicePartItem::new).register();
    // Function: this reusable item selects and places any AeroIE custom definition.
    public static final ItemEntry<CustomDevicePlacerItem> CUSTOM_DEVICE_PLACER =
            REGISTRATE.item("custom_turret_placer", CustomDevicePlacerItem::new).register();
    // The dedicated terminal icon identifies the editor entry shared with the authoring command.
    public static final ItemEntry<CustomTurretTerminalItem> CUSTOM_TURRET_TERMINAL =
            REGISTRATE.item("custom_turret_terminal", CustomTurretTerminalItem::new).register();
    // The survey-scanner tool persists both selected region corners on its own item NBT.
    public static final ItemEntry<RegionObjExportToolItem> REGION_OBJ_EXPORT_TOOL =
            REGISTRATE.item("region_obj_export_tool", RegionObjExportToolItem::new).register();
}
