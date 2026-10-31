package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.ControllerSubLevelPolicy;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.sublevel.render.fancy.FancySubLevelOcclusionData;
import dev.ryanhcode.sable.sublevel.render.fancy.FancySubLevelRenderData;
import foundry.veil.api.client.render.CullFrustum;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Fancy's CPU frustum includes the view-distance far plane, before any GPU draw happens. */
@Mixin(value = FancySubLevelOcclusionData.class, remap = false)
public abstract class SableControllerCullMixin {
    @Shadow @Final private FancySubLevelRenderData data;

    @WrapOperation(method = "update", at = @At(value = "INVOKE",
            target = "Lfoundry/veil/api/client/render/CullFrustum;testSphere(Lorg/joml/Vector3dc;F)Z"))
    private boolean vsie$keepControllerSections(CullFrustum frustum, Vector3dc center, float radius,
                                                Operation<Boolean> original) {
        return ControllerSubLevelPolicy.hasController(data.getSubLevel()) || original.call(frustum, center, radius);
    }
}
