package com.kodu16.vsie.content.misc.enemy_cannon;

import com.kodu16.vsie.content.misc.enemy_core.EnemyProjectileLaunchPolicy;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import java.util.Locale;
import com.kodu16.vsie.vsie;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/** Source identity follows the actual CBC projectile through its own block/fluid collision path. */
@EventBusSubscriber(modid = vsie.ID)
public final class EnemyProjectileLaunchGuard {
    public static final String SOURCE_SHIP = "AeroIEEnemyLaunchShip";
    private static final String SOURCE_WEAPON = "AeroIEEnemyLaunchWeapon";
    private static final String FIRST_CLIP = "AeroIEEnemyLaunchClipLogged";
    private static final String FIRST_HIT = "AeroIEEnemyLaunchHitLogged";
    private static final Logger LOGGER = LogUtils.getLogger();
    private EnemyProjectileLaunchGuard() { }

    public static void attach(Entity projectile, SubLevel ship, BlockPos weapon, Vec3 fired, Vec3 inherited) {
        var data = projectile.getPersistentData();
        data.putUUID(SOURCE_SHIP, ship.getUniqueId());
        // Set native metadata before addFreshEntity can send the spawn/tracking bundle.
        com.kodu16.vsie.foundation.projectile.EnemyCbcIdentity.restore(projectile);
        data.putLong(SOURCE_WEAPON, weapon.asLong());
        data.remove(FIRST_CLIP);
        data.remove(FIRST_HIT);
        Vec3 localSpawn = ship.logicalPose().transformPositionInverse(projectile.position());
        var hull = ship.getPlot().getBoundingBox();
        // PREPARED is intentionally separate from the core's successful addFreshEntity result.
        LOGGER.info("[VSIE EnemyAI] event=PROJECTILE_PREPARED tick={} projectile={} type={} sourceShip={} weaponPlot={} weaponWorld={} spawnWorld={} spawnLocal={} sourcePlotBounds={} firingVelocityPerTick={} inheritedVelocityPerTick={} combinedVelocityPerTick={} minAdvanceTicks=3 protectionTicks={}",
                projectile.level().getGameTime(), projectile.getUUID(), projectile.getType(), ship.getUniqueId(),
                weapon.toShortString(), vector(ServerShipUtils.getBlockCenterWorld(ship, weapon)), vector(projectile.position()),
                vector(localSpawn), hull == null ? "NONE" : String.format(Locale.ROOT, "(%d,%d,%d)-(%d,%d,%d)",
                        hull.minX(), hull.minY(), hull.minZ(), hull.maxX(), hull.maxY(), hull.maxZ()),
                vector(fired), vector(inherited), vector(projectile.getDeltaMovement()), EnemyProjectileLaunchPolicy.PROTECTION_TICKS);
    }

    public static void prepareClip(Entity projectile, ClipContext context) {
        var data = projectile.getPersistentData();
        if (projectile.level().isClientSide || !data.hasUUID(SOURCE_SHIP)) return;
        if (context instanceof ClipContextExtension extension) {
            // Both collision and fluid rays retain any filtering previously installed by Sable or another mod.
            extension.sable$setSubLevelIgnoring(EnemyProjectileLaunchPolicy.ignoredShips(
                    data.getUUID(SOURCE_SHIP), projectile.tickCount, SubLevel::getUniqueId, extension.sable$getSubLevelIgnoring()));
        }
        if (!data.getBoolean(FIRST_CLIP)) {
            data.putBoolean(FIRST_CLIP, true);
            LOGGER.info("[VSIE EnemyAI] event=PROJECTILE_FIRST_CLIP tick={} projectile={} sourceShip={} age={} position={} from={} to={} velocityPerTick={} protectionActive={}",
                    projectile.level().getGameTime(), projectile.getUUID(), data.getUUID(SOURCE_SHIP), projectile.tickCount,
                    vector(projectile.position()), vector(context.getFrom()), vector(context.getTo()),
                    vector(projectile.getDeltaMovement()), EnemyProjectileLaunchPolicy.protectedAge(projectile.tickCount));
        }
    }

    public static void recordHit(Entity projectile, BlockHitResult hit) {
        var data = projectile.getPersistentData();
        if (!(projectile.level() instanceof ServerLevel level) || !data.hasUUID(SOURCE_SHIP)
                || hit.getType() != HitResult.Type.BLOCK || data.getBoolean(FIRST_HIT)) return;
        data.putBoolean(FIRST_HIT, true);
        SubLevel struck = ServerShipUtils.getSubLevelAtBlockPos(level, hit.getBlockPos());
        Vec3 worldHit = struck == null ? hit.getLocation() : struck.logicalPose().transformPosition(hit.getLocation());
        LOGGER.info("[VSIE EnemyAI] event=PROJECTILE_FIRST_HIT tick={} projectile={} sourceShip={} age={} hitShip={} selfHit={} block={} blockPlot={} hitWorld={} position={} velocityPerTick={}",
                level.getGameTime(), projectile.getUUID(), data.getUUID(SOURCE_SHIP), projectile.tickCount,
                struck == null ? "WORLD" : struck.getUniqueId(), struck != null && struck.getUniqueId().equals(data.getUUID(SOURCE_SHIP)),
                level.getBlockState(hit.getBlockPos()).getBlock(), hit.getBlockPos().toShortString(), vector(worldHit),
                vector(projectile.position()), vector(projectile.getDeltaMovement()));
    }

    @SubscribeEvent
    public static void recordExplosion(ExplosionEvent.Start event) {
        // Observe CBC/NeoForge explosions without cancelling damage or granting permanent immunity.
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var explosion = event.getExplosion();
        Entity source = explosion.getDirectSourceEntity();
        if (source == null || !source.getPersistentData().hasUUID(SOURCE_SHIP)) return;
        var data = source.getPersistentData();
        var ownerId = data.getUUID(SOURCE_SHIP);
        var container = SubLevelContainer.getContainer(level);
        SubLevel owner = container == null ? null : container.getSubLevel(ownerId);
        Vec3 raw = explosion.center();
        SubLevel coordinates = ServerShipUtils.getSubLevelAtBlockPos(level, BlockPos.containing(raw));
        Vec3 world = coordinates == null ? raw : coordinates.logicalPose().transformPosition(raw);
        BlockPos weapon = BlockPos.of(data.getLong(SOURCE_WEAPON));
        LOGGER.info("[VSIE EnemyAI] event=PROJECTILE_EXPLOSION tick={} projectile={} sourceShip={} age={} explosionRaw={} explosionWorld={} radius={} projectilePosition={} weaponPlot={} weaponWorld={}",
                level.getGameTime(), source.getUUID(), ownerId, source.tickCount, vector(raw), vector(world), explosion.radius(),
                vector(source.position()), weapon.toShortString(),
                owner == null ? "NONE" : vector(ServerShipUtils.getBlockCenterWorld(owner, weapon)));
    }

    private static String vector(Vec3 value) {
        return String.format(Locale.ROOT, "(%.5f,%.5f,%.5f)", value.x, value.y, value.z);
    }
}
