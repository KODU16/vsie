package com.kodu16.vsie.mixin;

import com.kodu16.vsie.content.worldobj.WorldObjBlock;
import com.kodu16.vsie.content.worldobj.WorldObjCreationPolicy;
import dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sable deletes zero-mass split ships; a minimal anchor mass preserves their OBJ and block entity. */
@Mixin(value = PhysicsBlockPropertyHelper.class, remap = false)
public abstract class SableWorldObjMassMixin {
    @Inject(method = "getMass", at = @At("HEAD"), cancellable = true)
    private static void vsie$anchorMass(BlockGetter level, BlockPos pos, BlockState state,
                                       CallbackInfoReturnable<Double> cir) {
        if (state.getBlock() instanceof WorldObjBlock) cir.setReturnValue(WorldObjCreationPolicy.ANCHOR_MASS);
    }
}
