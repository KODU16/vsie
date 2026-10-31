package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.client.AeroIEEffectVisibility;
import com.kodu16.vsie.foundation.client.PhotonTrailMath;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** View-aligned or duplicate Trail vertices must not produce NaN strip normals. */
@Mixin(value = TrailParticle.TailArray.class, remap = false)
public abstract class PhotonTrailNormalMixin {
    @Unique private TrailParticle aeroie$owner;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void aeroie$captureOwner(TrailParticle owner, CallbackInfo ci) {
        // Capture the verified constructor argument rather than shadowing a compiler-synthetic outer field.
        aeroie$owner = owner;
    }

    @Redirect(method = "renderInternal", at = @At(value = "INVOKE", target = "Lorg/joml/Vector3f;normalize()Lorg/joml/Vector3f;"))
    private Vector3f aeroie$finiteNormal(Vector3f vector) {
        if (aeroie$owner == null || !AeroIEEffectVisibility.alwaysVisible(aeroie$owner.getEmitter().getEffectExecutor())) return vector.normalize();
        return PhotonTrailMath.normalize(vector,aeroie$owner.getEmitter().transform().right());
    }
}
