package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.CbcCachedEntity;
import com.kodu16.vsie.foundation.projectile.CbcCachedTerrain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import rbasamoyai.createbigcannons.munitions.fragment_burst.CBCProjectileBurst;
import rbasamoyai.ritchiesprojectilelib.projectile_burst.ProjectileBurst;

/** Prefetch each existing native fragment ray; fragmentation, forces and damage stay in RPL/CBC. */
@Mixin(value=CBCProjectileBurst.class, remap=false)
public abstract class CbcCachedBurstMixin implements CbcCachedEntity {
    @Override public void aeroie$prepareCachedFlight() {
        Entity self=(Entity)(Object)this;
        if (!(self.level() instanceof ServerLevel level)) return;
        for (var fragment : ((ProjectileBurst)(Object)this).getSubProjectiles()) {
            Vec3 start=self.position().add(fragment.displacement()[0],fragment.displacement()[1],fragment.displacement()[2]);
            CbcCachedTerrain.prepare(level,start,start.add(fragment.velocity()[0],fragment.velocity()[1],fragment.velocity()[2]));
        }
    }
}
