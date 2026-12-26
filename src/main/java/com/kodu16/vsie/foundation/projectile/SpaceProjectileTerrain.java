package com.kodu16.vsie.foundation.projectile;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/** Galaxy world terrain exists for projectile collision only inside explicitly forced chunks. */
public final class SpaceProjectileTerrain {
    private SpaceProjectileTerrain() { }

    public static boolean isSpace(Level level) {
        var id = level.dimension().location();
        return id.getNamespace().equals("deepspace")
                && (id.getPath().equals("space") || id.getPath().startsWith("galaxy_"));
    }

    public static boolean designated(ServerLevel level, int x, int z) {
        return !isSpace(level) || level.getForcedChunks().contains(ChunkPos.asLong(x, z));
    }

    public static BlockHitResult clip(ServerLevel level, Vec3 from, Vec3 to) {
        return clip(level, from, to, null, false);
    }

    // Beams and projectiles use the same designated space segments, with independent hit precision.
    public static BlockHitResult clip(ServerLevel level, Vec3 from, Vec3 to,
                                      net.minecraft.world.level.ClipContext beam, boolean fluids) {
        if (!isSpace(level)) return TerrainCollisionCache.get(level).clipTerrain(level, from, to, beam, fluids);
        BlockHitResult closest = ProjectileFlightManager.miss(from, to);
        if (level.getForcedChunks().isEmpty()) return closest;
        // An ordinary empty galaxy executes zero terrain rays, cache reads, or per-voxel predicates.
        var segments = DesignatedTerrainRay.intersections(new Vector3d(from.x, from.y, from.z),
                new Vector3d(to.x, to.y, to.z), level.getForcedChunks(), level.getMinBuildHeight(), level.getMaxBuildHeight());
        for (var segment : segments) {
            var hit = TerrainCollisionCache.get(level).clipTerrain(level,
                    from.lerp(to, segment.enter()), from.lerp(to, segment.exit()), beam, fluids);
            if (hit.getType() != HitResult.Type.MISS && (closest.getType() == HitResult.Type.MISS
                    || from.distanceToSqr(hit.getLocation()) < from.distanceToSqr(closest.getLocation()))) closest = hit;
        }
        return closest;
    }
}
