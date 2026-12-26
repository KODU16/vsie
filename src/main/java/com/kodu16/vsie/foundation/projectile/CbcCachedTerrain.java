package com.kodu16.vsie.foundation.projectile;

import com.kodu16.vsie.foundation.ServerShipUtils;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Cache hits request actual terrain; only CBC/Sable's original ray decides the real contact. */
public final class CbcCachedTerrain {
    private CbcCachedTerrain() { }
    private static Vec3 world(ServerLevel level, Vec3 point) {
        var ship = ServerShipUtils.getSubLevelAtBlockPos(level,BlockPos.containing(point));
        return ship == null ? point : ship.logicalPose().transformPosition(point);
    }
    public static void prepare(ServerLevel level, Vec3 from, Vec3 to) {
        if (SpaceProjectileTerrain.isSpace(level)) return;
        TerrainCollisionCache.get(level).prepareCbcLine(level,world(level,from),world(level,to));
    }
    private static BlockHitResult nativeClip(ClipContext context, Operation<BlockHitResult> original) {
        CbcCachedContext.beginRay();
        try { return original.call(context); }
        finally { CbcCachedContext.endRay(); }
    }
    public static BlockHitResult clip(BlockGetter getter, ClipContext context, Operation<BlockHitResult> original) {
        if (!(getter instanceof ServerLevel level) || !CbcCachedContext.active()) return original.call(context);
        if (SpaceProjectileTerrain.isSpace(level)) return clipSpace(level, context, original);
        BlockHitResult exact = nativeClip(context,original);
        if (!(context instanceof ClipContextExtension extension) || !extension.sable$isIgnoreMainLevel()) {
            Vec3 from=world(level,context.getFrom()), to=world(level,context.getTo());
            for (;;) {
                // A loaded ship/block in front of cached terrain must win without loading terrain behind it.
                Vec3 end=exact.getType() == HitResult.Type.MISS ? to : world(level,exact.getLocation());
                BlockHitResult candidate=TerrainCollisionCache.get(level).clipCbcUnloaded(level,from,end);
                if (candidate.getType() == HitResult.Type.MISS) break;
                BlockPos pos=candidate.getBlockPos();
                level.getChunkSource().getChunk(pos.getX()>>4,pos.getZ()>>4,ChunkStatus.FULL,true);
                // The 4x4x4 candidate may be empty at the exact ray; retry with actual shapes and fluids.
                exact=nativeClip(context,original);
            }
        }
        if (exact.getType() != HitResult.Type.MISS) CbcCachedContext.beginImpact();
        return exact;
    }

    private static BlockHitResult clipSpace(ServerLevel level, ClipContext context, Operation<BlockHitResult> original) {
        var extension = (ClipContextExtension) (Object) context;
        boolean ignoreTerrain = extension.sable$isIgnoreMainLevel();
        BlockHitResult exact;
        // Keep Sable's native plot ray while suppressing its ordinary world traversal through empty space.
        extension.sable$setIgnoreMainLevel(true);
        try { exact = nativeClip(context, original); }
        finally { extension.sable$setIgnoreMainLevel(ignoreTerrain); }
        if (!ignoreTerrain) {
            Vec3 from = world(level, context.getFrom()), to = world(level, context.getTo());
            var terrain = SpaceProjectileTerrain.clip(level, from, to);
            if (terrain.getType() != HitResult.Type.MISS && (exact.getType() == HitResult.Type.MISS
                    || from.distanceToSqr(terrain.getLocation()) < from.distanceToSqr(world(level, exact.getLocation())))) exact = terrain;
        }
        if (exact.getType() != HitResult.Type.MISS) CbcCachedContext.beginImpact();
        return exact;
    }
}
