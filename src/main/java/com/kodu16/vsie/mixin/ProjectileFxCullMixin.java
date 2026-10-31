package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.client.AeroIEEffectVisibility;
import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** AeroIE FX must never be rejected by a fixed emitter-local cull box. */
@Mixin(value = Emitter.class, remap = false)
public abstract class ProjectileFxCullMixin {
    @Inject(method = "getRenderBoundingBox", at = @At("HEAD"), cancellable = true)
    private void aeroie$keepAeroIEEffects(float partialTick, CallbackInfoReturnable<AABB> cir) {
        Emitter emitter = (Emitter) (Object) this;
        if (AeroIEEffectVisibility.alwaysVisible(emitter.getEffectExecutor())) {
            // No speed, distance or FX-type threshold; retain material depth testing and authored lifetime.
            cir.setReturnValue(AABB.INFINITE);
        }
    }
}
