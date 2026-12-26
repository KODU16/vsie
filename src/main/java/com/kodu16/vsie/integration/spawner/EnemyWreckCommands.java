package com.kodu16.vsie.integration.spawner;

import com.kodu16.vsie.foundation.EnemyWreckState;
import com.kodu16.vsie.content.misc.enemy_core.EnemyTargetIndex;
import com.kodu16.vsie.vsie;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Operators may explicitly classify a ship in their current dimension as an enemy wreck. */
@EventBusSubscriber(modid = vsie.ID)
public final class EnemyWreckCommands {
    private EnemyWreckCommands() { }

    @SubscribeEvent public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("aeroie")
                .then(Commands.literal("wreck").requires(source -> source.hasPermission(2))
                        .then(Commands.argument("ship", UuidArgument.uuid()).executes(context -> {
                            var id = UuidArgument.getUuid(context, "ship");
                            var ship = EnemyTargetIndex.get(context.getSource().getLevel()).resolve(id);
                            if (ship == null) {
                                context.getSource().sendFailure(Component.literal("Ship not found in this dimension: " + id));
                                return 0;
                            }
                            EnemyWreckState.mark(ship);
                            context.getSource().sendSuccess(() -> Component.literal("Enemy wreck marked: " + id), true);
                            return 1;
                        }))));
    }
}
