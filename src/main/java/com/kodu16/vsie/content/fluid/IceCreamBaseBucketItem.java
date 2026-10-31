package com.kodu16.vsie.content.fluid;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;

/** Raw flavors retain their ingredient-specific display name. */
public class IceCreamBaseBucketItem extends BucketItem {
    public IceCreamBaseBucketItem(Fluid fluid, Properties properties) { super(fluid, properties); }
    // Buckets and dispensers share this stack-sensitive placement path.
    @Override public boolean emptyContents(net.minecraft.world.entity.player.Player player,
            net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos,
            net.minecraft.world.phys.BlockHitResult hit, ItemStack container) {
        boolean placed = super.emptyContents(player, level, pos, hit, container);
        if (placed && container != null && !level.isClientSide)
            net.neoforged.neoforge.fluids.FluidUtil.getFluidContained(container)
                    .ifPresent(fluid -> IceCreamLiquidBlockEntity.placed(level, pos, fluid));
        return placed;
    }

    @Override public Component getName(ItemStack stack) {
        var ingredient = stack.get(IceCreamFlavor.INGREDIENT.get());
        return ingredient == null ? super.getName(stack) : IceCreamFlavor.name(ingredient, false, true);
    }
}
