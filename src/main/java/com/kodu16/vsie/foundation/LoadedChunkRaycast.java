package com.kodu16.vsie.foundation;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.function.Consumer;

public final class LoadedChunkRaycast {
    private static final Consumer<ClipContext> NO_CONTEXT_CONFIGURATION = context -> {
    };

    private LoadedChunkRaycast() {
    }

    public static BlockHitResult clipIgnoringUnloadedChunks(
            Level level,
            Vec3 from,
            Vec3 to,
            ClipContext.Block blockMode,
            ClipContext.Fluid fluidMode,
            CollisionContext collisionContext
    ) {
        return clipIgnoringUnloadedChunks(level, from, to, blockMode, fluidMode, collisionContext, NO_CONTEXT_CONFIGURATION);
    }

    public static BlockHitResult clipIgnoringUnloadedChunks(
            Level level,
            Vec3 from,
            Vec3 to,
            ClipContext.Block blockMode,
            ClipContext.Fluid fluidMode,
            CollisionContext collisionContext,
            Consumer<ClipContext> contextConfiguration
    ) {
        if (from.equals(to)) {
            return miss(from, to);
        }

        if (level instanceof net.minecraft.server.level.ServerLevel server
                && com.kodu16.vsie.foundation.projectile.SpaceProjectileTerrain.isSpace(level)) {
            // Empty host chunks must not hide loaded Sable plots from sensors or muzzle checks.
            return clipSpace(server, from, to, blockMode, fluidMode, collisionContext, contextConfiguration);
        }

        double dx = to.x - from.x;
        double dz = to.z - from.z;
        int chunkX = SectionPos.blockToSectionCoord(Mth.floor(from.x));
        int chunkZ = SectionPos.blockToSectionCoord(Mth.floor(from.z));

        if (Math.abs(dx) < 1.0E-10D && Math.abs(dz) < 1.0E-10D) {
            return clipChunkSegmentIfLoaded(level, chunkX, chunkZ, from, to, blockMode, fluidMode, collisionContext, contextConfiguration);
        }

        int stepX = dx > 0.0D ? 1 : dx < 0.0D ? -1 : 0;
        int stepZ = dz > 0.0D ? 1 : dz < 0.0D ? -1 : 0;
        double nextX = stepX == 0 ? Double.POSITIVE_INFINITY : firstChunkBoundaryT(from.x, dx, chunkX, stepX);
        double nextZ = stepZ == 0 ? Double.POSITIVE_INFINITY : firstChunkBoundaryT(from.z, dz, chunkZ, stepZ);
        double deltaX = stepX == 0 ? Double.POSITIVE_INFINITY : 16.0D / Math.abs(dx);
        double deltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : 16.0D / Math.abs(dz);
        double segmentStart = 0.0D;

        while (segmentStart <= 1.0D) {
            double segmentEnd = Math.min(1.0D, Math.min(nextX, nextZ));
            BlockHitResult hit = clipChunkSegmentIfLoaded(
                    level,
                    chunkX,
                    chunkZ,
                    from.lerp(to, segmentStart),
                    from.lerp(to, segmentEnd),
                    blockMode,
                    fluidMode,
                    collisionContext,
                    contextConfiguration
            );
            if (hit.getType() == HitResult.Type.BLOCK) {
                return hit;
            }
            if (segmentEnd >= 1.0D) {
                break;
            }

            // Step both axes when the ray exits through a chunk corner.
            boolean advanceX = nextX <= nextZ;
            boolean advanceZ = nextZ <= nextX;
            if (advanceX) {
                chunkX += stepX;
                nextX += deltaX;
            }
            if (advanceZ) {
                chunkZ += stepZ;
                nextZ += deltaZ;
            }
            segmentStart = segmentEnd;
        }

        return miss(from, to);
    }

    private static BlockHitResult clipChunkSegmentIfLoaded(
            Level level,
            int chunkX,
            int chunkZ,
            Vec3 from,
            Vec3 to,
            ClipContext.Block blockMode,
            ClipContext.Fluid fluidMode,
            CollisionContext collisionContext,
            Consumer<ClipContext> contextConfiguration
    ) {
        if (!level.getChunkSource().hasChunk(chunkX, chunkZ)) {
            return miss(from, to);
        }

        ClipContext context = new ClipContext(from, to, blockMode, fluidMode, collisionContext);
        // Keep caller-specific clip context metadata, such as Sable's ignored sublevel.
        contextConfiguration.accept(context);
        return level.clip(context);
    }

    /** Share the terrain mask across long beams and compare against moving plots in world coordinates. */
    public static BlockHitResult clipBeam(Level level, Vec3 from, Vec3 to, ClipContext.Block mode,
            ClipContext.Fluid fluids, CollisionContext collision, Consumer<ClipContext> configure) {
        if (from.equals(to)) return miss(from,to);
        if (level instanceof net.minecraft.server.level.ServerLevel server)
            return clipWithPlots(server,from,to,mode,fluids,collision,configure,true);
        return clipIgnoringUnloadedChunks(level,from,to,mode,fluids,collision,configure);
    }

