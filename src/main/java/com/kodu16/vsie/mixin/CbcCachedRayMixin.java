package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.CbcCachedTerrain;
import com.kodu16.vsie.foundation.projectile.CbcCachedContext;
import net.minecraft.world.level.Level;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;

/** Wrap the final Sable-aware ray so native CBC and addon fuze rays use the same terrain policy. */
@Mixin(value=Level.class, remap=false)
public abstract class CbcCachedRayMixin implements BlockGetter {
    @Override public BlockHitResult clip(ClipContext context) {
        if (!CbcCachedContext.active()) return BlockGetter.super.clip(context);
        // Invoke the existing Sable-overwritten default method; do not duplicate its ship projection math.
        Operation<BlockHitResult> nativeRay=args -> BlockGetter.super.clip((ClipContext)args[0]);
        return CbcCachedTerrain.clip((BlockGetter)this,context,nativeRay);
    }
}
