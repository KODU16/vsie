package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.CbcCachedEntity;
import com.kodu16.vsie.foundation.projectile.CbcCachedTerrain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

/** Prefetch a velocity hint without calling native/addon force calculations an extra time. */
@Mixin(value=AbstractCannonProjectile.class, remap=false)
public abstract class CbcCachedProjectileMixin implements CbcCachedEntity {
    @Shadow protected Vec3 nextVelocity;
    @Override public void aeroie$prepareCachedFlight() {
        Entity self=(Entity)(Object)this;
        if (!(self.level() instanceof ServerLevel level)) return;
        Vec3 velocity=nextVelocity == null ? self.getDeltaMovement() : nextVelocity;
        // Native CBC alone computes acceleration and guidance; the final ray also checks cached candidates.
        CbcCachedTerrain.prepare(level,self.position(),self.position().add(velocity));
    }
}
