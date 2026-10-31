package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.TerrainCollisionCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Catches pistons, fluids and commands as well as ordinary player block changes. */
@Mixin(value = LevelChunk.class, remap = false)
public abstract class CollisionCacheBlockChangeMixin {
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void aeroie$collisionChanged(BlockPos pos, BlockState state, boolean moving, CallbackInfoReturnable<BlockState> result) {
        LevelChunk chunk = (LevelChunk) (Object) this;
        if (result.getReturnValue() != null && chunk.getLevel() instanceof ServerLevel level) TerrainCollisionCache.changed(level, pos);
    }
}
