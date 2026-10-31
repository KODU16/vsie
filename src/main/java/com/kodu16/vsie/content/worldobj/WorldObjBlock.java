package com.kodu16.vsie.content.worldobj;

import com.kodu16.vsie.registries.vsieBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Non-functional, non-colliding anchor; breaking it permanently removes all owned assets. */
public final class WorldObjBlock extends BaseEntityBlock {
    public static final MapCodec<WorldObjBlock> CODEC = simpleCodec(WorldObjBlock::new);
    public WorldObjBlock(Properties properties) { super(properties); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.ENTITYBLOCK_ANIMATED; }
    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WorldObjBlockEntity(vsieBlockEntities.WORLD_OBJ_BLOCK_ENTITY.get(), pos, state);
    }
    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        // Movement is not destruction: keep save-owned assets while a ship/piston relocates the anchor.
        if (!state.is(replacement.getBlock()) && !moving && level instanceof ServerLevel server
                && level.getBlockEntity(pos) instanceof WorldObjBlockEntity block)
            WorldObjService.destroy(server, block);
        super.onRemove(state, level, pos, replacement, moving);
    }
}
