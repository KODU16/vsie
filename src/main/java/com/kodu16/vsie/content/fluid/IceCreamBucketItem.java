package com.kodu16.vsie.content.fluid;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.Foods;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.network.chat.Component;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;

/** Plain ice cream uses golden-apple properties; flavors replace only its effects. */
public class IceCreamBucketItem extends IceCreamBaseBucketItem {
    // Flavored varieties retain the golden apple nutrition, with their own deterministic effects.
    private static final FoodProperties FLAVORED_FOOD = new FoodProperties.Builder()
            .nutrition(4).saturationModifier(1.2F).alwaysEdible().build();

    @Override public FoodProperties getFoodProperties(ItemStack stack, LivingEntity entity) {
        return stack.has(IceCreamFlavor.INGREDIENT.get()) ? FLAVORED_FOOD : super.getFoodProperties(stack, entity);
    }

    @Override public Component getName(ItemStack stack) {
        var ingredient = stack.get(IceCreamFlavor.INGREDIENT.get());
        return ingredient == null ? super.getName(stack) : IceCreamFlavor.name(ingredient, true, true);
    }
    public IceCreamBucketItem(Fluid fluid, Properties properties) {
        super(fluid, properties.food(Foods.GOLDEN_APPLE));
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        // Milk-style use drinks instead of placing the fluid; tanks still use the native bucket capability.
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.DRINK; }
    @Override public int getUseDuration(ItemStack stack, LivingEntity entity) { return 32; }

    @Override public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        // Native food consumption handles nutrition and statistics; flavored effects are applied server-side.
        var ingredient = stack.get(IceCreamFlavor.INGREDIENT.get());
        ItemStack result = super.finishUsingItem(stack, level, entity);
        if (ingredient != null && !level.isClientSide) IceCreamEffects.apply(ingredient, entity);
        return result.isEmpty() ? new ItemStack(Items.BUCKET) : result;
    }
}
