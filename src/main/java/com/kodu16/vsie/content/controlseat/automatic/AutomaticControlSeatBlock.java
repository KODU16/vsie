package com.kodu16.vsie.content.controlseat.automatic;

import com.kodu16.vsie.content.misc.enemy_core.EnemyCoreBlock;
import com.kodu16.vsie.registries.vsieBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Iron-textured controller opens settings only and never creates a passenger mount. */
public class AutomaticControlSeatBlock extends EnemyCoreBlock {
    public AutomaticControlSeatBlock(Properties properties) { super(properties); }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return simpleCodec(AutomaticControlSeatBlock::new);
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) {
        return new AutomaticControlSeatBlockEntity(vsieBlockEntities.AUTOMATIC_CONTROL_SEAT.get(),pos,state);
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> type) {
        return level.isClientSide || type != vsieBlockEntities.AUTOMATIC_CONTROL_SEAT.get() ? null
                : (world,pos,block,entity) -> ((AutomaticControlSeatBlockEntity)entity).serverTick();
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,
                                                         Player player,BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof AutomaticControlSeatBlockEntity seat)
            server.openMenu(seat,buffer -> {buffer.writeBlockPos(pos);buffer.writeNbt(seat.settings());});
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

