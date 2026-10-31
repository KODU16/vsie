package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.ProjectileWorldQueryGuard;
import com.kodu16.vsie.foundation.projectile.CbcCachedContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The guard is scoped to AeroIE projectile ticks; normal world reads remain unchanged. */
@Mixin(value = Level.class, remap = false)
public abstract class ProjectileWorldQueryMixin {
    private boolean aeroie$absent(BlockPos pos) {
        // Ordinary world reads retain the original single guard check.
        if (!ProjectileWorldQueryGuard.active() || !((Object)this instanceof ServerLevel level)) return false;
        if (CbcCachedContext.active()) return CbcCachedContext.nonLoadingRead(level,pos);
        return level.getChunkSource().getChunkNow(pos.getX() >> 4,pos.getZ() >> 4) == null;
    }

    @Inject(method = "getBlockState", at = @At("HEAD"), cancellable = true)
    private void aeroie$nonLoadingBlock(BlockPos pos, CallbackInfoReturnable<BlockState> result) {
        if (aeroie$absent(pos)) result.setReturnValue(Blocks.AIR.defaultBlockState());
    }

    @Inject(method = "getFluidState", at = @At("HEAD"), cancellable = true)
    private void aeroie$nonLoadingFluid(BlockPos pos, CallbackInfoReturnable<FluidState> result) {
        if (aeroie$absent(pos)) result.setReturnValue(Fluids.EMPTY.defaultFluidState());
    }
}
