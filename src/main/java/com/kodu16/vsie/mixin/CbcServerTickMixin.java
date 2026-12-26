package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.CbcCachedContext;
import com.kodu16.vsie.foundation.projectile.CbcCachedEntity;
import com.kodu16.vsie.foundation.projectile.TerrainCollisionCache;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTickList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import java.util.function.Consumer;

/** Keep the original server entity loop, tick-rate checks and events; scope only CBC's candidate callback. */
@Mixin(value=ServerLevel.class,remap=false)
public abstract class CbcServerTickMixin {
    @WrapOperation(method="tick",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/entity/EntityTickList;forEach(Ljava/util/function/Consumer;)V"))
    private void aeroie$cbcFlightScope(EntityTickList list,Consumer<Entity> consumer,Operation<Void> original) {
        original.call(list,(Consumer<Entity>)entity -> {
            // Run the common shield gate for every entity before vanilla/mod tick callbacks or CBC cache work.
            if (com.kodu16.vsie.content.shield.ShieldPreflight.stopBeforeSweep(entity,entity.getDeltaMovement())) return;
            if (!(entity instanceof CbcCachedEntity cached) || entity.isRemoved()) { consumer.accept(entity); return; }
            try (var ignored=CbcCachedContext.enter((ServerLevel)(Object)this)) {
                try { cached.aeroie$prepareCachedFlight(); }
                catch (TerrainCollisionCache.PendingRead pending) { return; } // Retry before any native tick side effects.
                consumer.accept(entity);
            }
        });
    }
    @WrapOperation(method="*",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/DistanceManager;inEntityTickingRange(J)Z"))
    private boolean aeroie$cbcNeedsNoTerrainTicket(DistanceManager manager,long chunk,Operation<Boolean> original) {
        return CbcCachedContext.active() || original.call(manager,chunk);
    }
}
