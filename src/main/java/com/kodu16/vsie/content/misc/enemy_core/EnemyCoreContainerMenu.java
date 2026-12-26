package com.kodu16.vsie.content.misc.enemy_core;

import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.registries.ModMenuTypes;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

public class EnemyCoreContainerMenu extends AbstractContainerMenu {
    private final double[] dropChances;
    private boolean dropsVisible;
    public double[] getDropChances() { return dropChances.clone(); }
    public void setDropsVisible(boolean visible) { dropsVisible = visible; }
    private final BlockPos blockPosition;
    private final String enemyPattern;
    private final String allyPattern;
    private final double orbitRadius;
    private final double normalSpeed;
    private final double maxSpeed;
    private final double maxAcceleration;
    // The opening snapshot carries design count and current working bindings separately.
    private final int maxEnemyThrusters;
    private final int boundEnemyThrusters;
    private final boolean largeShipMode;
    private final EnemyAiSettings aiSettings;
    private final double skillEnergy;

    public EnemyCoreContainerMenu(
            int id,
            Inventory inventory,
            BlockPos blockPosition,
            String enemyPattern,
            String allyPattern,
            double orbitRadius,
            double normalSpeed,
            double maxSpeed,
            double maxAcceleration,
            int maxEnemyThrusters,
            int boundEnemyThrusters,
            boolean largeShipMode,
            EnemyAiSettings aiSettings,
            double skillEnergy, net.neoforged.neoforge.items.IItemHandler dropInventory, double[] dropChances
    ) {
        super(ModMenuTypes.ENEMY_CORE_MENU.get(), id);
        this.blockPosition = blockPosition;
        this.enemyPattern = enemyPattern;
        this.allyPattern = allyPattern;
        this.orbitRadius = orbitRadius;
        this.normalSpeed = normalSpeed;
        // Preserve both speed settings in the opening snapshot.
        this.maxSpeed = maxSpeed;
        // The opening payload and server menu share the same acceleration snapshot.
        this.maxAcceleration = maxAcceleration;
        this.maxEnemyThrusters = maxEnemyThrusters;
        this.boundEnemyThrusters = boundEnemyThrusters;
        this.largeShipMode = largeShipMode;
        // Snapshot configuration and energy separately so reopening never refills the runtime pool.
        this.aiSettings = aiSettings;
        this.skillEnergy = skillEnergy;
        this.dropChances = dropChances.clone();
        // Page state gates slots on both sides; items use normal menu packets, not client settings NBT.
        for (int i = 0; i < EnemyCoreDrops.ROWS; i++) {
            addSlot(new net.neoforged.neoforge.items.SlotItemHandler(dropInventory, i, 36, 58 + i * 18) {
                @Override public boolean isActive() { return dropsVisible; }
                @Override public boolean mayPlace(ItemStack stack) { return dropsVisible && super.mayPlace(stack); }
                @Override public boolean mayPickup(Player player) { return dropsVisible && super.mayPickup(player); }
            });
        }
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            addSlot(new net.minecraft.world.inventory.Slot(inventory, 9 + row * 9 + col, 44 + col * 18, 238 + row * 18));
        for (int col = 0; col < 9; col++)
            addSlot(new net.minecraft.world.inventory.Slot(inventory, col, 44 + col * 18, 296));
    }

    public BlockPos getBlockPosition() {
        return blockPosition;
    }

    public String getEnemyPattern() {
        return enemyPattern;
    }

    public String getAllyPattern() {
        return allyPattern;
    }

    public double getOrbitRadius() {
        return orbitRadius;
    }

    public double getNormalSpeed() {
        return normalSpeed;
    }

    public double getMaxAcceleration() {
        return maxAcceleration;
    }

    public int getMaxEnemyThrusters() { return maxEnemyThrusters; }
    public int getBoundEnemyThrusters() { return boundEnemyThrusters; }
    public boolean isLargeShipMode() { return largeShipMode; }

    public double getMaxSpeed() {
        return maxSpeed;
    }

    public EnemyAiSettings getAiSettings() { return aiSettings; }

    public double getSkillEnergy() { return skillEnergy; }

    @Override
    public boolean stillValid(Player player) {
        if (!(player.level().getBlockEntity(blockPosition) instanceof EnemyCoreBlockEntity)) {
            return false;
        }
        SubLevel subLevel = ServerShipUtils.getSubLevelAtBlockPos(player.level(), blockPosition);
        // Function: menu reach checks use world space because Sable block positions remain in plot space.
        return player.position().distanceToSqr(ServerShipUtils.getBlockCenterWorld(subLevel, blockPosition)) <= 64.0D;
    }

    @Override
    public boolean clickMenuButton(Player player, int page) {
        if (page < 0 || page > 3 || !stillValid(player)) return false;
        dropsVisible = page == 3;
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (!dropsVisible || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack moving = slot.getItem(), original = moving.copy();
        if (index < EnemyCoreDrops.ROWS) {
            if (!moveItemStackTo(moving, EnemyCoreDrops.ROWS, slots.size(), true)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(moving, 0, EnemyCoreDrops.ROWS, false)) return ItemStack.EMPTY;
        if (moving.getCount() == original.getCount()) return ItemStack.EMPTY;
        if (moving.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, moving);
        return original;
    }
}
