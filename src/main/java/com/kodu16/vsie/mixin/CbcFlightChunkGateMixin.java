package com.kodu16.vsie.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

/** A missing terrain chunk no longer freezes CBC integration or the native autocannon lifetime. */
@Mixin(value={AbstractCannonProjectile.class,AbstractAutocannonProjectile.class,AbstractBigCannonProjectile.class}, remap=false)
public abstract class CbcFlightChunkGateMixin {
    @WrapOperation(method="tick",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/Level;hasChunk(II)Z"))
    private boolean aeroie$keepNativeFlightTicking(Level level,int x,int z,Operation<Boolean> original) {
        return !level.isClientSide || original.call(level,x,z);
    }
}
