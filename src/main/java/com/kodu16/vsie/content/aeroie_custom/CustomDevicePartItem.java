package com.kodu16.vsie.content.aeroie_custom;

import com.kodu16.vsie.registries.vsieItems;
import com.kodu16.vsie.utility.ItemStackNbt;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;

/** Stackable, consumable survival component carrying an immutable definition and its portable icon. */
public final class CustomDevicePartItem extends Item {
    public CustomDevicePartItem(Properties properties) { super(properties.stacksTo(64)); }
    public static ItemStack create(CustomDeviceDefinition definition) {
        ItemStack stack = new ItemStack(vsieItems.CUSTOM_DEVICE_PART.get());
        CustomDevicePlacerItem.setDefinitionJson(stack, definition.toJson());
        // Duplicate only tiny display metadata to avoid parsing full geometry during every item render.
        ItemStackNbt.update(stack, tag -> {
            tag.putString("DeviceType", definition.deviceType);
            tag.putString("IconPng", definition.crafting.iconPng);
        });
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(definition.name));
        return stack;
    }
    @Override public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() == null || context.getPlayer().isSpectator()) return InteractionResult.FAIL;
        try {
            var definition = CustomDeviceDefinition.fromJson(CustomDevicePlacerItem.getDefinitionJson(context.getItemInHand()));
            return CustomDevicePlacerItem.placeDefinition(context, definition, true);
        } catch (IllegalArgumentException e) { return InteractionResult.FAIL; }
    }
}
