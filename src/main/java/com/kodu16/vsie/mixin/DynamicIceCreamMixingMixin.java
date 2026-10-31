package com.kodu16.vsie.mixin;

import com.kodu16.vsie.content.fluid.DynamicIceCreamMixing;
import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import com.simibubi.create.content.processing.basin.BasinOperatingBlockEntity;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Extend only mechanical mixing; pressing and other basin machines keep their native recipes. */
@Mixin(value = MechanicalMixerBlockEntity.class, remap = false)
public abstract class DynamicIceCreamMixingMixin extends BasinOperatingBlockEntity {
    protected DynamicIceCreamMixingMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }

    @Inject(method = "getMatchingRecipes", at = @At("RETURN"), cancellable = true)
    private void aeroie$dynamicFlavors(CallbackInfoReturnable<List<Recipe<?>>> callback) {
        List<Recipe<?>> original = callback.getReturnValue();
        List<Recipe<?>> matched = DynamicIceCreamMixing.addMatches(getBasin().orElse(null), original);
        // Native matching has finished; replace only the returned candidates, including all original matches.
        if (matched != original) callback.setReturnValue(matched);
    }
}
