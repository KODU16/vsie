package com.kodu16.vsie.foundation.projectile;

import com.kodu16.vsie.foundation.ServerShipUtils;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/** One synchronous, dropless terrain sweep. It never creates explosions, chunk tickets or surviving rounds. */
public final class PenetrationBlockDamage {
    private PenetrationBlockDamage() {}
    private record Target(Vector3d from, Vector3d to, Vector3d scale, PenetrationPath.Bounds bounds) {}

    /** Custom rounds supply an already rounded range, without reducing fractional seconds to integer ticks. */
    public static void destroyDistance(ServerLevel level, Vec3 contact, Vec3 direction, double distance, BlockPos directHit) {
        if (!Double.isFinite(distance) || distance < 1 || direction.lengthSqr() < 1E-12) return;
        destroy(level, contact, direction.normalize().scale(distance), 1, 0.0D, directHit);
    }

    public static void destroy(ServerLevel level, Vec3 contact, Vec3 velocityPerTick, int durationTicks,
                               double radius, BlockPos directHit) {
        Vector3d from=new Vector3d(contact.x,contact.y,contact.z);
        Vector3d to=PenetrationPath.end(from,new Vector3d(velocityPerTick.x,velocityPerTick.y,velocityPerTick.z),durationTicks);
        // Penetration is another destructive sweep, possibly much longer than the incoming flight tick.
        // Resolve its shield contact before rasterizing any block, so armor outside a shield cannot bypass it.
        Vec3 displacement=new Vec3(to.x-from.x,to.y-from.y,to.z-from.z);
        var shield=com.kodu16.vsie.content.shield.ShieldPreflight.intercept(level,contact,displacement);
        if (shield!=null) {
            double length=displacement.length();
            double allowed=Math.max(0.0D,contact.distanceTo(shield.point())-1.0E-4D);
            if (length<=1.0E-12D || allowed<=1.0E-6D) return;
            Vec3 end=contact.add(displacement.scale(Math.min(1.0D,allowed/length)));
            to.set(end.x,end.y,end.z);
        }
        var targets=new ArrayList<Target>();
        if (SpaceProjectileTerrain.isSpace(level)) {
            // Penetration also skips default galaxy terrain, while every intersected Sable plot is retained below.
            for (long packed : level.getForcedChunks()) {
                int x = (int) packed, z = (int) (packed >> 32);
                targets.add(new Target(from, to, new Vector3d(1), new PenetrationPath.Bounds(
                        x * 16, level.getMinBuildHeight(), z * 16, x * 16 + 15, level.getMaxBuildHeight() - 1, z * 16 + 15)));
            }
        } else targets.add(new Target(from,to,new Vector3d(1),new PenetrationPath.Bounds(
                -30000000,level.getMinBuildHeight(),-30000000,29999999,level.getMaxBuildHeight()-1,29999999)));
        var container=SubLevelContainer.getContainer(level);
        if (container != null) for (var ship : container.getAllSubLevels()) {
            if (ship.isRemoved()) continue;
            var box=ship.getPlot().getBoundingBox();
            if (box == null) continue;
            // Snapshot every ship's inverse endpoints before destructive callbacks can move/remove a ship.
            var pose=ship.logicalPose();
            Vector3d localFrom=pose.transformPositionInverse(from,new Vector3d());
            Vector3d localTo=pose.transformPositionInverse(to,new Vector3d());
            Vector3d scale=new Vector3d(pose.scale());
            // Reject unrelated ships before rasterizing any plot voxels.
            if (Double.isNaN(SegmentHitMath.entry(localFrom.x,localFrom.y,localFrom.z,localTo.x,localTo.y,localTo.z,
                    box.minX()-radius/scale.x,box.minY()-radius/scale.y,box.minZ()-radius/scale.z,
                    box.maxX()+1+radius/scale.x,box.maxY()+1+radius/scale.y,box.maxZ()+1+radius/scale.z))) continue;
            targets.add(new Target(localFrom,localTo,scale,
                    new PenetrationPath.Bounds(box.minX(),box.minY(),box.minZ(),box.maxX(),box.maxY(),box.maxZ())));
        }
        try (var guard=ProjectileWorldQueryGuard.enter(level);
             var drops=DroplessImpactScope.enter();
             var cache=TerrainCollisionCache.batchEdits(level)) {
            // Retain the exact hit block even when inverse-transform rounding places contact on its adjacent face.
            if (directHit != null) remove(level,directHit);
            BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
            for (var target : targets) PenetrationPath.visit(target.from,target.to,radius,target.scale,target.bounds,
                    (x,y,z) -> remove(level,pos.set(x,y,z)));
        }
    }

    private static void remove(ServerLevel level, BlockPos pos) {
        if (level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4) == null) return;
        // Match the existing safe impact neighborhood: block callbacks must not synchronously fetch terrain neighbors.
        if (ServerShipUtils.getSubLevelAtBlockPos(level,pos) == null) {
            for (int x=(pos.getX()-2)>>4;x<=(pos.getX()+2)>>4;x++)
                for (int z=(pos.getZ()-2)>>4;z<=(pos.getZ()+2)>>4;z++)
                    if (level.getChunkSource().getChunkNow(x,z) == null) return;
        }
        var state=level.getBlockState(pos);
        if (state.isAir() || state.getDestroySpeed(level,pos) < 0) return;
        // Keep block-entity/physics/cache removal callbacks; no per-block loot, TNT or particle events.
        level.setBlock(pos,state.getFluidState().createLegacyBlock(),3);
    }
}
