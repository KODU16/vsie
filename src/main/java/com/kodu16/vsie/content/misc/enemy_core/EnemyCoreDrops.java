package com.kodu16.vsie.content.misc.enemy_core;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.items.ItemStackHandler;

/** Eight real item stacks with independent, player-mining-only reward probabilities. */
public final class EnemyCoreDrops {
    public static final int ROWS = 8;
    private final double[] chances = new double[ROWS];
    private final Runnable changed;
    private boolean claimed;
    private final ItemStackHandler inventory = new ItemStackHandler(ROWS) {
        @Override protected void onContentsChanged(int slot) { changed.run(); }
    };

    public EnemyCoreDrops(Runnable changed) { this.changed = changed; }
    public ItemStackHandler inventory() { return inventory; }
    public double[] chances() { return chances.clone(); }

    public void setChances(double[] values) {
        if (values == null || values.length != ROWS) throw new IllegalArgumentException("Expected eight drop chances");
        for (double value : values) if (!Double.isFinite(value) || value < 0 || value > 100)
            throw new IllegalArgumentException("Drop chance must be between 0 and 100");
        System.arraycopy(values, 0, chances, 0, ROWS);
        changed.run();
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        // ItemStackHandler preserves counts and data components for saved schematics.
        tag.put("Inventory", inventory.serializeNBT(registries));
        for (int i = 0; i < ROWS; i++) tag.putDouble("Chance" + i, chances[i]);
        return tag;
    }

    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        inventory.deserializeNBT(registries, tag.getCompound("Inventory"));
        if (inventory.getSlots() != ROWS) inventory.setSize(ROWS);
        for (int i = 0; i < ROWS; i++) {
            double chance = tag.getDouble("Chance" + i);
            chances[i] = Double.isFinite(chance) ? Math.max(0, Math.min(100, chance)) : 0;
        }
        claimed = false;
    }

    /** Called only from Block.playerDestroy, never generic destruction or inventory removal. */
    public void dropOnMining(Level level, BlockPos pos) {
        if (level.isClientSide || claimed) return;
        claimed = true;
        for (int i = 0; i < ROWS; i++) {
            ItemStack stack = inventory.getStackInSlot(i).copy();
            inventory.setStackInSlot(i, ItemStack.EMPTY);
            if (!stack.isEmpty() && (chances[i] >= 100 || level.random.nextDouble() * 100 < chances[i]))
                Block.popResource(level, pos, stack);
        }
    }
}
