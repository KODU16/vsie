package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.CbcCachedContext;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;

/** Entity impacts also retain native damage, drops and explosion access to the affected terrain. */
@Mixin(value=AbstractCannonProjectile.class,remap=false)
public abstract class CbcNativeEntityImpactMixin {
    @Inject(method="onHitEntity",at=@At("HEAD"))
    private void aeroie$nativeEntityImpact(Entity target,ProjectileContext context,CallbackInfoReturnable<Boolean> result) {
        CbcCachedContext.beginImpact();
    }
}
