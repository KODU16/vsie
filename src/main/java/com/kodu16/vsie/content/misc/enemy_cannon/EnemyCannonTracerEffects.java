package com.kodu16.vsie.content.misc.enemy_cannon;

import com.kodu16.vsie.network.fx.EnemyCannonVisualS2CPacket;
import com.kodu16.vsie.vsie;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

/** Pair the trail with CBC tracking, including observers encountering a shell already in flight. */
@EventBusSubscriber(modid = vsie.ID)
public final class EnemyCannonTracerEffects {
    public static final ResourceLocation TRAIL = ResourceLocation.fromNamespaceAndPath(vsie.ID, EnemyCannonTrailPolicy.FX_PATH);
    private EnemyCannonTracerEffects() { }
    private static final String RETIRED = "AeroIEEnemyTracerRetired";

    public static void synchronize(Entity entity, boolean removed, ServerPlayer only) {
        if (!entity.getPersistentData().hasUUID(EnemyProjectileLaunchGuard.SOURCE_SHIP)
                || !net.neoforged.fml.ModList.get().isLoaded("createbigcannons")) return;
        // Resolve optional CBC types only inside the guarded implementation.
        CbcTracking.synchronize(entity, removed, only);
    }

    @SubscribeEvent
    public static void startTracking(PlayerEvent.StartTracking event) {
        // The global event listener must not resolve CBC classes when the optional mod is absent.
        if (!net.neoforged.fml.ModList.get().isLoaded("createbigcannons")) return;
        CbcTracking.startTracking(event);
    }

    private static final class CbcTracking {
    private static void synchronize(Entity entity, boolean removed, ServerPlayer only) {
        if (!(entity instanceof AbstractBigCannonProjectile projectile) || !projectile.hasTracer()) return;
        boolean stopped = removed || projectile.isInGround();
        if (entity.getPersistentData().getBoolean(RETIRED)) return;
        if (stopped) entity.getPersistentData().putBoolean(RETIRED, true);
        EnemyCannonVisualS2CPacket.send(entity, stopped, only);
    }
    private static void startTracking(PlayerEvent.StartTracking event) {
        // The spawn packet precedes StartTracking, so the following effect packet can resolve the native entity.
        if (event.getEntity() instanceof ServerPlayer player
                && event.getTarget() instanceof AbstractBigCannonProjectile projectile && projectile.hasTracer()
                && projectile.getPersistentData().hasUUID(EnemyProjectileLaunchGuard.SOURCE_SHIP)) {
            synchronize(projectile, false, player);
        }
    }
    }
}
