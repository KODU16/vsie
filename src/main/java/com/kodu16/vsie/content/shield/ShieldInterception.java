package com.kodu16.vsie.content.shield;

import com.kodu16.vsie.foundation.ServerShipUtils;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import rbasamoyai.ritchiesprojectilelib.RPLTags;

/** Native and managed projectiles share the same current-to-next-tick sphere-entry calculation. */
public final class ShieldInterception {
    private ShieldInterception() {}
    public record Hit(Vec3 point,Vec3 normal) {}
    public record Motion(Vec3 position,Vec3 velocity) {}
    public static boolean isCandidate(Entity entity) {
        // Include projectile subclasses/tags, not cargo, control seats or living entities.
        return !entity.isRemoved() && (entity instanceof Projectile || entity.getType().is(EntityTypeTags.IMPACT_PROJECTILES)
                || entity.getType().is(RPLTags.PRECISE_MOTION));
    }
    public static Motion worldMotion(Entity entity) {
        Vec3 p=entity.position(),v=entity.getDeltaMovement();
        SubLevel ship=ServerShipUtils.getSubLevelAtBlockPos(entity.level(),entity.blockPosition());
        if (ship != null) {
            p=ship.logicalPose().transformPosition(p);
            v=ship.logicalPose().transformNormal(v).add(centerMovement(ship,p));
        }
        return new Motion(p,v);
    }
    /** Recover a completed entry even if steering/current velocity now points away from the center. */
    public static Hit findRecentHit(Entity entity,Motion current,Vec3 center,Vec3 centerMovement,double radius) {
        if (entity.tickCount<=0) return null; // Freshly spawned entities have no trustworthy previous-tick position yet.
        Vec3 previous=new Vec3(entity.xOld,entity.yOld,entity.zOld);
        SubLevel ship=ServerShipUtils.getSubLevelAtBlockPos(entity.level(),entity.blockPosition());
        if (ship!=null) previous=ship.logicalPose().transformPosition(previous);
        Vec3 traversed=current.position.subtract(previous);
        if (traversed.lengthSqr()<1E-16) return null;
        return findHit(previous,traversed,center.subtract(centerMovement),centerMovement,radius);
    }
    /** Bounding-box center differs from center of mass: include the rigid body's angular point velocity. */
    public static Vec3 centerMovement(SubLevel ship,Vec3 point) {
        if (!(ship instanceof ServerSubLevel server)) return Vec3.ZERO;
        RigidBodyHandle handle=RigidBodyHandle.of(server);
        if (handle == null || !handle.isValid()) return Vec3.ZERO;
        Vector3d velocity=handle.getLinearVelocity(new Vector3d());
        Vec3 com=ServerShipUtils.getCenterOfMassWorld(server);
        if (com != null) velocity.add(handle.getAngularVelocity(new Vector3d()).cross(new Vector3d(point.x-com.x,point.y-com.y,point.z-com.z)));
        return new Vec3(velocity.x/20,velocity.y/20,velocity.z/20);
    }
    public static Hit findHit(Entity entity,Vec3 center,double radius) {
        if (!isCandidate(entity)) return null;
        Motion motion=worldMotion(entity);
        return findHit(motion.position,motion.velocity,center,Vec3.ZERO,radius);
    }
    public static Hit findHit(Vec3 position,Vec3 movement,Vec3 center,double radius) {
        return findHit(position,movement,center,Vec3.ZERO,radius);
    }
    public static Hit findHit(Vec3 position,Vec3 movement,Vec3 center,Vec3 centerMovement,double radius) {
        var hit=ShieldSweepMath.predict(position.x,position.y,position.z,movement.x,movement.y,movement.z,
                center.x,center.y,center.z,centerMovement.x,centerMovement.y,centerMovement.z,radius);
        return hit == null ? null : new Hit(new Vec3(hit.x(),hit.y(),hit.z()),new Vec3(hit.nx(),hit.ny(),hit.nz()));
    }
}
