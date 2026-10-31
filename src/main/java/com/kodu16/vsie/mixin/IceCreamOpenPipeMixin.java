package com.kodu16.vsie.mixin;

import com.kodu16.vsie.content.fluid.IceCreamFlavor;
import com.kodu16.vsie.content.fluid.IceCreamLiquidBlockEntity;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.simibubi.create.content.fluids.OpenEndedPipe;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Create open pipes bypass buckets; preserve flavor only on actual placement/extraction, not simulation. */
@Mixin(value = OpenEndedPipe.class, remap = false)
public abstract class IceCreamOpenPipeMixin {
    @Shadow private Level world;
    @Shadow private BlockPos outputPos;

    @WrapMethod(method = "provideFluidToSpace")
    private boolean aeroie$place(FluidStack fluid, boolean simulate, Operation<Boolean> original) {
        boolean success = original.call(fluid, simulate);
        if (success && !simulate && world != null) IceCreamLiquidBlockEntity.placed(world, outputPos, fluid);
        return success;
    }

    @WrapMethod(method = "removeFluidFromSpace")
    private FluidStack aeroie$extract(boolean simulate, Operation<FluidStack> original) {
        var ingredient = world != null && world.isLoaded(outputPos)
                ? IceCreamLiquidBlockEntity.ingredientAt(world, outputPos) : null;
        FluidStack result = original.call(simulate);
        if (ingredient != null && IceCreamFlavor.isIceCream(result)) result.set(IceCreamFlavor.INGREDIENT.get(), ingredient);
        return result;
    }
}
