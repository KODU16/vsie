package com.kodu16.vsie.registries;

import javax.annotation.Nonnull;

import com.kodu16.vsie.vsie;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.CreativeModeTab.DisplayItemsGenerator;
import net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.minecraft.world.item.CreativeModeTab.Output;

public class vsieCreativeTab {
    // 功能：使用 NeoForge DeferredRegister 注册 VSIE 创造标签页。
    private static final DeferredRegister<CreativeModeTab> REGISTER = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, vsie.ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> BASE_TAB = REGISTER.register("base",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.vsie.base"))
                    .withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
                    .icon(vsieBlocks.CONTROL_SEAT_BLOCK::asStack)
                    .displayItems(new RegistrateDisplayItemsGenerator())
                    .build());

    public static void register(IEventBus modEventBus){
        REGISTER.register(modEventBus);
        modEventBus.addListener(vsieCreativeTab::populateOperatorTab);
    }

    private static void populateOperatorTab(net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event) {
        // Every hostile device is restricted to operator utilities, including other tabs' search entries.
        List<ItemLike> devices = new ArrayList<>();
        devices.add(vsieBlocks.ENEMY_CORE_BLOCK.get());
        devices.add(vsieBlocks.ENEMY_THRUSTER_BLOCK.get());
        if (vsieBlocks.ENEMY_CANNON_BLOCK != null) devices.add(vsieBlocks.ENEMY_CANNON_BLOCK.get());
        if (vsieBlocks.ENEMY_AUTOCANNON_BLOCK != null) devices.add(vsieBlocks.ENEMY_AUTOCANNON_BLOCK.get());
        // Legacy tool IDs remain loadable, but do not duplicate the shared terminal in creative/search tabs.
        for (ItemLike tool : List.of(vsieItems.CUSTOM_DEVICE_PLACER.get(), vsieItems.REGION_OBJ_EXPORT_TOOL.get(), vsieItems.WORLD_OBJ_TOOL.get()))
            event.remove(new ItemStack(tool), CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
        boolean operatorTab = event.getTabKey().equals(CreativeModeTabs.OP_BLOCKS) && event.hasPermissions();
        for (ItemLike device : devices) {
            ItemStack stack = new ItemStack(device);
            event.remove(stack, CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
            if (operatorTab) event.accept(stack);
        }
    }

    private static class RegistrateDisplayItemsGenerator implements DisplayItemsGenerator {
        public RegistrateDisplayItemsGenerator() {}

        @Override
        public void accept(@Nonnull ItemDisplayParameters parameters, @Nonnull Output output) {
            // Function: creative tab groups items by progression and station role for faster browsing.
            output.accept(vsieItems.SOLID_E710);
            output.accept(vsieItems.COMPUTRONIC_SUBSTRATE);
            output.accept(vsieItems.METALIC_MICROLATTICE);
            output.accept(vsieItems.SILICON_CARBIDE);

            output.accept(vsieFluids.DTFUEL.getBucket().get());
            output.accept(vsieFluids.CHARGED_PARTICLES_FUEL.getBucket().get());
            output.accept(vsieFluids.E710.getBucket().get());
            // Culinary liquids are regular progression content.
            output.accept(vsieFluids.ICE_CREAM_BASE.getBucket().get());
            output.accept(vsieFluids.ICE_CREAM.getBucket().get());

            output.accept(vsieItems.PARTICLE_CONTAINER);
            output.accept(vsieItems.BASIC_MISSILE_ITEM);
            output.accept(vsieBlocks.SMALL_AMMOBOX_BLOCK);
            output.accept(vsieBlocks.ELECTRO_MAGNET_SHELL_BLOCK);

            output.accept(vsieBlocks.CONTROL_SEAT_BLOCK);
            // Keep both pilot controller variants together in the creative inventory.
            output.accept(vsieBlocks.VEHICLE_CONTROL_SEAT_BLOCK);
            output.accept(vsieBlocks.AUTOMATIC_CONTROL_SEAT);

            output.accept(vsieItems.LINKER);
            output.accept(vsieItems.IFF);
            output.accept(vsieItems.SHIELD_TOOL);
            output.accept(vsieItems.WARP_DATA_CHIP);
            // One creative entry exposes all five authoring tool shapes through the Alt wheel.
            output.accept(vsieItems.CUSTOM_TURRET_TERMINAL);
            // Place the survival station next to the custom authoring entry.
            output.accept(vsieBlocks.CUSTOM_CRAFTING_BENCH);
            //output.accept(vsieBlocks.BASIC_SCREEN_BLOCK);
            output.accept(vsieBlocks.REDSTONE_RELAY_BLOCK);
            output.accept(vsieBlocks.SHIELD_GENERATOR_BLOCK);
            output.accept(vsieBlocks.AMMO_BOX_BLOCK);

            output.accept(vsieBlocks.SMALL_ENERGY_BATTERY_BLOCK);
            output.accept(vsieBlocks.MEDIUM_ENERGY_BATTERY_BLOCK);
            output.accept(vsieBlocks.LARGE_ENERGY_BATTERY_BLOCK);
            output.accept(vsieBlocks.SMALL_FUELTANK_BLOCK);
            output.accept(vsieBlocks.MEDIUM_FUELTANK_BLOCK);
            output.accept(vsieBlocks.LARGE_FUELTANK_BLOCK);

            output.accept(vsieBlocks.BASIC_THRUSTER_BLOCK);
            output.accept(vsieBlocks.BASIC_VECTOR_THRUSTER_BLOCK);
            output.accept(vsieBlocks.MEDIUM_THRUSTER_BLOCK);
            output.accept(vsieBlocks.LARGE_THRUSTER_BLOCK);

            output.accept(vsieBlocks.SMALL_LASER_TURRET_BLOCK);
            output.accept(vsieBlocks.MEDIUM_LASER_TURRET_BLOCK);
            output.accept(vsieBlocks.PARTICLE_TURRET_BLOCK);
            output.accept(vsieBlocks.BASIC_CIWS_BLOCK);
            output.accept(vsieBlocks.HEAVY_ELECTROMAGNET_TURRET_BLOCK);
            output.accept(vsieBlocks.HEAVY_LASER_TURRET_BLOCK);

            output.accept(vsieBlocks.BASIC_MISSILE_LAUNCHER_BLOCK);
            output.accept(vsieBlocks.VERTICLE_LAUNCHING_SLOT_BLOCK);
            output.accept(vsieBlocks.VERTICLE_LAUNCHING_SLOT_CORE_BLOCK);
            output.accept(vsieBlocks.ARC_EMITTER_BLOCK);
            output.accept(vsieBlocks.CENIX_PLASMA_CANNON_BLOCK);
            output.accept(vsieBlocks.INFRA_KNIFE_ACCELERATOR_BLOCK);
            output.accept(vsieBlocks.ELECTRO_MAGNET_RAIL_CANNON_BLOCK);

            output.accept(vsieBlocks.ELECTRO_MAGNET_RAIL_CORE_BLOCK);
            output.accept(vsieBlocks.ELECTRO_MAGNET_RAIL_TOP_BLOCK);
            output.accept(vsieBlocks.ELECTRO_MAGNET_RAIL_BLOCK);
            output.accept(vsieBlocks.ELECTRO_MAGNET_RAIL_ACCELERATOR_BLOCK);

            output.accept(vsieItems.TEST_ITEM);
        }
    }
}
