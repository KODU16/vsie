package com.kodu16.vsie.mixin;

import com.kodu16.vsie.content.fluid.IceCreamLiquidBlockEntity;
import com.kodu16.vsie.content.fluid.IceCreamWorldPlacement;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.fluids.transfer.FluidFillingBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Attach context to the exact cell selected by the native hose queue, without extra area scans. */
@Mixin(value = FluidFillingBehaviour.class, remap = false)
public abstract class IceCreamHoseFillingMixin {
    @WrapOperation(method = "tryDeposit", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean aeroie$place(Level level, BlockPos pos, BlockState state, int flags, Operation<Boolean> original) {
        boolean changed = original.call(level, pos, state, flags);
        var fluid = IceCreamWorldPlacement.current();
        if (changed && fluid != null) IceCreamLiquidBlockEntity.placed(level, pos, fluid);
        return changed;
    }
}
