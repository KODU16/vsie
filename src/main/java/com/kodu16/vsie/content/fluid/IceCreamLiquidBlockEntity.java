package com.kodu16.vsie.content.fluid;

import com.kodu16.vsie.registries.vsieFluids;
import com.kodu16.vsie.vsie;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

/** Non-ticking world-cell storage: one ingredient ID, persisted and synced only when changed. */
public final class IceCreamLiquidBlockEntity extends BlockEntity {
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, vsie.ID);
    public static final Supplier<BlockEntityType<IceCreamLiquidBlockEntity>> TYPE = TYPES.register("ice_cream_liquid",
            () -> BlockEntityType.Builder.of(IceCreamLiquidBlockEntity::new,
                    vsieFluids.ICE_CREAM_BASE.getSource().defaultFluidState().createLegacyBlock().getBlock(),
                    vsieFluids.ICE_CREAM.getSource().defaultFluidState().createLegacyBlock().getBlock()).build(null));
    @Nullable private volatile ResourceLocation ingredient;

    public static void register(IEventBus bus) { TYPES.register(bus); }
    public IceCreamLiquidBlockEntity(BlockPos pos, BlockState state) { super(TYPE.get(), pos, state); }

    @Nullable public static ResourceLocation ingredientAt(BlockGetter world, BlockPos pos) {
        return world.getBlockEntity(pos) instanceof IceCreamLiquidBlockEntity cell ? cell.ingredient : null;
    }

    public static void placed(Level level, BlockPos pos, FluidStack fluid) {
        if (!level.isClientSide && IceCreamFlavor.isIceCream(fluid)
                && level.getBlockEntity(pos) instanceof IceCreamLiquidBlockEntity cell
                && cell.getBlockState().getFluidState().getType().isSame(fluid.getFluid()))
            cell.setIngredient(fluid.get(IceCreamFlavor.INGREDIENT.get()));
    }

    public void setIngredient(@Nullable ResourceLocation value) {
        if (Objects.equals(ingredient, value)) return;
        ingredient = value;
        setChanged();
        if (level != null && !level.isClientSide)
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        // Keep an explicit empty marker so a plain-fluid update also clears a client's previous flavor.
        tag.putString("ingredient", ingredient == null ? "" : ingredient.toString());
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        var previous = ingredient;
        String saved = tag.getString("ingredient");
        ingredient = saved.isEmpty() ? null : ResourceLocation.tryParse(saved);
        // BE packets do not automatically invalidate fluid meshes; refresh only after a real color change.
        if (level != null && level.isClientSide && !Objects.equals(previous, ingredient))
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
