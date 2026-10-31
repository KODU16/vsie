package com.kodu16.vsie.content.aeroie_custom.crafting;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.BlockHitResult;

/** Public survival station; opening it never grants access to operator authoring tools. */
public final class CustomCraftingBenchBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<CustomCraftingBenchBlock> CODEC = simpleCodec(CustomCraftingBenchBlock::new);
    public CustomCraftingBenchBlock(Properties properties) {
        super(properties); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }
    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                        Player player, InteractionHand hand, BlockHitResult hit) {
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server) {
            var definitions = CustomCraftingCatalog.get(server.serverLevel()).entries();
            server.openMenu(new SimpleMenuProvider((id, inventory, user) -> new CustomCraftingMenu(id, inventory, pos, definitions),
                    Component.translatable("block.vsie.aeroie_custom_crafting_bench")), buffer -> buffer.writeBlockPos(pos));
            if (server.containerMenu instanceof CustomCraftingMenu menu) menu.sendCatalog(server);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
