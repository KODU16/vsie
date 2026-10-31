package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.CbcCachedContext;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.ritchiesprojectilelib.RitchiesProjectileLib;

/** Also reject addon-originated ticket requests during a CBC native tick; unrelated RPL callers retain their policy. */
@Mixin(value=RitchiesProjectileLib.class,remap=false)
public abstract class CbcRplTicketGuardMixin {
    @Inject(method="queueForceLoad",at=@At("HEAD"),cancellable=true)
    private static void aeroie$noCbcAddonTickets(ServerLevel level,int x,int z,CallbackInfo ci) {
        if (CbcCachedContext.active()) ci.cancel();
    }
}
