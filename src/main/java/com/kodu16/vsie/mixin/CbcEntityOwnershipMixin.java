package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.CbcCachedEntity;
import com.kodu16.vsie.foundation.ServerPerformanceDiagnostics;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Use vanilla's always-ticking entity lifecycle without keeping any terrain chunk resident. */
@Mixin(value=Entity.class,remap=false)
public abstract class CbcEntityOwnershipMixin {
    @WrapOperation(method="setPosRaw", at=@At(value="INVOKE",
            target="Lnet/minecraft/world/level/Level;getChunk(II)Lnet/minecraft/world/level/chunk/LevelChunk;"))
    private LevelChunk aeroie$moveWithoutLoadingTerrain(Level level, int x, int z, Operation<LevelChunk> original) {
        if ((Object)this instanceof CbcCachedEntity && level instanceof ServerLevel serverLevel) {
            // Vanilla discards this final getChunk result; retain all earlier position/section callbacks.
            // Flight reads must not synchronously generate terrain. Exact cached-impact loading is separate.
            LevelChunk chunk = serverLevel.getChunkSource().getChunkNow(x, z);
            if (chunk == null) ServerPerformanceDiagnostics.noteCbcMovementMiss();
            return chunk;
        }
        return original.call(level, x, z);
    }

    @Inject(method="isAlwaysTicking",at=@At("HEAD"),cancellable=true)
    private void aeroie$cbcStaysActive(CallbackInfoReturnable<Boolean> result) {
        // Both persistent server sections and transient client sections otherwise stop ticking empty-space shots.
        if ((Object)this instanceof CbcCachedEntity) result.setReturnValue(true);
    }
    @Inject(method="shouldBeSaved",at=@At("HEAD"),cancellable=true)
    private void aeroie$cbcUsesIndependentSave(CallbackInfoReturnable<Boolean> result) {
        // CbcFlightSavedData owns persistence; chunk entity unload/save must not duplicate or suspend flight.
        if ((Object)this instanceof CbcCachedEntity && !((Entity)(Object)this).level().isClientSide) result.setReturnValue(false);
    }
}
