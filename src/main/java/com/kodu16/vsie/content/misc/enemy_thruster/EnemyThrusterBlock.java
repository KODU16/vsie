package com.kodu16.vsie.content.misc.enemy_thruster;

import com.kodu16.vsie.registries.vsieBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.BlockHitResult;

/** A vanilla Java-edition block model; FACING is thrust direction, opposite the square exhaust. */
public class EnemyThrusterBlock extends DirectionalBlock implements EntityBlock {
    public static final MapCodec<EnemyThrusterBlock> CODEC = simpleCodec(EnemyThrusterBlock::new);
    public EnemyThrusterBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }
    @Override protected MapCodec<? extends DirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getNearestLookingDirection());
    }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new EnemyThrusterBlockEntity(vsieBlockEntities.ENEMY_THRUSTER_BLOCK_ENTITY.get(), pos, state);
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        // Enemy thrusters only provide core authority and visuals, never a second physical impulse.
        return type == vsieBlockEntities.ENEMY_THRUSTER_BLOCK_ENTITY.get()
                ? (world, pos, blockState, entity) -> ((EnemyThrusterBlockEntity) entity).tick() : null;
    }
    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                        Player player, InteractionHand hand, BlockHitResult hit) {
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof EnemyThrusterBlockEntity thruster) {
            serverPlayer.openMenu(thruster, buffer -> {
                buffer.writeBlockPos(pos);
                buffer.writeDouble(thruster.getMaxTrailLength());
                buffer.writeDouble(thruster.getTrailRetentionSeconds());
            });
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
