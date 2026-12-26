package com.kodu16.vsie.foundation.projectile;

import com.kodu16.vsie.content.misc.enemy_cannon.EnemyProjectileLaunchGuard;
import net.minecraft.world.entity.Entity;

/** Native spawn metadata identifies enemy shells before their first client flight-particle tick. */
public interface EnemyCbcIdentity {
    boolean aeroie$isEnemyShell();
    void aeroie$setEnemyShell(boolean enemy);

    static void restore(Entity entity) {
        // Persistent launch ownership also restores the flag before saved projectiles rejoin tracking.
        if (entity instanceof EnemyCbcIdentity identity)
            identity.aeroie$setEnemyShell(entity.getPersistentData().hasUUID(EnemyProjectileLaunchGuard.SOURCE_SHIP));
    }
}
