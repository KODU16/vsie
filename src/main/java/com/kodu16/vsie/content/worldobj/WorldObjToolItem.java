package com.kodu16.vsie.content.worldobj;

import com.kodu16.vsie.content.aeroie_custom.export.RegionExportSelection;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import java.util.List;

/** Two clicks select the geometry; a separate third click chooses its anchor before capture. */
public final class WorldObjToolItem extends Item {
    public WorldObjToolItem(Properties properties) { super(properties.stacksTo(1)); }

    private static final net.minecraft.nbt.CompoundTag SYMMETRY_TAG = symmetryTag();
    private static net.minecraft.nbt.CompoundTag symmetryTag() {
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putBoolean("WorldObjSymmetryMode", true);
        return tag;
    }

    /** Read just the mode flag without copying all inactive tool states during item rendering. */
    public static boolean symmetryMode(ItemStack stack) {
        return stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                net.minecraft.world.item.component.CustomData.EMPTY).matchedBy(SYMMETRY_TAG);
    }

    @Override public Component getName(ItemStack stack) {
        // The inventory name follows the persisted mode, just like its model predicate.
        return Component.translatable("item.vsie.world_obj_tool." + (symmetryMode(stack) ? "symmetry_name" : "placement_name"));
    }

    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        // Consume the tool click before machines can open their normal interaction menu.
        return useOn(context);
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        Level level = context.getLevel();
        var pos = context.getClickedPos();
        if (symmetryMode(context.getItemInHand())) {
            if (player instanceof ServerPlayer server) {
                if (level.getBlockEntity(pos) instanceof WorldObjBlockEntity block && block.assetId() != null)
                    WorldObjSymmetryService.copy(server, block);
                else player.displayClientMessage(Component.translatable("message.vsie.world_obj.mirror_target"), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (level.getBlockEntity(pos) instanceof WorldObjBlockEntity block && block.assetId() != null) {
            if (level.isClientSide) ClientAccess.open(block);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (player instanceof ServerPlayer server) {
            ItemStack stack = context.getItemInHand();
            if (player.isShiftKeyDown()) {
                RegionExportSelection.clear(stack);
                player.displayClientMessage(Component.translatable("message.vsie.region_export.cleared"), true);
            } else if (RegionExportSelection.complete(stack).filter(s -> s.isIn(level)).isPresent()) {
                var selection = RegionExportSelection.complete(stack).orElseThrow();
                // Outside the selection, place against the clicked face without overwriting its support block.
                var min = selection.min(); var max = selection.max();
                boolean inside = pos.getX() >= min.getX() && pos.getX() <= max.getX()
                        && pos.getY() >= min.getY() && pos.getY() <= max.getY()
                        && pos.getZ() >= min.getZ() && pos.getZ() <= max.getZ();
                WorldObjService.begin(server, selection, inside ? pos : pos.relative(context.getClickedFace()));
            } else if (RegionExportSelection.first(stack).isEmpty()
                    || RegionExportSelection.dimension(stack).filter(level.dimension().location()::equals).isEmpty()) {
                RegionExportSelection.setFirst(stack, level, pos);
                player.displayClientMessage(Component.translatable("message.vsie.region_export.first", pos.toShortString()), true);
            } else if (!RegionExportSelection.isSameSubLevel(stack, level, pos)) {
                player.displayClientMessage(Component.translatable("message.vsie.world_obj.same_space"), true);
            } else {
                RegionExportSelection.setSecond(stack, pos);
                // Completing the box is non-destructive; wait for the explicit anchor click.
                player.displayClientMessage(Component.translatable("message.vsie.world_obj.choose_anchor"), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer server) {
            if (player.isShiftKeyDown()) {
                // Air use switches modes; shift-clicking a block still clears placement selections.
                boolean enabled = !symmetryMode(stack);
                com.kodu16.vsie.utility.ItemStackNbt.update(stack, tag -> tag.putBoolean("WorldObjSymmetryMode", enabled));
                player.displayClientMessage(Component.translatable("message.vsie.world_obj.mode_" + (enabled ? "symmetry" : "placement")), true);
                player.getCooldowns().addCooldown(this, 5);
            }
            else RegionExportSelection.complete(stack).filter(s -> s.isIn(level)).ifPresent(s ->
                    player.displayClientMessage(Component.translatable("message.vsie.world_obj.choose_anchor"), true));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.vsie.world_obj_tool.hint").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("message.vsie.world_obj.mode_" + (symmetryMode(stack) ? "symmetry" : "placement")).withStyle(ChatFormatting.YELLOW));
        tooltip.add(Component.translatable("item.vsie.world_obj_tool.symmetry").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.vsie.world_obj_tool.destroy").withStyle(ChatFormatting.GOLD));
        RegionExportSelection.complete(stack).ifPresent(s -> tooltip.add(Component.translatable(
                "item.vsie.region_obj_export_tool.selection", s.first().toShortString(), s.second().toShortString(), s.volume())));
    }

    @OnlyIn(Dist.CLIENT)
    private static final class ClientAccess {
        private static void open(WorldObjBlockEntity block) { com.kodu16.vsie.content.aeroie_custom.client.WorldObjClient.open(block.getBlockPos(), block.assetId()); }
    }
}
