package com.kodu16.vsie.content.aeroie_custom;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

/** Shared level-two operator gate; save-local structure tools remain available to everyone. */
public final class CustomTerminalPermissions {
    private CustomTerminalPermissions() { }

    public static boolean allowed(Player player) {
        return player != null && player.hasPermissions(2);
    }

    public static boolean check(Player player) {
        if (allowed(player)) return true;
        if (player != null) player.displayClientMessage(
                Component.translatable("message.vsie.custom_terminal.operator_required"), true);
        return false;
    }

    public static boolean allowsMode(Player player, int mode) {
        // Only the structure editor and its symmetry variant are exempt from operator permission.
        return mode >= 0 && mode < CustomToolModes.COUNT && (mode >= 3 || allowed(player));
    }
}
