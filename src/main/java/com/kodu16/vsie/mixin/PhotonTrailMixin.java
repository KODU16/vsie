package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.client.AeroIEEffectVisibility;
import com.kodu16.vsie.foundation.client.PhotonTrailMath;
import com.kodu16.vsie.foundation.client.ProjectileEffectExecutor;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Bounded, endpoint-safe adaptation of Photon 2.1.4 TrailParticle.generateSmoothPath (Low-Drag-MC/Photon). */
@Mixin(value = TrailParticle.class, remap = false)
public abstract class PhotonTrailMixin {
    @Shadow protected IParticleEmitter emitter;
    @Shadow protected TrailParticle.TailArray rawTails;
    @Shadow protected TrailParticle.TailArray tails;
    @Shadow protected void updateRawTailsProperties() { throw new AssertionError(); }

    @Inject(method = "setup", at = @At("RETURN"))
    private void aeroie$keepSpawnSample(CallbackInfo ci) {
        TrailParticle particle = (TrailParticle) (Object) this;
        if (!(emitter instanceof TrailEmitter)
                || !(emitter.getEffectExecutor() instanceof ProjectileEffectExecutor executor)
                || executor.hasStartDelay() || particle.getDelay() > 0) return;
        // Photon clears its setup sample. Keep an unaged spawn point before the entity can move a whole tick.
        rawTails.add(new TrailParticle.Tail(new Vector3f(particle.getHeadPosition()),
                particle.getLifetimeSupplier().get(), new Vector4f(1), 0.2F));
        updateRawTailsProperties();
        tails = rawTails;
    }

    @Inject(method = "generateSmoothPath", at = @At("HEAD"), cancellable = true)
    private void aeroie$boundedSpline(TrailParticle.TailArray vertices, TrailParticle.TailArray previous,
                                     float distance, CallbackInfoReturnable<TrailParticle.TailArray> cir) {
        if (!AeroIEEffectVisibility.alwaysVisible(emitter.getEffectExecutor())) return;
        int count = vertices.size();
        if (count <= 2) {
            cir.setReturnValue(vertices);
            return;
        }
        TrailParticle particle = (TrailParticle) (Object) this;
        TrailParticle.TailArray result = particle.new TailArray();
        // Keep every original vertex; distribute a fixed additional-vertex budget among its segments.
        int budget = count < 2 ? 1 : Math.max(1, 1024 / (count-1));
        for (int i = 0; i < count; i++) {
            Vector3f a = vertices.getPosition(i);
            result.add(new TrailParticle.Tail(a,vertices.getLifeTime(i),vertices.getColor(i),vertices.getWidth(i)));
            if (i+1 == count) continue;
            Vector3f b = vertices.getPosition(i+1);
            Vector3f before = vertices.getPosition(Math.max(0,i-1));
            Vector3f after = vertices.getPosition(Math.min(count-1,i+2));
            int steps = PhotonTrailMath.straight(before,a,b,after) ? 1
                    : Math.min(budget,PhotonTrailMath.subdivisions(a.distance(b),distance));
            for (int j = 1; j < steps; j++) {
                float t = (float)j/steps;
                Vector3f point = new Vector3f(
                        PhotonTrailMath.interpolate(before.x,a.x,b.x,after.x,t),
                        PhotonTrailMath.interpolate(before.y,a.y,b.y,after.y,t),
                        PhotonTrailMath.interpolate(before.z,a.z,b.z,after.z,t));
                result.add(new TrailParticle.Tail(point,
                        vertices.getLifeTime(i)*(1-t)+vertices.getLifeTime(i+1)*t,
                        new Vector4f(vertices.getColor(i)).lerp(vertices.getColor(i+1),t),
                        vertices.getWidth(i)*(1-t)+vertices.getWidth(i+1)*t));
            }
        }
        cir.setReturnValue(result);
    }
}
