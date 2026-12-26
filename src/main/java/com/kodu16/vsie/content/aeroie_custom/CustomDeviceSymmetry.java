package com.kodu16.vsie.content.aeroie_custom;

import com.kodu16.vsie.content.controlseat.server.PlacedPeripheralAutoLink;
import com.kodu16.vsie.content.worldobj.WorldObjSpace;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.equipment.symmetryWand.SymmetryWandItem;
import com.simibubi.create.infrastructure.config.AllConfigs;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import java.util.HashSet;
import java.util.Objects;

// These definition-backed blocks have no BlockItem. Use Create's mirror geometry directly.
final class CustomDeviceSymmetry {
    static void place(UseOnContext context, BlockPos origin, BlockState source, String json, boolean consume) {
        var player = context.getPlayer();
        if (player == null || !(context.getLevel() instanceof ServerLevel level)) return;
        var inventory = player.getInventory();
        var template = context.getItemInHand().copyWithCount(1);
        var seen = new HashSet<BlockPos>();
        seen.add(origin);
        var space = WorldObjSpace.id(level, origin);
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            var wand = inventory.getItem(slot);
            if (!AllItems.WAND_OF_SYMMETRY.isIn(wand) || !SymmetryWandItem.isEnabled(wand)) continue;
            var mirror = SymmetryWandItem.getMirror(wand);
            if (!mirror.enable || mirror.getPosition().distanceTo(Vec3.atLowerCornerOf(origin))
                    > AllConfigs.server().equipment.maxSymmetryWandRange.get()
                    || !Objects.equals(space, WorldObjSpace.id(level, BlockPos.containing(mirror.getPosition())))) continue;
            for (var entry : mirror.process(origin, source).entrySet()) {
                var pos = entry.getKey().immutable();
                var state = entry.getValue();
                if (!seen.add(pos) || !state.is(source.getBlock()) || level.isOutsideBuildHeight(pos)
                        || !level.getWorldBorder().isWithinBounds(pos) || !WorldObjSpace.loaded(level,pos)
                        || !Objects.equals(space, WorldObjSpace.id(level,pos))
                        || !level.mayInteract(player,pos) || !player.mayUseItemAt(pos,context.getClickedFace(),template)
                        || !level.getBlockState(pos).canBeReplaced() || !state.canSurvive(level,pos)
                        || !level.isUnobstructed(state,pos,net.minecraft.world.phys.shapes.CollisionContext.of(player))) continue;
                // Reserve one original and charge only matching parts for successful extra placements.
                ItemStack payment = ItemStack.EMPTY;
                if (consume && !player.isCreative()) {
                    for (var stack : inventory.items) {
                        if (stack.getCount() > (stack == context.getItemInHand() ? 1 : 0)
                                && ItemStack.isSameItemSameComponents(template,stack)) { payment = stack; break; }
                    }
                    if (payment.isEmpty()) return;
                }
                var snapshot = BlockSnapshot.create(level.dimension(),level,pos);
                if (!level.setBlock(pos,state,3)) continue;
                boolean committed = false;
                try {
                    var block = level.getBlockEntity(pos);
                    if (!(block instanceof CustomDeviceBlockEntity device)) continue;
                    device.setDefinitionJson(json);
                    if (EventHooks.onBlockPlace(player,snapshot,context.getClickedFace())
                            || level.getBlockEntity(pos) != block) continue;
                    PlacedPeripheralAutoLink.queue(block);
                    if (!payment.isEmpty()) payment.shrink(1);
                    committed = true;
                } finally {
                    if (!committed) snapshot.restore(3);
                }
            }
        }
    }
}
