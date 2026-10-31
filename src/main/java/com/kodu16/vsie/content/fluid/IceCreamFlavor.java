package com.kodu16.vsie.content.fluid;

import com.kodu16.vsie.vsie;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.wrappers.FluidBucketWrapper;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.function.Supplier;
import com.kodu16.vsie.registries.vsieFluids;

/** Ingredient identity travels with fluid stacks through native component serialization. */
public final class IceCreamFlavor {
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, vsie.ID);
    public static final Supplier<DataComponentType<ResourceLocation>> INGREDIENT = COMPONENTS.register(
            "ice_cream_ingredient", () -> DataComponentType.<ResourceLocation>builder()
                    .persistent(ResourceLocation.CODEC).networkSynchronized(ResourceLocation.STREAM_CODEC).build());

    private IceCreamFlavor() {}

    public static void register(IEventBus bus) {
        COMPONENTS.register(bus);
        IceCreamLiquidBlockEntity.register(bus);
        bus.addListener(IceCreamFlavor::registerCapabilities);
    }

    public static boolean isIceCream(FluidStack stack) {
        return !stack.isEmpty() && (vsieFluids.ICE_CREAM_BASE.is(stack.getFluid())
                || vsieFluids.ICE_CREAM.is(stack.getFluid()));
    }

    public static Component name(ResourceLocation ingredient, boolean frozen, boolean bucket) {
        Component source = BuiltInRegistries.ITEM.getOptional(ingredient)
                .map(item -> item.getDescription()).orElse(Component.literal(ingredient.toString()));
        return Component.translatable("fluid.vsie.flavored_ice_cream" + (frozen ? "" : "_base")
                + (bucket ? "_bucket" : ""), source);
    }

    public static ItemStack bucket(FluidStack stack) {
        ItemStack result = new ItemStack(stack.getFluid().getBucket());
        ResourceLocation ingredient = stack.get(INGREDIENT.get());
        if (ingredient != null) result.set(INGREDIENT.get(), ingredient);
        return result;
    }

    // Subclassed buckets need an explicit capability; the vanilla provider only covers exact BucketItem classes.
    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerItem(Capabilities.FluidHandler.ITEM, (stack, context) -> new FluidBucketWrapper(stack) {
            @Override public FluidStack getFluid() {
                FluidStack result = super.getFluid();
                ResourceLocation ingredient = container.get(INGREDIENT.get());
                if (!result.isEmpty() && ingredient != null) result.set(INGREDIENT.get(), ingredient);
                return result;
            }
        }, vsieFluids.ICE_CREAM_BASE.get().getBucket(), vsieFluids.ICE_CREAM.get().getBucket());
    }
}
