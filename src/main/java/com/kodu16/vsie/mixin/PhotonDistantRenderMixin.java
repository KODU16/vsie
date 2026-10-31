package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.client.AeroIEEffectRenderPolicy;
import com.kodu16.vsie.foundation.client.AeroIEEffectVisibility;
import com.kodu16.vsie.foundation.client.AeroIEPhotonRenderState;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import java.util.Collection;

/** Remove view-distance fog and far clipping only while drawing an AeroIE Photon particle batch. */
@Mixin(value = PhotonFXRenderPass.class, remap = false)
public abstract class PhotonDistantRenderMixin {
    @WrapMethod(method = "drawParticles")
    private void aeroie$drawWithoutViewDistance(RenderPassPipeline pipeline, Collection<IParticle> particles,
                                               Camera camera, float partial,
                                               Operation<Void> original) {
        // The public entry also covers ParticleConfig's GPU-instanced override of drawParticlesInternal.
        AeroIEEffectRenderPolicy.renderBatches(particles, AeroIEEffectVisibility::isOwnedParticle,
                (batch, unlimited) -> {
                    Runnable draw = () -> original.call(pipeline, batch, camera, partial);
                    if (unlimited) AeroIEEffectRenderPolicy.renderUnlimited(AeroIEPhotonRenderState.INSTANCE, draw);
                    else draw.run();
                });
    }
}
