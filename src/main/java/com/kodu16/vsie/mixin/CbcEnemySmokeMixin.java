package com.kodu16.vsie.mixin;

import com.kodu16.vsie.config.EnemyAiServerConfig;
import com.kodu16.vsie.foundation.client.ProjectileVisualClient;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.effects.particles.smoke.TrailSmokeParticleData;

/** Scope the smoke preference to the native flight call site, leaving all impact callbacks intact. */
@Mixin(value = {AbstractBigCannonProjectile.class, AbstractAutocannonProjectile.class}, remap = false)
public abstract class CbcEnemySmokeMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;addAlwaysVisibleParticle(Lnet/minecraft/core/particles/ParticleOptions;ZDDDDDD)V"))
    private void aeroie$enemyFlightSmoke(Level level, ParticleOptions type, boolean ignoreDistance,
                                          double x, double y, double z, double vx, double vy, double vz, Operation<Void> original) {
        // Both flight and autocannon continuation loops emit this type; impact particles use separate call sites.
        if (type instanceof TrailSmokeParticleData && !EnemyAiServerConfig.flightSmokeEnabled()
                && ProjectileVisualClient.isEnemyCbc((Entity) (Object) this)) return;
        original.call(level, type, ignoreDistance, x, y, z, vx, vy, vz);
    }
}
