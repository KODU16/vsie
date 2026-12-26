package com.kodu16.vsie.content.controlseat.automatic;

import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.registries.ModMenuTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/** An opening snapshot keeps settings usable before the client receives the block entity. */
public class AutomaticControlSeatMenu extends AbstractContainerMenu {
    public final BlockPos pos;
    public final CompoundTag settings;
    public AutomaticControlSeatMenu(int id,Inventory inventory,BlockPos pos,CompoundTag settings) {
        super(ModMenuTypes.AUTOMATIC_CONTROL_SEAT_MENU.get(),id);
        this.pos=pos;
        this.settings=settings == null ? new CompoundTag() : settings.copy();
    }
    @Override public boolean stillValid(Player player) {
        if (!player.level().isLoaded(pos)
                || !(player.level().getBlockEntity(pos) instanceof AutomaticControlSeatBlockEntity)) return false;
        var own=ServerShipUtils.getSubLevelAtBlockPos(player.level(),pos);
        return ServerShipUtils.entityWorldPosition(player).distanceToSqr(
                ServerShipUtils.getBlockCenterWorld(own,pos)) <= 64;
    }
    @Override public ItemStack quickMoveStack(Player player,int slot) { return ItemStack.EMPTY; }
}

