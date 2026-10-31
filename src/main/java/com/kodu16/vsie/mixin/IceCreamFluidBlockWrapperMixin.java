package com.kodu16.vsie.mixin;

import com.kodu16.vsie.content.fluid.IceCreamLiquidBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.fluids.capability.wrappers.BlockWrapper;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Native FluidUtil placement (including third-party containers) must preserve the ingredient too. */
@Mixin(value = BlockWrapper.class, remap = false)
public abstract class IceCreamFluidBlockWrapperMixin {
    @Shadow @Final protected Level world;
    @Shadow @Final protected BlockPos blockPos;

    @Inject(method = "fill", at = @At("RETURN"))
    private void aeroie$placed(FluidStack resource, FluidAction action, CallbackInfoReturnable<Integer> callback) {
        if (action.execute() && callback.getReturnValueI() >= 1000)
            IceCreamLiquidBlockEntity.placed(world, blockPos, resource);
    }
}
