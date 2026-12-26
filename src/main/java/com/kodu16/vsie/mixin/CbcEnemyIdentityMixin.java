package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.EnemyCbcIdentity;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

/** Share enemy provenance with both CBC cannon families through normal entity metadata. */
@Mixin(value = AbstractCannonProjectile.class, remap = false)
public abstract class CbcEnemyIdentityMixin implements EnemyCbcIdentity {
    @Unique private static final EntityDataAccessor<Boolean> aeroie$enemyShell =
            SynchedEntityData.defineId(AbstractCannonProjectile.class, EntityDataSerializers.BOOLEAN);

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    private void aeroie$defineEnemyShell(SynchedEntityData.Builder builder, CallbackInfo ci) {
        builder.define(aeroie$enemyShell, false);
    }

    @Override public boolean aeroie$isEnemyShell() {
        return ((Entity) (Object) this).getEntityData().get(aeroie$enemyShell);
    }

    @Override public void aeroie$setEnemyShell(boolean enemy) {
        ((Entity) (Object) this).getEntityData().set(aeroie$enemyShell, enemy);
    }
}
