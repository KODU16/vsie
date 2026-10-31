package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.CachedFlightProjectile;
import com.kodu16.vsie.foundation.projectile.ProjectileFlightManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** External launchers receive success without registering a native AeroIE projectile entity. */
@Mixin(value = ServerLevel.class, remap = false)
public abstract class ManagedProjectileSpawnMixin {
    @Inject(method = "addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z", at = @At("HEAD"), cancellable = true)
    private void aeroie$managedSpawn(Entity entity, CallbackInfoReturnable<Boolean> result) {
        if (entity instanceof CachedFlightProjectile) result.setReturnValue(ProjectileFlightManager.spawn(entity));
    }
}
