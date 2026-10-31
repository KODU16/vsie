package com.kodu16.vsie.foundation.projectile;

import net.minecraft.nbt.CompoundTag;
import java.util.List;

/** Sparse immutable subtype settings are shared; flight-specific state belongs only to ManagedProjectile. */
public final class ManagedProjectileData {
    private static final WeakInterner<CompoundTag> CONFIGURATIONS = new WeakInterner<>();
    private static final WeakInterner<List<ProjectileFxSpec>> EFFECTS = new WeakInterner<>();
    private static final String[] FLIGHT_KEYS = {"LifeTime","Owner","LeftOwner","HasBeenShot","LaunchSubLevelId",
            "LaunchDirX","LaunchDirY","LaunchDirZ"};
    private ManagedProjectileData() { }
    public static CompoundTag configuration(CompoundTag freshData) {
        for (String key : FLIGHT_KEYS) freshData.remove(key);
        return CONFIGURATIONS.intern(freshData);
    }
    public static List<ProjectileFxSpec> effects(List<ProjectileFxSpec> effects) { return EFFECTS.intern(List.copyOf(effects)); }
}
