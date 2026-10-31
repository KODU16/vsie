package com.kodu16.vsie.content.misc.enemy_cannon;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import rbasamoyai.createbigcannons.index.CBCAutocannonMaterials;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

/** Shared units, steel defaults and finite-value validation for enemy weapon settings. */
public final class EnemyWeaponBallistics {
    private static final String REMAINING_TICKS = "AeroIEEnemyRemainingFlightTicks";
    private EnemyWeaponBallistics() { }

    public static double defaultSpeed() {
        // Menus use metres/second; CBC material speed is blocks/tick.
        return net.neoforged.fml.ModList.get().isLoaded("createbigcannons") ? CbcDefaults.speed() : 60.0D;
    }
    public static int defaultLifetime() {
        return net.neoforged.fml.ModList.get().isLoaded("createbigcannons") ? CbcDefaults.lifetime() : 60;
    }
    public static boolean validSpeed(double value) { return Double.isFinite(value) && value > 0; }
    public static double speedOrDefault(double value) { return validSpeed(value) ? value : defaultSpeed(); }
    public static double readSpeed(CompoundTag tag) {
        return tag.contains("ProjectileSpeed") ? speedOrDefault(tag.getDouble("ProjectileSpeed")) : defaultSpeed();
    }
    public static int readLifetime(CompoundTag tag) {
        return tag.contains("ProjectileLifetimeTicks") ? Math.max(1, tag.getInt("ProjectileLifetimeTicks")) : defaultLifetime();
    }
    public static void applyMuzzleSpeed(Entity projectile, double metresPerSecond) {
        // Rescale after CBC applies divergence, then let the existing launch path add inherited ship speed.
        var direction = projectile.getDeltaMovement().normalize();
        projectile.setDeltaMovement(direction.scale(speedOrDefault(metresPerSecond) / 20.0D));
    }
    public static void setBigCannonLifetime(Entity projectile, int ticks) {
        // Entity persistent data retains the remaining budget across saving and reloading.
        projectile.getPersistentData().putInt(REMAINING_TICKS, Math.max(1, ticks));
    }
    /** Only this lazy holder links CBC material and projectile classes. */
    private static final class CbcDefaults {
        static double speed() { return CBCAutocannonMaterials.STEEL.properties().baseSpeed() * 20.0D; }
        static int lifetime() { return Math.max(1, CBCAutocannonMaterials.STEEL.properties().projectileLifetime()); }
        static void tick(Entity projectile) {
            // Called on the existing CBC tick path; no global entity searches or extra ticking service.
            if (projectile.level().isClientSide || projectile.isRemoved() || !(projectile instanceof AbstractBigCannonProjectile)) return;
            var data = projectile.getPersistentData();
            if (!data.contains(REMAINING_TICKS)) return;
            int remaining = data.getInt(REMAINING_TICKS) - 1;
            if (remaining <= 0) projectile.discard();
            else data.putInt(REMAINING_TICKS, remaining);
        }
    }

    public static void tickBigCannonLifetime(Entity projectile) {
        if (!net.neoforged.fml.ModList.get().isLoaded("createbigcannons")) return;
        CbcDefaults.tick(projectile);
    }


}