    /** Clip only loaded plot chunks; native world clip may reproject endpoints and lose its flags. */
    private static BlockHitResult clipSpace(net.minecraft.server.level.ServerLevel level, Vec3 from, Vec3 to,
            ClipContext.Block blockMode, ClipContext.Fluid fluidMode, CollisionContext collision,
            Consumer<ClipContext> configure) {
        return clipWithPlots(level,from,to,blockMode,fluidMode,collision,configure,false);
    }

    private static BlockHitResult clipWithPlots(net.minecraft.server.level.ServerLevel level, Vec3 from, Vec3 to,
            ClipContext.Block blockMode, ClipContext.Fluid fluidMode, CollisionContext collision,
            Consumer<ClipContext> configure, boolean beam) {
        ClipContext policy = new ClipContext(from,to,blockMode,fluidMode,collision);
        configure.accept(policy);
        var extension = (dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension)(Object)policy;
        BlockHitResult best = extension.sable$isIgnoreMainLevel() ? miss(from,to)
                : com.kodu16.vsie.foundation.projectile.SpaceProjectileTerrain.clip(level,from,to,
                        beam ? policy : null,beam && fluidMode != ClipContext.Fluid.NONE);
        double nearest = best.getType() == HitResult.Type.MISS ? Double.POSITIVE_INFINITY
                : from.distanceToSqr(best.getLocation());
        var container = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level);
        if (container == null) return best;
        for (var ship : container.getAllSubLevels()) {
            if (ship.isRemoved() || ship == extension.sable$getIgnoredSubLevel()
                    || extension.sable$getSubLevelIgnoring() != null && extension.sable$getSubLevelIgnoring().test(ship)) continue;
            var world = ship.boundingBox();
            var worldBox = new net.minecraft.world.phys.AABB(world.minX(),world.minY(),world.minZ(),world.maxX(),world.maxY(),world.maxZ());
            if (!worldBox.contains(from) && worldBox.clip(from,to).isEmpty()) continue;
            var a = ship.logicalPose().transformPositionInverse(new org.joml.Vector3d(from.x,from.y,from.z),new org.joml.Vector3d());
            var z = ship.logicalPose().transformPositionInverse(new org.joml.Vector3d(to.x,to.y,to.z),new org.joml.Vector3d());
            Vec3 localFrom = new Vec3(a.x,a.y,a.z), localTo = new Vec3(z.x,z.y,z.z);
            var bounds = ship.getPlot().getBoundingBox();
            var box = new net.minecraft.world.phys.AABB(bounds.minX(),bounds.minY(),bounds.minZ(),bounds.maxX()+1.0,bounds.maxY()+1.0,bounds.maxZ()+1.0).inflate(1E-5);
            Vec3 entry = box.contains(localFrom) ? localFrom : box.clip(localFrom,localTo).orElse(null);
            Vec3 exit = box.contains(localTo) ? localTo : box.clip(localTo,localFrom).orElse(null);
            if (entry == null || exit == null) continue;
            ClipContext context = new ClipContext(entry,exit,blockMode,fluidMode,collision);
            // Bounded local traversal reads getChunkNow only; missing plot storage stays transparent.
            BlockHitResult hit = net.minecraft.world.level.BlockGetter.traverseBlocks(entry,exit,context,(ray,pos) -> {
                var chunk = level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
                if (chunk == null) return null;
                var state = chunk.getBlockState(pos);
                var solid = ray.getBlockShape(state,level,pos).clip(entry,exit,pos);
                var fluid = ray.getFluidShape(chunk.getFluidState(pos),level,pos).clip(entry,exit,pos);
                if (solid == null) return fluid;
                return fluid == null || entry.distanceToSqr(solid.getLocation()) <= entry.distanceToSqr(fluid.getLocation()) ? solid : fluid;
            }, ray -> miss(entry,exit));
            if (hit.getType() == HitResult.Type.MISS) continue;
            Vec3 point = ship.logicalPose().transformPosition(hit.getLocation());
            double distance = from.distanceToSqr(point);
            if (distance < nearest) { nearest = distance; best = beam
                    ? new BlockHitResult(point,hit.getDirection(),hit.getBlockPos().immutable(),hit.isInside()) : hit; }
        }
        return best;
    }

    private static double firstChunkBoundaryT(double start, double delta, int chunk, int step) {
        double boundary = step > 0 ? (chunk + 1) * 16.0D : chunk * 16.0D;
        return (boundary - start) / delta;
    }

    private static BlockHitResult miss(Vec3 from, Vec3 to) {
        Vec3 direction = from.subtract(to);
        return BlockHitResult.miss(to, Direction.getNearest(direction.x, direction.y, direction.z), BlockPos.containing(to));
    }
}
