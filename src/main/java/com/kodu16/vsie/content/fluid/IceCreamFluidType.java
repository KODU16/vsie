package com.kodu16.vsie.content.fluid;

import com.kodu16.vsie.registries.vsieFluids;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;

/** Server-safe flavor names and filled buckets, shared with the client fluid type. */
public class IceCreamFluidType extends FluidType {
    public IceCreamFluidType(Properties properties) { super(properties); }

    @Override public ItemStack getBucket(FluidStack stack) {
        return IceCreamFlavor.isIceCream(stack) ? IceCreamFlavor.bucket(stack) : super.getBucket(stack);
    }

    @Override public Component getDescription(FluidStack stack) {
        ResourceLocation ingredient = stack.get(IceCreamFlavor.INGREDIENT.get());
        return ingredient != null && IceCreamFlavor.isIceCream(stack)
                ? IceCreamFlavor.name(ingredient, vsieFluids.ICE_CREAM.is(stack.getFluid()), false)
                : super.getDescription(stack);
    }
}
