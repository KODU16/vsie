package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.client.AeroIEEffectVisibility;
import com.kodu16.vsie.foundation.client.PhotonTrailMath;
import com.kodu16.vsie.foundation.client.ProjectileEffectExecutor;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailConfig;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.ElasticArray;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fixed-history/render-head adaptation of Photon 2.1.4 AraTrailParticle (Low-Drag-MC/Photon). */
@Mixin(value = AraTrailParticle.class, remap = false)
public abstract class PhotonAraTrailMixin {
    @Shadow @Final public IParticleEmitter emitter;
    @Shadow @Final public AraTrailConfig config;
    @Shadow @Final private ElasticArray<AraTrailParticle.Point> points;
    @Shadow protected boolean isRemoved;
    @Shadow private Vector3f nextV;
    @Shadow private Vector3f prevV;
    @Shadow public abstract Vector3f getWorldRight();
    @Shadow public abstract Vector3f getWorldPosition();
    @Shadow public abstract void setPrevPosition(Vector3f position);
    @Shadow private void updateDynamicData(float partial) { throw new AssertionError(); }
    @Shadow private void updateVelocity(float time) { throw new AssertionError(); }
    @Shadow private void emissionStep(float time) { throw new AssertionError(); }
    @Shadow private void snapLastPointToTransform() { throw new AssertionError(); }
    @Shadow private void updatePointsLifecycle(float time) { throw new AssertionError(); }
    @Unique private boolean aeroie$temporaryHead;
    @Unique private boolean aeroie$sampleReady;

    @Inject(method = "setup", at = @At("RETURN"))
    private void aeroie$keepSpawnSample(CallbackInfo ci) {
        if (!(emitter instanceof AraTrailEmitter)
                || !(emitter.getEffectExecutor() instanceof ProjectileEffectExecutor executor)
                || executor.hasStartDelay() || !config.emit) return;
        // Seed only standalone projectile trails; particle-attached suppliers are installed after construction.
        updateDynamicData(0);
        setPrevPosition(getWorldPosition());
        aeroie$sampleReady = true;
        if (points.isEmpty()) {
            AraTrailParticle particle = (AraTrailParticle) (Object) this;
            particle.emitPoint(particle.getWorldToTrail().transformPosition(getWorldPosition()));
        }
    }

    @Unique private boolean aeroie$owned() {
        return AeroIEEffectVisibility.alwaysVisible(emitter.getEffectExecutor());
    }

    @Inject(method = "updateTick", at = @At("HEAD"))
    private void aeroie$sampleCompletedTick(CallbackInfo ci) {
        if (!aeroie$owned()) return;
        updateDynamicData(0);
        if (!isRemoved) {
            // The upstream non-warmup constructor leaves prevPosition at world origin; do not treat spawn as motion.
            if (!aeroie$sampleReady) {
                setPrevPosition(getWorldPosition());
                aeroie$sampleReady = true;
            }
            updateVelocity(PhotonTrailMath.FIXED_STEP_SECONDS);
        }
    }

    @Inject(method = "updateTick", at = @At("RETURN"))
    private void aeroie$advanceHistoryOnce(CallbackInfo ci) {
        if (!aeroie$owned()) return;
        if (!isRemoved) {
            emissionStep(PhotonTrailMath.FIXED_STEP_SECONDS);
            // emissionStep already places new points. Moving an old sample prevents distance from accumulating.
        }
        updatePointsLifecycle(PhotonTrailMath.FIXED_STEP_SECONDS);
        aeroie$limitHeavyTripleWake();
    }

    /** This authored heavy-turret FX retains two seconds but never spans over 800 world blocks. */
    @Unique private void aeroie$limitHeavyTripleWake() {
        if (!(emitter instanceof AraTrailEmitter trail)
                || !trail.getName().startsWith("xir_heavy_triple_wake_800_2s_")) return;
        double length = 0;
        for (int i = points.size()-1; i > 0; i--) {
            var head = points.get(i);
            var tail = points.get(i-1);
            double segment = head.position.distance(tail.position);
            if (length + segment > 800) {
                float fraction = segment > 1E-8 ? (float)((800-length)/segment) : 0;
                // Clip the oldest retained endpoint, preserving a continuous final segment.
                var oldPosition = new Vector3f(tail.position);
                tail.position.set(head.position).lerp(oldPosition,fraction);
                if (i > 1) points.removeRange(0,i-1);
                return;
            }
            length += segment;
        }
    }

    @ModifyArg(method = "updatePhysics", at = @At(value = "INVOKE",
            target = "Lcom/lowdragmc/photon/client/gameobject/particle/aratrail/AraTrailParticle;physicsStep(F)V"), index = 0)
    private float aeroie$fixedPhysicsStep(float original) {
        // Keep physics in the same 20 Hz time units as emission and tail lifetime.
        return aeroie$owned() ? PhotonTrailMath.FIXED_STEP_SECONDS : original;
    }

    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lcom/lowdragmc/photon/client/gameobject/particle/aratrail/AraTrailParticle;getDeltaTime()F"))
    private float aeroie$renderWithoutAdvancingHistory(AraTrailParticle particle) {
        // Repeated render passes must not spawn/age points again; foreign effects retain Photon behaviour.
        return aeroie$owned() ? 0 : emitter.getDeltaTime()/20;
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lcom/lowdragmc/photon/client/gameobject/particle/aratrail/AraTrailParticle;clearMeshData()V"))
    private void aeroie$appendFrameHead(VertexConsumer buffer, Camera camera, float partial, CallbackInfo ci) {
        if (!aeroie$owned() || isRemoved || !config.emit || points.isEmpty()) return;
        // Only this temporary copy follows the frame. Committed tick samples stay immutable during rendering.
        points.add(points.getLast().copy());
        aeroie$temporaryHead = true;
        snapLastPointToTransform();
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void aeroie$removeFrameHead(VertexConsumer buffer, Camera camera, float partial, CallbackInfo ci) {
        if (aeroie$temporaryHead) {
            points.removeAt(points.size()-1);
            aeroie$temporaryHead = false;
        }
    }

    @Redirect(method = "updateSegmentMesh", at = @At(value = "INVOKE",
            target = "Lorg/joml/Vector3f;normalize()Lorg/joml/Vector3f;"))
    private Vector3f aeroie$finiteEndpointFrame(Vector3f vector) {
        if (!aeroie$owned()) return vector.normalize();
        // Endpoint next/previous vectors are zero by construction; use the neighboring direction instead.
        Vector3f fallback = vector == nextV ? prevV : vector == prevV ? nextV : getWorldRight();
        return PhotonTrailMath.normalize(vector,fallback);
    }

    @Redirect(method = "getRenderablePoints", at = @At(value = "INVOKE",
            target = "Lcom/lowdragmc/photon/client/gameobject/particle/aratrail/AraTrailParticle$Point;catmullRom(FFFFF)F"))
    private float aeroie$boundedSpline(float a, float b, float c, float d, float t) {
        return aeroie$owned() ? PhotonTrailMath.interpolate(a,b,c,d,t) : AraTrailParticle.Point.catmullRom(a,b,c,d,t);
    }
}
