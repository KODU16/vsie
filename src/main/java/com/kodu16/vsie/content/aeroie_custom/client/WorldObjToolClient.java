package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.worldobj.WorldObjToolItem;
import com.kodu16.vsie.registries.vsieItems;
import com.kodu16.vsie.vsie;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Selects the dedicated normal or mirrored tool icon from its persisted structure-editing mode. */
@EventBusSubscriber(modid = vsie.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class WorldObjToolClient {
    private WorldObjToolClient() { }
    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(vsieItems.WORLD_OBJ_TOOL.get(),
                ResourceLocation.fromNamespaceAndPath(vsie.ID, "symmetry"),
                (stack, level, holder, seed) -> WorldObjToolItem.symmetryMode(stack) ? 1F : 0F));
    }
}
