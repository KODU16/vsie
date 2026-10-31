package com.kodu16.vsie.mixin;

import com.kodu16.vsie.content.fluid.IceCreamFlavor;
import com.kodu16.vsie.content.fluid.IceCreamWorldPlacement;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.simibubi.create.content.fluids.hosePulley.HosePulleyFluidHandler;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import org.spongepowered.asm.mixin.Mixin;

/** Only executing ice-cream fills supply context, restored even if another mod throws. */
@Mixin(value = HosePulleyFluidHandler.class, remap = false)
public abstract class IceCreamHoseHandlerMixin {
    @WrapMethod(method = "fill")
    private int aeroie$fill(FluidStack resource, FluidAction action, Operation<Integer> original) {
        if (!action.execute() || !IceCreamFlavor.isIceCream(resource)) return original.call(resource, action);
        FluidStack previous = IceCreamWorldPlacement.begin(resource);
        try { return original.call(resource, action); }
        finally { IceCreamWorldPlacement.end(previous); }
    }
}
