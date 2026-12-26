package com.kodu16.vsie.content.misc.enemy_autocannon;

import com.kodu16.vsie.content.misc.enemy_cannon.EnemyCannonCbcCompat;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.content.misc.enemy_core.EnemyWeaponGeometry;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import com.kodu16.vsie.content.misc.enemy_cannon.EnemyWeaponBallistics;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonAmmoItem;

public final class EnemyAutocannonCbcCompat {
    private EnemyAutocannonCbcCompat() {
    }

    public static boolean isSupportedProjectile(ItemStack stack) {
        return net.neoforged.fml.ModList.get().isLoaded("createbigcannons") && !stack.isEmpty() && stack.getItem() instanceof AutocannonAmmoItem;
    }

    public static boolean fireConfiguredProjectile(
            ServerLevel level,
            ServerSubLevel ship,
            BlockPos cannonPos,
            double spawnForwardDistance,
            ItemStack projectileStack,
            double spreadAngle,
            double projectileSpeed, int projectileLifetimeTicks,
            Vec3 attackAim
    ) {
        // Retain the existing exact-target entry point for other integrations.
        return fireConfiguredProjectile(level, ship, cannonPos, spawnForwardDistance, projectileStack,
                spreadAngle, projectileSpeed, projectileLifetimeTicks, attackAim, -1);
    }

    public static boolean fireConfiguredProjectile(
            ServerLevel level, ServerSubLevel ship, BlockPos cannonPos, double spawnForwardDistance,
            ItemStack projectileStack, double spreadAngle, double projectileSpeed, int projectileLifetimeTicks,
            @org.jetbrains.annotations.Nullable Vec3 attackAim, double minimumAlignment
    ) {
        return fireConfiguredProjectile(level, ship, cannonPos, spawnForwardDistance, projectileStack,
                spreadAngle, projectileSpeed, projectileLifetimeTicks, attackAim, minimumAlignment, Vec3.ZERO);
    }

    public static boolean fireConfiguredProjectile(
            ServerLevel level, ServerSubLevel ship, BlockPos cannonPos, double spawnForwardDistance,
            ItemStack projectileStack, double spreadAngle, double projectileSpeed, int projectileLifetimeTicks,
            @org.jetbrains.annotations.Nullable Vec3 attackAim, double minimumAlignment, Vec3 targetVelocity
    ) {
        // Defensive entry guard: optional compatibility must never resolve native projectile classes without CBC.
        if (!net.neoforged.fml.ModList.get().isLoaded("createbigcannons")) return false;
        BlockState state = level.getBlockState(cannonPos);
        if (!state.hasProperty(HorizontalDirectionalBlock.FACING)
                || !(projectileStack.getItem() instanceof AutocannonAmmoItem ammoItem)) {
            return false;
        }

        Direction facing = state.getValue(HorizontalDirectionalBlock.FACING);
        Vector3d worldDirection = ship.logicalPose().orientation().transform(
                new Vector3d(facing.getStepX(), 0.0D, facing.getStepZ())
        ).normalize();
        Vec3 muzzleDirection = new Vec3(worldDirection.x, worldDirection.y, worldDirection.z);
        var hull = ship.getPlot().getBoundingBox();
        Vector3d localMuzzle = new Vector3d(cannonPos.getX() + 0.5, cannonPos.getY() + 0.5, cannonPos.getZ() + 0.5);
        double clearance = hull == null ? 1.5 : EnemyWeaponGeometry.muzzleDistance(localMuzzle,
                new Vector3d(facing.getStepX(), 0, facing.getStepZ()),
                new Vector3d(hull.minX(), hull.minY(), hull.minZ()),
                new Vector3d(hull.maxX() + 1.0, hull.maxY() + 1.0, hull.maxZ() + 1.0), 1.5);
        Vec3 muzzle = ServerShipUtils.getBlockCenterWorld(ship, cannonPos).add(muzzleDirection.scale(clearance));

        ItemStack roundStack = projectileStack.copyWithCount(1);
        AbstractAutocannonProjectile projectile = ammoItem.getAutocannonProjectile(roundStack, level);
        if (projectile == null) return false;
        // Compare current bearing first, then lead the moving target using this round's actual flight coefficients.
        Vector3d direction = new Vector3d(worldDirection);
        if (attackAim != null) {
            Vector3d aimed = EnemyWeaponGeometry.aimedFiringDirection(
                    new Vector3d(muzzle.x, muzzle.y, muzzle.z), new Vector3d(attackAim.x, attackAim.y, attackAim.z));
            if (aimed != null && aimed.dot(worldDirection) >= minimumAlignment) {
                double speed = projectileSpeed / 20 + EnemyCannonCbcCompat.calculateInheritedVelocityPerTick(ship, cannonPos).length();
                var coefficients = ((com.kodu16.vsie.foundation.projectile.CbcCachedEntity) projectile).aeroie$enemyBallistics();
                Vector3d predicted = EnemyAutocannonAim.predict(new Vector3d(muzzle.x, muzzle.y, muzzle.z),
                        new Vector3d(attackAim.x, attackAim.y, attackAim.z),
                        new Vector3d(targetVelocity.x, targetVelocity.y, targetVelocity.z), speed, projectileLifetimeTicks, coefficients);
                direction.set(predicted).sub(muzzle.x, muzzle.y, muzzle.z).normalize();
            }
        }
        // Aim loss falls back to the current barrel heading while spread and inherited ship motion stay unchanged.

        projectile.setPos(muzzle);
        projectile.setChargePower(1.0F);
        // Enemy visibility must not depend on the template's optional tracer flag.
        projectile.setTracer(true);
        // CBC owns autocannon expiration, including fuze behavior at the configured deadline.
        projectile.setLifetime(projectileLifetimeTicks);
        // Apply the explicitly bounded angular cone instead of CBC/vanilla's unbounded Cartesian divergence.
        direction = EnemyAutocannonAim.spread(direction, spreadAngle, level.random.nextDouble(), level.random.nextDouble());
        projectile.shoot(direction.x, direction.y, direction.z, 1.0F, 0);
        EnemyWeaponBallistics.applyMuzzleSpeed(projectile, projectileSpeed);
        // Use the same inherited velocity and three-tick spawn advance as big-cannon rounds, including spread.
        EnemyCannonCbcCompat.initializeProjectileMotion(projectile, ship, cannonPos,
                localMuzzle.fma(clearance, new Vector3d(facing.getStepX(), 0, facing.getStepZ())));
        if (!level.addFreshEntity(projectile)) {
            return false;
        }
        projectile.xRotO = projectile.getXRot();
        projectile.yRotO = projectile.getYRot();
        return true;
    }
}
