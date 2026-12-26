package com.kodu16.vsie.content.misc.enemy_cannon;

import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.content.misc.enemy_core.EnemyWeaponGeometry;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.index.CBCItems;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlock;

public final class EnemyCannonCbcCompat {
    private static final double MINECRAFT_TICKS_PER_SECOND = 20.0D;

    private EnemyCannonCbcCompat() {
    }

    public static boolean isSupportedProjectile(ItemStack stack) {
        return net.neoforged.fml.ModList.get().isLoaded("createbigcannons") && !stack.isEmpty()
                && stack.getItem() instanceof BlockItem blockItem
                && blockItem.getBlock() instanceof ProjectileBlock<?>;
    }

    public static boolean fireConfiguredProjectile(
            ServerLevel level,
            ServerSubLevel ship,
            BlockPos cannonPos,
            double spawnForwardDistance,
            ItemStack projectileStack,
            int chargeCount,
            double projectileSpeed, int projectileLifetimeTicks,
            Vec3 attackAim
    ) {
        // Defensive entry guard: optional compatibility must never resolve native projectile classes without CBC.
        if (!net.neoforged.fml.ModList.get().isLoaded("createbigcannons")) return false;
        BlockState cannonState = level.getBlockState(cannonPos);
        if (!cannonState.hasProperty(HorizontalDirectionalBlock.FACING)
                || !isSupportedProjectile(projectileStack)
                || !(projectileStack.getItem() instanceof BlockItem blockItem)
                || !(blockItem.getBlock() instanceof ProjectileBlock<?> projectileBlock)) {
            return false;
        }

        Direction facing = cannonState.getValue(HorizontalDirectionalBlock.FACING);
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

        // Derive the attack direction from this weapon's actual world muzzle, not from its mounting axis.
        Vector3d direction = EnemyWeaponGeometry.aimedFiringDirection(
                new Vector3d(muzzle.x, muzzle.y, muzzle.z), new Vector3d(attackAim.x, attackAim.y, attackAim.z));
        if (direction == null) return false;

        // Function: CBC reconstructs fuze, tracer and other projectile components from this exact item stack.
        AbstractBigCannonProjectile projectile = projectileBlock.getProjectile(level, projectileStack.copyWithCount(1));
        if (projectile == null) {
            return false;
        }

        // Every enemy round carries an actual CBC tracer, independent of template and global config.
        projectile.setTracer(new ItemStack(CBCItems.TRACER_TIP.get()));
        float chargePower = Math.max(1, chargeCount);
        projectile.setPos(muzzle);
        projectile.setChargePower(chargePower);
        // Launch speed is independent of charge count, which retains CBC charge/penetration semantics.
        projectile.shoot(direction.x, direction.y, direction.z, 1.0F, 0.0F);
        EnemyWeaponBallistics.applyMuzzleSpeed(projectile, projectileSpeed);
        EnemyWeaponBallistics.setBigCannonLifetime(projectile, projectileLifetimeTicks);
        // Shoot first so the advance uses CBC's final launch vector, then inherit movement and relocate before insertion.
        initializeProjectileMotion(projectile, ship, cannonPos,
                localMuzzle.fma(clearance, new Vector3d(facing.getStepX(), 0, facing.getStepZ())));
        if (level.addFreshEntity(projectile)) {
            // Function: initialize interpolation angles exactly as CBC's mounted-cannon firing path does.
            projectile.xRotO = projectile.getXRot();
            projectile.yRotO = projectile.getYRot();
            return true;
        }
        return false;
    }

    public static Vec3 calculateShipLinearVelocityPerTick(ServerSubLevel ship) {
        RigidBodyHandle handle = RigidBodyHandle.of(ship);
        if (handle == null || !handle.isValid()) {
            return Vec3.ZERO;
        }

        Vector3d linearVelocity = handle.getLinearVelocity(new Vector3d());
        // One entity tick is 1/20 second regardless of Sable's configured physics substeps.
        return isFinite(linearVelocity)
                ? new Vec3(linearVelocity.x, linearVelocity.y, linearVelocity.z).scale(1.0D / MINECRAFT_TICKS_PER_SECOND)
                : Vec3.ZERO;
    }

    public static void initializeProjectileMotion(Entity projectile, ServerSubLevel ship, BlockPos cannonPos, Vector3d localSafeMuzzle) {
        Vec3 fired = projectile.getDeltaMovement();
        Vec3 inherited = calculateInheritedVelocityPerTick(ship, cannonPos);
        Vector3d combined = EnemyWeaponGeometry.initialVelocity(
                new Vector3d(fired.x, fired.y, fired.z), new Vector3d(inherited.x, inherited.y, inherited.z));
        projectile.setDeltaMovement(new Vec3(combined.x, combined.y, combined.z));
        // Inverse position motion includes scale, not just rotation; forward/back transformation must preserve three WORLD ticks.
        Vector3d localVelocity = EnemyWeaponGeometry.localMotion(combined, ship.logicalPose().orientation(), ship.logicalPose().scale());
        var hull = ship.getPlot().getBoundingBox();
        Vector3d localPosition = hull == null
                ? EnemyWeaponGeometry.advanceSpawn(localSafeMuzzle, localVelocity)
                : EnemyWeaponGeometry.advanceSpawn(localSafeMuzzle, localVelocity,
                        new Vector3d(hull.minX(), hull.minY(), hull.minZ()),
                        new Vector3d(hull.maxX() + 1.0, hull.maxY() + 1.0, hull.maxZ() + 1.0));
        Vector3d worldPosition = ship.logicalPose().transformPosition(localPosition, new Vector3d());
        projectile.setPos(worldPosition.x, worldPosition.y, worldPosition.z);
        EnemyProjectileLaunchGuard.attach(projectile, ship, cannonPos, fired, inherited);
    }

    /** Share the exact muzzle inheritance used by launching and autocannon prediction. */
    public static Vec3 calculateInheritedVelocityPerTick(ServerSubLevel ship, BlockPos cannonPos) {
        Vec3 inherited = calculateShipLinearVelocityPerTick(ship);
        var handle = RigidBodyHandle.of(ship);
        Vec3 center = ServerShipUtils.getCenterOfMassWorld(ship);
        if (handle != null && handle.isValid() && center != null) {
            Vector3d linear = handle.getLinearVelocity(new Vector3d());
            Vector3d angular = handle.getAngularVelocity(new Vector3d());
            Vec3 offset = ServerShipUtils.getBlockCenterWorld(ship, cannonPos).subtract(center);
            if (isFinite(linear) && isFinite(angular)) {
                Vector3d pointVelocity = EnemyWeaponGeometry.structurePointVelocity(linear, angular,
                        new Vector3d(offset.x, offset.y, offset.z));
                inherited = new Vec3(pointVelocity.x, pointVelocity.y, pointVelocity.z);
            }
        }
        return inherited;
    }

    private static boolean isFinite(Vector3d value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }
}
