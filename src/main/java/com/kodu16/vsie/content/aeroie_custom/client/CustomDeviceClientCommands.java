package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.vsie;
import com.kodu16.vsie.content.aeroie_custom.CustomTerminalPermissions;
import com.mojang.brigadier.Command;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/** Client authoring commands require the current server-synced operator permission. */
@EventBusSubscriber(modid = vsie.ID, value = Dist.CLIENT)
public final class CustomDeviceClientCommands {
    private CustomDeviceClientCommands() {
    }

    /** Shared by the command and terminal so both open the same authoring screen. */
    public static void openEditor() {
        Minecraft.getInstance().execute(() -> {
            // Recheck when the queued action runs so command and item entries share the same gate.
            if (CustomTerminalPermissions.check(Minecraft.getInstance().player))
                Minecraft.getInstance().setScreen(new CustomDeviceEditorScreen());
        });
    }

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("aeroie")
                .then(Commands.literal("library")
                        .requires(source -> CustomTerminalPermissions.allowed(source.getPlayer()))
                        .executes(context -> {
                            // Portable libraries are client authoring tools, independent of the current save.
                            Minecraft.getInstance().execute(() -> Minecraft.getInstance().setScreen(new CustomLibraryScreen(null)));
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("open_editor")
                        .requires(source -> CustomTerminalPermissions.allowed(source.getPlayer()))
                        .executes(context -> {
                            openEditor();
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("import_geckolib")
                        .requires(source -> CustomTerminalPermissions.allowed(source.getPlayer()))
                        .executes(context -> {
                            // Native assets have a separate entry point but share the gameplay editor.
                            Minecraft.getInstance().execute(() -> Minecraft.getInstance()
                                    .setScreen(new CustomGeckoImportScreen(new CustomDeviceEditorScreen())));
                            return Command.SINGLE_SUCCESS;
                        })));
    }
}
