package com.kodu16.vsie.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.smoke_shell.SmokeEmitterEntity;
import rbasamoyai.createbigcannons.munitions.fragment_burst.CBCProjectileBurst;

/** All five CBC ticket call sites, including ordinary mounted cannons, relinquish flight chunk loading. */
@Mixin(value={AbstractCannonProjectile.class,CBCProjectileBurst.class,SmokeEmitterEntity.class,
        MountedAutocannonContraption.class,MountedBigCannonContraption.class}, remap=false)
public abstract class CbcNoChunkLoadingMixin {
    @WrapOperation(method="*", at=@At(value="INVOKE",target="Lrbasamoyai/ritchiesprojectilelib/RitchiesProjectileLib;queueForceLoad(Lnet/minecraft/server/level/ServerLevel;II)V"))
    private void aeroie$noCbcFlightTickets(ServerLevel level,int x,int z,Operation<Void> original) {
        // Intentional no-op: cache-confirmed impact loading replaces route tickets, not the global CBC config.
    }
}
