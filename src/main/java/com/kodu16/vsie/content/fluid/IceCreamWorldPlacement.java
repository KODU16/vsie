package com.kodu16.vsie.content.fluid;

import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

/** A scoped synchronous context bridges Create's Fluid-only hose API without storing anything globally. */
public final class IceCreamWorldPlacement {
    private static final ThreadLocal<FluidStack> CURRENT = new ThreadLocal<>();
    private IceCreamWorldPlacement() {}
    @Nullable public static FluidStack current() { return CURRENT.get(); }
    @Nullable public static FluidStack begin(FluidStack fluid) {
        FluidStack previous = CURRENT.get();
        CURRENT.set(fluid);
        return previous;
    }
    public static void end(@Nullable FluidStack previous) {
        if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
    }
}
