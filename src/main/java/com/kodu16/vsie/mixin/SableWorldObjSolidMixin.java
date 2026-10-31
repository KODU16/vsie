package com.kodu16.vsie.mixin;

import com.kodu16.vsie.content.worldobj.WorldObjBlock;
import dev.ryanhcode.sable.physics.chunk.VoxelNeighborhoodState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Count decorative anchors for Sable mass tracking without changing their empty collision shapes. */
@Mixin(value = VoxelNeighborhoodState.class, remap = false)
public abstract class SableWorldObjSolidMixin {
    @Inject(method = "isSolid", at = @At("HEAD"), cancellable = true)
    private static void vsie$retainDecoration(BlockGetter level, BlockPos pos, BlockState state,
                                              CallbackInfoReturnable<Boolean> cir) {
        if (state.getBlock() instanceof WorldObjBlock) cir.setReturnValue(true);
    }
}
