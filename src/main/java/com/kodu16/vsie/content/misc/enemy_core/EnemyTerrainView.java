package com.kodu16.vsie.content.misc.enemy_core;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/** Vanilla terrain-only collision traversal; ships and entities already have their own swept boxes. */
record EnemyTerrainView(ServerLevel level) implements CollisionGetter {
    @Override public @Nullable BlockGetter getChunkForCollisions(int x, int z) {
        // Never generate or synchronously load neighboring chunks during an AI tick.
        return level.getChunkSource().getChunkNow(x, z);
    }
    @Override public BlockState getBlockState(BlockPos pos) {
        BlockGetter chunk = getChunkForCollisions(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? Blocks.AIR.defaultBlockState() : chunk.getBlockState(pos);
    }
    @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    @Override public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? null : chunk.getBlockEntities().get(pos);
    }
    @Override public WorldBorder getWorldBorder() { return level.getWorldBorder(); }
    @Override public List<VoxelShape> getEntityCollisions(@Nullable Entity entity, AABB box) { return List.of(); }
    @Override public int getHeight() { return level.getHeight(); }
    @Override public int getMinBuildHeight() { return level.getMinBuildHeight(); }
}
