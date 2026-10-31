package com.kodu16.vsie.content.misc.enemy_cannon;

import com.kodu16.vsie.registries.vsieBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

public class EnemyCannonBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final MapCodec<EnemyCannonBlock> CODEC = simpleCodec(EnemyCannonBlock::new);

    public EnemyCannonBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        if (vsieBlockEntities.ENEMY_CANNON_BLOCK_ENTITY == null) {
            return null;
        }
        // Function: the optional block entity exists only when Create Big Cannons is present.
        return new EnemyCannonBlockEntity(vsieBlockEntities.ENEMY_CANNON_BLOCK_ENTITY.get(), pos, state);
    }

    @Override
    protected ItemInteractionResult useItemOn(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit
    ) {
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hit
    ) {
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof EnemyCannonBlockEntity cannon) {
            // Function: send editable numeric settings with the menu-opening snapshot.
            serverPlayer.openMenu(cannon, buffer -> {
                buffer.writeBlockPos(pos);
                buffer.writeVarInt(cannon.getChargeCount());
                buffer.writeVarInt(cannon.getCooldownTicks());
                // Include per-weapon ballistics in the opening snapshot.
                buffer.writeDouble(cannon.getProjectileSpeed());
                buffer.writeVarInt(cannon.getProjectileLifetimeTicks());
            });
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
