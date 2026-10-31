package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.CbcCachedContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Native time/proximity fuzes must not stop solely because flight has no terrain ticket. */
@Mixin(value=Level.class,remap=false)
public abstract class CbcFuzeChunkGateMixin implements LevelReader {
    @Inject(method="explode",at=@At("HEAD"))
    private void aeroie$allowNativeVanillaExplosion(CallbackInfoReturnable<net.minecraft.world.level.Explosion> result) {
        // Addon fuzes may use vanilla explosions instead of CBC's custom helper.
        CbcCachedContext.beginImpact();
    }

    @Override public boolean hasChunkAt(BlockPos pos) {
        // Availability permits native fuze timing; only cached contact/explosion grants actual terrain access.
        return CbcCachedContext.active() || LevelReader.super.hasChunkAt(pos);
    }
}
