package com.kodu16.vsie.mixin;

import com.kodu16.vsie.content.controlseat.server.PlacedPeripheralAutoLink;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.equipment.symmetryWand.SymmetryWandItem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Create writes creative copies directly. Queue the final BE in both placement branches.
@Mixin(value = SymmetryWandItem.class, remap = false)
public abstract class CreateSymmetryPlacementMixin {
    @WrapOperation(method = "apply", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private static boolean aeroie$linkCopy(Level level, BlockPos pos, BlockState state, Operation<Boolean> original) {
        boolean placed = original.call(level, pos, state);
        if (placed && level instanceof ServerLevel && state.hasBlockEntity())
            PlacedPeripheralAutoLink.queue(level.getBlockEntity(pos));
        return placed;
    }
}
