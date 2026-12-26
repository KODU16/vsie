package com.kodu16.vsie.content.aeroie_custom;

import com.kodu16.vsie.utility.NbtUtf8;

import com.kodu16.vsie.registries.vsieItems;
import com.kodu16.vsie.utility.ItemStackNbt;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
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
            NbtUtf8.put(tag, "IconPng", definition.crafting.iconPng);
        });
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(definition.name));
        return stack;
    }
    /** Tooltip data comes from the same portable snapshot that will be placed in the world. */
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        try {
            var d = CustomDeviceDefinition.fromJson(CustomDevicePlacerItem.getDefinitionJson(stack));
            info(tooltip, "type", Component.translatable("screen.vsie.custom_turret_selector.filter." + d.deviceType), ChatFormatting.GOLD);
            info(tooltip, "source", Component.translatable("screen.vsie.custom_gecko.source." + d.assetSource), ChatFormatting.DARK_GRAY);
            info(tooltip, "id", d.id, ChatFormatting.DARK_GRAY);
            d.libraryOrigin().forEach(line -> tooltip.add(line.copy().withStyle(ChatFormatting.GRAY)));
            boolean weapon = "turret".equals(d.deviceType) || "weapon".equals(d.deviceType);
            if (weapon) {
                boolean energy = d.usesBeam();
                // Mining components display the harvest level alongside the energy cost.
                if (d.isMining()) info(tooltip, "fortune", d.fortuneLevel, ChatFormatting.GREEN);
                info(tooltip, "weapon", d.isMining() ? Component.translatable("screen.vsie.custom_turret_editor.weapon_type." + d.weaponType)
                        : Component.translatable("tooltip.vsie.custom_part." + (energy ? "energy_weapon" : "projectile_weapon")), ChatFormatting.AQUA);
                info(tooltip, "cooldown", d.fireCooldownTicks, ChatFormatting.GREEN);
                info(tooltip, "emitters", d.effectiveFirepointCount(), ChatFormatting.GREEN);
                if ("turret".equals(d.deviceType)) info(tooltip, "rotation", d.rotationSpeedDegreesPerTick, ChatFormatting.GREEN);
                if (energy) {
                    info(tooltip, "energy", d.energyPerTick, ChatFormatting.BLUE);
                    info(tooltip, "ammo", Component.translatable("tooltip.vsie.custom_part.no_ammo"), ChatFormatting.YELLOW);
                    info(tooltip, "laser_radius", d.laserRadius, ChatFormatting.AQUA);
                } else {
                    var id = ResourceLocation.tryParse(d.ammoItemId);
                    Component ammo = id != null && BuiltInRegistries.ITEM.containsKey(id)
                            ? Component.translatable(BuiltInRegistries.ITEM.get(id).getDescriptionId()).append(" (" + d.ammoItemId + ")")
                            : Component.literal(d.ammoItemId);
                    info(tooltip, "ammo", ammo, ChatFormatting.YELLOW);
                    info(tooltip, "damage", d.projectileDamage, ChatFormatting.RED);
                    info(tooltip, "projectile_speed", d.projectileSpeedBlocksPerSecond, ChatFormatting.GREEN);
                    // Display the authored seconds and the actual integer terrain range together.
                    info(tooltip, "penetration_seconds", d.projectilePenetrationSeconds, ChatFormatting.AQUA);
                    info(tooltip, "penetration_distance", Math.floor(d.projectileSpeedBlocksPerSecond * d.projectilePenetrationSeconds), ChatFormatting.AQUA);
                    info(tooltip, "explosion", d.projectileExplosionRadius, ChatFormatting.RED);
                    info(tooltip, "lifetime", d.projectileLifetimeTicks, ChatFormatting.GRAY);
                    if (d.firepointCount > 1) info(tooltip, "interval", d.firepointIntervalTicks, ChatFormatting.GREEN);
                }
            } else if ("thruster".equals(d.deviceType)) {
                info(tooltip, "thrust", d.thrusterThrust, ChatFormatting.GREEN);
                info(tooltip, "fuel", d.thrusterFuel, ChatFormatting.YELLOW);
                info(tooltip, "fuel_rate", d.thrusterFuelMbPerTickPerPercent, ChatFormatting.GOLD);
                info(tooltip, "flames", d.flamepointCount, ChatFormatting.AQUA);
                info(tooltip, "trails", d.trailpointCount, ChatFormatting.AQUA);
            } else {
                info(tooltip, "bones", d.bones.size(), ChatFormatting.GRAY);
            }
            // The synchronized placement limit is checked independently of the item's recipe.
            if (d.exceedsPlacementBoneLimit()) {
                tooltip.add(Component.translatable("tooltip.vsie.custom_part.bone_limit").withStyle(ChatFormatting.RED));
            }
            // Description is the final custom line, after every type-specific parameter.
            if (!d.description.isBlank()) tooltip.add(Component.literal(d.description).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        } catch (IllegalArgumentException ignored) {
            tooltip.add(Component.translatable("tooltip.vsie.custom_part.invalid").withStyle(ChatFormatting.RED));
        }
    }

    private static void info(List<Component> tooltip, String key, Object value, ChatFormatting color) {
        tooltip.add(Component.translatable("tooltip.vsie.custom_part." + key, value).withStyle(color));
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() == null || context.getPlayer().isSpectator()) return InteractionResult.FAIL;
        try {
            var definition = CustomDeviceDefinition.fromJson(CustomDevicePlacerItem.getDefinitionJson(context.getItemInHand()));
            return CustomDevicePlacerItem.placeDefinition(context, definition, true);
        } catch (IllegalArgumentException e) { return InteractionResult.FAIL; }
    }
}
