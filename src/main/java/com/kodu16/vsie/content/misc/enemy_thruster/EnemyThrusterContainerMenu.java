package com.kodu16.vsie.content.misc.enemy_thruster;

import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.registries.ModMenuTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/** Settings-only menu; reach checks use the moving sublevel's world position. */
public class EnemyThrusterContainerMenu extends AbstractContainerMenu {
    private final BlockPos position;
    private final double maxTrailLength;
    private final double retentionSeconds;
    public EnemyThrusterContainerMenu(int id, Inventory inventory, BlockPos pos, double length) {
        this(id, inventory, pos, length, 6);
    }
    public EnemyThrusterContainerMenu(int id, Inventory inventory, BlockPos pos, double length, double retention) {
        super(ModMenuTypes.ENEMY_THRUSTER_MENU.get(), id);
        position = pos;
        maxTrailLength = length;
        retentionSeconds = retention;
    }
    public BlockPos getBlockPosition() { return position; }
    public double getMaxTrailLength() { return maxTrailLength; }
    public double getTrailRetentionSeconds() { return retentionSeconds; }
    @Override public boolean stillValid(Player player) {
        return player.level().getBlockEntity(position) instanceof EnemyThrusterBlockEntity
                && player.position().distanceToSqr(ServerShipUtils.getBlockCenterWorld(
                    ServerShipUtils.getSubLevelAtBlockPos(player.level(), position), position)) <= 64;
    }
    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
