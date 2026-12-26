package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.SpaceProjectileTerrain;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.SableConfig;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Open space has no vertical void boundary that should delete a complete ship. */
@Mixin(value = ServerSubLevel.class, remap = false)
public abstract class SableSpaceVerticalBoundsMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target =
            "Lnet/neoforged/neoforge/common/ModConfigSpec$DoubleValue;getAsDouble()D"))
    private double aeroie$spaceVerticalLimit(ModConfigSpec.DoubleValue setting, Operation<Double> original) {
        var ship = (ServerSubLevel) (Object) this;
        if (!SpaceProjectileTerrain.isSpace(ship.getLevel())) return original.call(setting);
        // Replace only Sable's altitude-deletion bounds; empty-plot and explicit removal still use their normal paths.
        return setting == SableConfig.SUB_LEVEL_REMOVE_MIN ? -Double.MAX_VALUE : Double.MAX_VALUE;
    }
}
