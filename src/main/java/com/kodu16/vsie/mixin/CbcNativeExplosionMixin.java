package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.CbcCachedContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.CreateBigCannons;

/** Once a native fuze/explosion actually triggers, CBC may load the terrain needed for its original settlement. */
@Mixin(value=CreateBigCannons.class,remap=false)
public abstract class CbcNativeExplosionMixin {
    @Inject(method="handleCustomExplosion",at=@At("HEAD"))
    private static void aeroie$allowNativeExplosion(Level level,Explosion explosion,CallbackInfo ci) {
        CbcCachedContext.beginImpact();
    }
}
