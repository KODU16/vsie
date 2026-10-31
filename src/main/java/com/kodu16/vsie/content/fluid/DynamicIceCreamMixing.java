package com.kodu16.vsie.content.fluid;

import com.kodu16.vsie.registries.vsieFluids;
import com.simibubi.create.content.kinetics.mixer.MixingRecipe;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.basin.BasinRecipe;
import com.simibubi.create.content.processing.recipe.ProcessingRecipeParams;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

/** Build only recipes for actual basin contents; no ingredient registration or registry-wide expansion. */
public final class DynamicIceCreamMixing {
    private static final TagKey<Fluid> MILK = TagKey.create(Registries.FLUID,
            ResourceLocation.fromNamespaceAndPath("c", "milk"));
    // Bound the small immutable-recipe cache even in very large modpacks.
    private static final Map<Item, MixingRecipe> RECIPES = new LinkedHashMap<>(32, 0.75F, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Item, MixingRecipe> entry) { return size() > 256; }
    };

    private DynamicIceCreamMixing() {}

    public static List<Recipe<?>> addMatches(BasinBlockEntity basin, List<Recipe<?>> existing) {
        if (basin == null || basin.getLevel() == null || basin.getLevel().isClientSide) return existing;
        var level = basin.getLevel();
        var items = level.getCapability(Capabilities.ItemHandler.BLOCK, basin.getBlockPos(), null);
        var fluids = level.getCapability(Capabilities.FluidHandler.BLOCK, basin.getBlockPos(), null);
        if (items == null || fluids == null) return existing;
        boolean packedIce = false;
        for (int slot = 0; slot < items.getSlots(); slot++)
            if (items.getStackInSlot(slot).is(Items.PACKED_ICE)) { packedIce = true; break; }
        if (!packedIce) return existing;
        long milk = 0;
        for (int tank = 0; tank < fluids.getTanks(); tank++) {
            var content = fluids.getFluidInTank(tank);
            if (content.is(MILK)) milk += content.getAmount();
        }
        if (milk < 1000) return existing;
        var candidates = new LinkedHashSet<Item>();
        for (int slot = 0; slot < items.getSlots(); slot++) {
            var stack = items.getStackInSlot(slot);
            if (!stack.isEmpty()) candidates.add(stack.getItem());
        }
        var matches = new ArrayList<Recipe<?>>();
        for (Item item : candidates) {
            MixingRecipe recipe = RECIPES.computeIfAbsent(item, value -> new MixingRecipe(new FlavorParams(value)));
            // Native Create logic still checks the filter, heat, both ingredient counts and output capacity.
            if (BasinRecipe.match(basin, recipe)) matches.add(recipe);
        }
        if (matches.isEmpty()) return existing;
        matches.addAll(existing);
        matches.sort((first, second) -> Integer.compare(second.getIngredients().size(), first.getIngredients().size()));
        return matches;
    }

    private static final class FlavorParams extends ProcessingRecipeParams {
        private FlavorParams(Item item) {
            ingredients.add(Ingredient.of(item));
            ingredients.add(Ingredient.of(Items.PACKED_ICE));
            fluidIngredients.add(SizedFluidIngredient.of(MILK, 1000));
            Fluid source = vsieFluids.ICE_CREAM_BASE.getSource();
            FluidStack output = new FluidStack(source, 1000);
            output.set(IceCreamFlavor.INGREDIENT.get(), BuiltInRegistries.ITEM.getKey(item));
            fluidResults.add(output);
        }
    }
}
