package com.kodu16.vsie.mixin;

import com.kodu16.vsie.content.fluid.IceCreamFlavor;
import com.kodu16.vsie.content.fluid.IceCreamLiquidBlockEntity;
import com.simibubi.create.content.fluids.transfer.FluidDrainingBehaviour;
import com.simibubi.create.content.fluids.transfer.FluidManipulationBehaviour;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import it.unimi.dsi.fastutil.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.fluids.FluidStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Read the native queue's selected cell before extraction, preserving flavor in the returned stack. */
@Mixin(value = FluidDrainingBehaviour.class, remap = false)
public abstract class IceCreamHoseDrainingMixin extends FluidManipulationBehaviour {
    @Shadow PriorityQueue<BlockPosEntry> queue;
    protected IceCreamHoseDrainingMixin(SmartBlockEntity entity) { super(entity); }

    @Inject(method = "getDrainableFluid", at = @At("RETURN"))
    private void aeroie$ingredient(BlockPos root, CallbackInfoReturnable<FluidStack> callback) {
        FluidStack fluid = callback.getReturnValue();
        if (!IceCreamFlavor.isIceCream(fluid)) return;
        BlockPos selected = queue.isEmpty() ? root : queue.first().pos();
        var world = getWorld();
        if (world == null || !world.isLoaded(selected)) return;
        var ingredient = IceCreamLiquidBlockEntity.ingredientAt(world, selected);
        if (ingredient != null) fluid.set(IceCreamFlavor.INGREDIENT.get(), ingredient);
    }
}
