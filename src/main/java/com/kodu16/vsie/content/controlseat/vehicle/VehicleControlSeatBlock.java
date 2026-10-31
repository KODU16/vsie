package com.kodu16.vsie.content.controlseat.vehicle;

import com.kodu16.vsie.content.controlseat.block.ControlSeatBlock;
import com.kodu16.vsie.registries.vsieBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Reuse all seat interactions; only the registered controller type differs. */
public class VehicleControlSeatBlock extends ControlSeatBlock {
    public static final MapCodec<VehicleControlSeatBlock> CODEC = simpleCodec(VehicleControlSeatBlock::new);
    public VehicleControlSeatBlock(Properties properties) { super(properties); }
    @Override public MapCodec<VehicleControlSeatBlock> codec() { return CODEC; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new VehicleControlSeatBlockEntity(vsieBlockEntities.VEHICLE_CONTROL_SEAT_BLOCK_ENTITY.get(), pos, state);
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (type != vsieBlockEntities.VEHICLE_CONTROL_SEAT_BLOCK_ENTITY.get()) return null;
        return (world, pos, blockState, be) -> {
            if (be instanceof VehicleControlSeatBlockEntity seat) {
                if (world.isClientSide) seat.clientTick();
                else seat.tick();
            }
        };
    }
}
