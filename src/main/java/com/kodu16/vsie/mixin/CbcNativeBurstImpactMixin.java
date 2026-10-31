package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.CbcCachedContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.ritchiesprojectilelib.projectile_burst.ProjectileBurst;

/** RPL runs CBC fragment hit callbacks too; the context keeps unrelated RPL entities unchanged. */
@Mixin(value=ProjectileBurst.class,remap=false)
public abstract class CbcNativeBurstImpactMixin {
    @Inject(method="onSubProjectileHit",at=@At("HEAD"))
    private void aeroie$nativeFragmentImpact(CallbackInfo ci) { CbcCachedContext.beginImpact(); }
}
