package com.kodu16.vsie.content.aeroie_custom;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** Shared authoring terminal entry; the five-shape wheel retains existing tool implementations. */
public final class CustomTurretTerminalItem extends Item {
    public CustomTurretTerminalItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        // Gate both logical sides before opening the authoring terminal.
        if (!CustomTerminalPermissions.check(player)) return InteractionResultHolder.fail(player.getItemInHand(hand));
        if (level.isClientSide) ClientAccess.open();
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        // Block use follows the same permission rule as air use.
        if (!CustomTerminalPermissions.check(context.getPlayer())) return InteractionResult.FAIL;
        if (context.getLevel().isClientSide) ClientAccess.open();
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    @OnlyIn(Dist.CLIENT)
    private static final class ClientAccess {
        private static void open() {
            com.kodu16.vsie.content.aeroie_custom.client.CustomDeviceClientCommands.openEditor();
        }
    }
}
