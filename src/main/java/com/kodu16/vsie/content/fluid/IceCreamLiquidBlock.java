package com.kodu16.vsie.content.fluid;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import org.jetbrains.annotations.Nullable;

/** Keep normal fluid rendering and flow, adding only persistent ingredient storage and flavored pickup. */
public final class IceCreamLiquidBlock extends LiquidBlock implements EntityBlock {
    public IceCreamLiquidBlock(FlowingFluid fluid, Properties properties) { super(fluid, properties); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new IceCreamLiquidBlockEntity(pos, state);
    }

    @Override public ItemStack pickupBlock(@Nullable Player player, LevelAccessor level, BlockPos pos, BlockState state) {
        var ingredient = IceCreamLiquidBlockEntity.ingredientAt(level, pos);
        ItemStack bucket = super.pickupBlock(player, level, pos, state);
        if (!bucket.isEmpty() && ingredient != null) bucket.set(IceCreamFlavor.INGREDIENT.get(), ingredient);
        return bucket;
    }
}
