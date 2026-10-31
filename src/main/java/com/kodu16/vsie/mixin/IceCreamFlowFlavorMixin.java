package com.kodu16.vsie.mixin;

import com.kodu16.vsie.content.fluid.IceCreamLiquidBlock;
import com.kodu16.vsie.content.fluid.IceCreamLiquidBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Copy flavor with a native fluid spread; no extra ticking, neighbor scans or chunk loading. */
@Mixin(value = FlowingFluid.class, remap = false)
public abstract class IceCreamFlowFlavorMixin {
    @Inject(method = "spreadTo", at = @At("RETURN"))
    private void aeroie$carryFlavor(LevelAccessor level, BlockPos pos, BlockState oldState,
            Direction direction, FluidState fluid, CallbackInfo callback) {
        if (level.isClientSide() || !(fluid.createLegacyBlock().getBlock() instanceof IceCreamLiquidBlock)) return;
        BlockPos from = pos.relative(direction.getOpposite());
        if (level.getFluidState(from).getType().isSame(fluid.getType())
                && level.getBlockEntity(pos) instanceof IceCreamLiquidBlockEntity cell)
            cell.setIngredient(IceCreamLiquidBlockEntity.ingredientAt(level, from));
    }
}
