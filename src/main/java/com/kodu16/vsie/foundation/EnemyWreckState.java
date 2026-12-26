package com.kodu16.vsie.foundation;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

/** AeroIE contact types persist with the ship and remain independent of its display name. */
public final class EnemyWreckState {
    public static final String TYPE_TAG = "aeroie:contact_type";
    public static final String ENEMY_WRECK = "enemy_wreck";
    public static final int COLOR = 0xFFCCCCCC;
    private EnemyWreckState() { }

    public static boolean isWreck(CompoundTag data) {
        // Existing Spawner wrecks acquire the same presentation without a save migration.
        return data != null && (ENEMY_WRECK.equals(data.getString(TYPE_TAG))
                || data.getBoolean("sablespawner:destroyed"));
    }

    public static boolean isWreck(Map<?, ?> attributes) {
        return ENEMY_WRECK.equals(attributes.get("contactType"));
    }

    public static void mark(ServerSubLevel ship) {
        var data = ship.getUserDataTag() == null ? new CompoundTag() : ship.getUserDataTag().copy();
        data.putString(TYPE_TAG, ENEMY_WRECK);
        ship.setUserDataTag(data);
        // Publish the type immediately, including for later archive-backed radar snapshots.
        com.kodu16.vsie.content.misc.enemy_core.EnemyTargetIndex.get(ship.getLevel()).capture(ship);
        com.kodu16.vsie.integration.spawner.SpawnerDestructionCompat.retireShip(ship);
    }
}
