package com.kodu16.vsie.integration.spawner;

import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.network.fx.FxPositionS2CPacket;
import com.kodu16.vsie.registries.ModNetworking;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** Optional reflective hook lets SableSpawner signal entries without a compile-time AeroIE dependency. */
public final class SpawnArrivalFxBridge {
    private SpawnArrivalFxBridge() { }

    /** Pre-entry packets use the reserved plan and never need a live ship or loaded terrain chunk. */
    public static void prepare(Object world,double x,double y,double z,double dx,double dy,double dz,
                               double diagonal,boolean friendly) {
        if (world instanceof ServerLevel level)
            send(level,new Vec3(x,y,z),new Vector3d(dx,dy,dz),(float)(diagonal/10.0D),friendly,true);
    }

    private static void send(ServerLevel level,Vec3 center,Vector3d forward,float scale,boolean friendly,boolean beam) {
        if (!Float.isFinite(scale) || scale<=0) return;
        if (!Double.isFinite(forward.lengthSquared()) || forward.lengthSquared()<1E-12) forward.set(0,0,1);
        forward.normalize();
        var rotation=new Quaternionf().rotationTo(0,0,1,(float)forward.x,(float)forward.y,(float)forward.z);
        String path="spawn_entry_"+(beam?"beam_":"ring_")+(friendly?"friendly":"enemy");
        var packet=new FxPositionS2CPacket(ResourceLocation.fromNamespaceAndPath("vsie",path),
                center.x,center.y,center.z,rotation,new Vector3f(scale),true,true);
        // Same-dimension delivery prevents the effect appearing at matching coordinates in another world.
        for (var player:level.players()) ModNetworking.sendToPlayer(packet,player);
    }


    /** Plays the normal enemy destruction flash for a friendly hull without leaving a wreck marker. */
    public static void destroyFriendly(Object levelObject,Object shipObject) {
        if (!(levelObject instanceof ServerLevel level) || !(shipObject instanceof ServerSubLevel ship)
                || level.isClientSide || ship.isRemoved()) return;
        SpawnerDestructionCompat.retireShip(ship);
        com.kodu16.vsie.network.fx.EnemyDestructionS2CPacket.send(ship,false);
    }

    public static void play(Object levelObject,Object shipObject,boolean friendly) {
        if (!(levelObject instanceof ServerLevel level) || !(shipObject instanceof ServerSubLevel ship)
                || level.isClientSide || ship.isRemoved()) return;
        Vec3 center=ServerShipUtils.getStructureCenterWorld(ship);
        if (center==null) return;
        var bounds=ship.getPlot().getBoundingBox();
        double sx=(double)bounds.maxX()-bounds.minX()+1.0D;
        double sy=(double)bounds.maxY()-bounds.minY()+1.0D;
        double sz=(double)bounds.maxZ()-bounds.minZ()+1.0D;
        float scale=(float)(Math.sqrt(sx*sx+sy*sy+sz*sz)/10.0D);
        Vector3d forward=ship.logicalPose().orientation().transform(new Vector3d(0,0,1)).normalize();
        if (forward.lengthSquared()<1.0E-12D) forward.set(0,0,1);
        // The shared sender uses the actual hull orientation for the arrival ring.
        send(level,center,forward,scale,friendly,false);
    }
}
