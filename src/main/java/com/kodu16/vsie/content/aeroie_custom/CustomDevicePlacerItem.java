package com.kodu16.vsie.content.aeroie_custom;

import com.kodu16.vsie.utility.NbtUtf8;

import com.kodu16.vsie.content.aeroie_custom.client.CustomDeviceSelectorScreen;
import com.kodu16.vsie.registries.vsieBlocks;
import com.kodu16.vsie.utility.ItemStackNbt;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.io.IOException;
import java.util.List;

/** Shift-selects a saved definition and places its passive Gecko block on a block face. */
public final class CustomDevicePlacerItem extends Item {
    public static final String DEFINITION_TAG = "CustomDeviceDefinition";

    public CustomDevicePlacerItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    public static String getDefinitionJson(ItemStack stack) {
        CompoundTag tag = ItemStackNbt.get(stack);
        return tag == null ? "" : NbtUtf8.get(tag, DEFINITION_TAG);
    }

    public static void setDefinitionJson(ItemStack stack, String json) {
        CustomDeviceDefinition definition = CustomDeviceDefinition.fromJson(json);
        CompoundTag tag = ItemStackNbt.getOrCreate(stack);
        NbtUtf8.put(tag, DEFINITION_TAG, definition.toJson());
        ItemStackNbt.set(stack, tag);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        // Reject selection as well as placement for non-operators.
        if (!CustomTerminalPermissions.check(player)) return InteractionResultHolder.fail(stack);
        if (player.isShiftKeyDown() && level.isClientSide) {
            ClientAccess.openSelector(hand);
            return InteractionResultHolder.success(stack);
        }
        return InteractionResultHolder.pass(stack);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player interactingPlayer = context.getPlayer();
        // Validate before any client UI or server world mutation.
        if (!CustomTerminalPermissions.check(interactingPlayer)) return InteractionResult.FAIL;
        if (interactingPlayer != null && interactingPlayer.isShiftKeyDown()) {
            if (level.isClientSide) {
                ClientAccess.openSelector(context.getHand());
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(context.getPlayer() instanceof ServerPlayer player)) {
            return InteractionResult.PASS;
        }

        String json = getDefinitionJson(context.getItemInHand());
        final CustomDeviceDefinition definition;
        try {
            definition = CustomDeviceDefinition.fromJson(json);
        } catch (IllegalArgumentException exception) {
            player.displayClientMessage(Component.translatable("item.vsie.custom_turret_placer.no_selection"), true);
            return InteractionResult.FAIL;
        }

        return placeDefinition(context, definition, false);
    }

    /** Ordinary crafted parts share geometry placement, but consume only after initialization succeeds. */
    public static InteractionResult placeDefinition(UseOnContext context, CustomDeviceDefinition definition, boolean consume) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null || player.isSpectator()) return InteractionResult.FAIL;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        // Validate the placement budget before changing the world or consuming a crafted part.
        try {
            if (CustomDeviceResourceGuard.exceedsPlacementBoneLimit(definition)) {
                player.displayClientMessage(Component.translatable("tooltip.vsie.custom_part.bone_limit")
                        .withStyle(ChatFormatting.RED), true);
                return InteractionResult.FAIL;
            }
        } catch (IOException | RuntimeException exception) {
            return InteractionResult.FAIL;
        }
        if (CustomDeviceResourceGuard.firstMissingObj(definition).isPresent()) return InteractionResult.FAIL;
        BlockPos clicked = context.getClickedPos();
        int[] targetCoordinates = CustomDeviceAnchor.placementTarget(
                clicked.getX(), clicked.getY(), clicked.getZ(),
                context.getClickedFace().getStepX(), context.getClickedFace().getStepY(),
                context.getClickedFace().getStepZ());
        BlockPos target = new BlockPos(targetCoordinates[0], targetCoordinates[1], targetCoordinates[2]);
        BlockPlaceContext placementContext = new BlockPlaceContext(context);
        Block targetBlock = switch (definition.deviceType) {
            case "weapon" -> vsieBlocks.CUSTOM_WEAPON_BLOCK.get();
            case "thruster" -> vsieBlocks.CUSTOM_THRUSTER_BLOCK.get();
            case "decoration" -> vsieBlocks.CUSTOM_DECORATION_BLOCK.get();
            default -> vsieBlocks.CUSTOM_TURRET_BLOCK.get();
        };
        // Function: reuse each AeroIE device class's directional placement rule instead of writing a fixed state.
        BlockState state = targetBlock.getStateForPlacement(placementContext);
        if (state == null) {
            return InteractionResult.FAIL;
        }
        if (!level.mayInteract(player, target)
                || !player.mayUseItemAt(target, context.getClickedFace(), context.getItemInHand())
                || !level.getBlockState(target).canBeReplaced() || !level.setBlock(target, state, 3)) {
            return InteractionResult.FAIL;
        }
        BlockEntity blockEntity = level.getBlockEntity(target);
        if (blockEntity instanceof CustomDeviceBlockEntity customDevice) {
            customDevice.setDefinitionJson(definition.toJson());
        } else {
            level.removeBlock(target, false);
            return InteractionResult.FAIL;
        }
        // Custom placement writes blocks directly; enqueue only after the definition is initialized.
        com.kodu16.vsie.content.controlseat.server.PlacedPeripheralAutoLink.queue(blockEntity);
        // Mirror only the authored definition, never live inventory or seat metadata.
        CustomDeviceSymmetry.place(context, target, state, definition.toJson(), consume);
        if (consume) context.getItemInHand().shrink(1);
        player.displayClientMessage(Component.translatable(
                "item.vsie.custom_turret_placer.placed", definition.name), true);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        try {
            CustomDeviceDefinition definition = CustomDeviceDefinition.fromJson(getDefinitionJson(stack));
            tooltip.add(Component.translatable("item.vsie.custom_turret_placer.selected", definition.name)
                    .withStyle(ChatFormatting.AQUA));
            // The operator placer has the same placement policy as the crafted item.
            if (definition.exceedsPlacementBoneLimit()) {
                tooltip.add(Component.translatable("tooltip.vsie.custom_part.bone_limit").withStyle(ChatFormatting.RED));
            }
            // Show provenance on the item as well as in the shared definition selector.
            tooltip.add(Component.translatable("screen.vsie.custom_gecko.source." + definition.assetSource)
                    .withStyle(ChatFormatting.GRAY));
            definition.libraryOrigin().forEach(line -> tooltip.add(line.copy().withStyle(ChatFormatting.GRAY)));
        } catch (IllegalArgumentException exception) {
            tooltip.add(Component.translatable("item.vsie.custom_turret_placer.unselected")
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    @OnlyIn(Dist.CLIENT)
    private static final class ClientAccess {
        private static void openSelector(InteractionHand hand) {
            net.minecraft.client.Minecraft.getInstance().setScreen(new CustomDeviceSelectorScreen(hand));
        }
    }
}
