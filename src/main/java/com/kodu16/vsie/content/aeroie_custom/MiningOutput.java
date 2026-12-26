package com.kodu16.vsie.content.aeroie_custom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;

// A rejected batch stalls the head until the player or logistics frees capacity.
final class MiningOutput {
    private int blockedCount = -1;

    // Only the internal harvest path can write a new stack. Logistics can simulate or extract.
    static net.neoforged.neoforge.items.IItemHandler extractionOnly(IItemHandlerModifiable slots) {
        return new net.neoforged.neoforge.items.IItemHandler() {
            public int getSlots() { return slots.getSlots(); }
            public int getSlotLimit(int slot) { return slots.getSlotLimit(slot); }
            public ItemStack getStackInSlot(int slot) { return slots.getStackInSlot(slot).copy(); }
            public boolean isItemValid(int slot, ItemStack item) { return false; }
            public ItemStack insertItem(int slot, ItemStack item, boolean simulate) { return item; }
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return slots.extractItem(slot, amount, simulate);
            }
        };
    }

    boolean ready(IItemHandlerModifiable inventory) {
        int count = 0;
        boolean room = false;
        for (int i = 0; i < inventory.getSlots(); i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            count += stack.getCount();
            room |= stack.isEmpty() || stack.getCount() < Math.min(stack.getMaxStackSize(), inventory.getSlotLimit(i));
        }
        if (count < blockedCount) blockedCount = -1;
        return room && blockedCount < 0;
    }

    void mine(ServerLevel level, BlockPos pos, int fortune, IItemHandlerModifiable inventory) {
        if (!level.isLoaded(pos) || !ready(inventory)) return;
        var state = level.getBlockState(pos);
        if (state.isAir() || state.getDestroySpeed(level, pos) < 0) return;
        ItemStack tool = new ItemStack(Items.NETHERITE_PICKAXE);
        if (fortune > 0) tool.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.FORTUNE), fortune);
        // Roll loot once. Simulate the entire batch together so multiple drops cannot reserve the same slot.
        var drops = Block.getDrops(state, level, pos, level.getBlockEntity(pos), null, tool);
        var staged = new ItemStackHandler(inventory.getSlots());
        int count = 0;
        for (int i = 0; i < inventory.getSlots(); i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            staged.setStackInSlot(i, stack.copy());
            count += stack.getCount();
        }
        for (ItemStack drop : drops) {
            if (!ItemHandlerHelper.insertItemStacked(staged, drop.copy(), false).isEmpty()) {
                blockedCount = count;
                return;
            }
        }
        if (!level.destroyBlock(pos, false)) return;
        for (int i = 0; i < inventory.getSlots(); i++) {
            ItemStack result = staged.getStackInSlot(i);
            if (!ItemStack.matches(result, inventory.getStackInSlot(i))) inventory.setStackInSlot(i, result);
        }
    }
}
