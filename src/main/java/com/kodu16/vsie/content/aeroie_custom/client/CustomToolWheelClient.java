package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomToolModes;
import com.kodu16.vsie.content.controlseat.entity.ControlSeatMountEntity;
import com.kodu16.vsie.registries.vsieKeyMappings;
import com.kodu16.vsie.vsie;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** Opens the shared authoring wheel only for supported held items, without polling files or assets. */
@EventBusSubscriber(modid = vsie.ID, value = Dist.CLIENT)
public final class CustomToolWheelClient {
    private CustomToolWheelClient() { }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        while (vsieKeyMappings.KEY_AUTHORING_WHEEL.consumeClick()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen != null || mc.player == null || mc.level == null || mc.player.isSpectator()
                    || mc.player.getVehicle() instanceof ControlSeatMountEntity) continue;
            InteractionHand hand = CustomToolModes.index(mc.player.getMainHandItem()) >= 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            int mode = CustomToolModes.index(mc.player.getItemInHand(hand));
            if (mode >= 0) {
                // Do not leave an unused Alt camera-toggle queued for a later control-seat session.
                if (vsieKeyMappings.KEY_AUTHORING_WHEEL.getKey().equals(vsieKeyMappings.KEY_TOGGLE_LOCK.getKey()))
                    while (vsieKeyMappings.KEY_TOGGLE_LOCK.consumeClick()) { }
                mc.setScreen(new CustomToolWheelScreen(hand, mc.player.getInventory().selected, mode));
            }
        }
    }
    @SubscribeEvent public static void tooltip(ItemTooltipEvent event) {
        if (CustomToolModes.index(event.getItemStack()) >= 0)
            event.getToolTip().add(Component.translatable("screen.vsie.custom_tool_wheel.tooltip", vsieKeyMappings.KEY_AUTHORING_WHEEL.getTranslatedKeyMessage()).withStyle(ChatFormatting.AQUA));
    }
}
