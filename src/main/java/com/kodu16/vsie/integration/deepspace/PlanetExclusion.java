package com.kodu16.vsie.integration.deepspace;

import com.kodu16.vsie.foundation.ServerShipUtils;
import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.lang.reflect.Method;
import java.util.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Shared whole-hull planet exclusion for every autonomous controller, including attack skills. */
public final class PlanetExclusion {
    public static final double MARGIN=100;
    private record Api(Method planets,Method bounds,Method wormhole) { }
    private record Snapshot(long tick,List<AABB> boxes) { }
    private static final Map<ServerLevel,Snapshot> CACHE=new WeakHashMap<>();
    private static final Map<ServerLevel,Map<UUID,Escape>> ESCAPES=new WeakHashMap<>();
    private static Api api;
    private static boolean attempted;
    private static boolean reported;
    private static final class Escape {
        final Vector3d direction;
        final double speed;
        Escape(Vector3d direction,double speed) {this.direction=direction;this.speed=speed;}
    }
    private PlanetExclusion() { }

    /** Returns the renderer's scaled planet cubes, expanded on all axes by exactly 100 blocks. */
    public static List<AABB> forbiddenBounds(ServerLevel level) {
        Snapshot previous=CACHE.get(level);
        if (previous!=null && previous.tick==level.getGameTime()) return previous.boxes;
        if (!attempted) {
            attempted=true;
            if (net.neoforged.fml.ModList.get().isLoaded("deepspace")) try {
                var registry=Class.forName("world.landfall.deepspace.planet.PlanetRegistry");
                var planet=Class.forName("world.landfall.deepspace.planet.Planet");
                api=new Api(registry.getMethod("getPlanetsForGalaxy",ResourceKey.class),
                        planet.getMethod("getModelBounds"),planet.getMethod("isWormhole"));
            } catch (ReflectiveOperationException exception) { report(exception); }
        }
        var boxes=new ArrayList<AABB>();
        if (api!=null) try {
            for (Object planet:(Collection<?>)api.planets.invoke(null,level.dimension()))
                if (!(boolean)api.wormhole.invoke(planet)) boxes.add(((AABB)api.bounds.invoke(planet)).inflate(MARGIN));
        } catch (ReflectiveOperationException exception) { report(exception); }
        var result=List.copyOf(boxes);
        CACHE.put(level,new Snapshot(level.getGameTime(),result));
        return result;
    }
    private static void report(Exception exception) {
        if (!reported) {reported=true;LogUtils.getLogger().warn("Cannot read DeepSpace planet exclusion bounds",exception);}
    }
    private static AABB hull(ServerSubLevel ship) {
        var b=ship.boundingBox();
        return new AABB(b.minX(),b.minY(),b.minZ(),b.maxX(),b.maxY(),b.maxZ());
    }
    private static boolean touches(AABB a,AABB b) {
        return a.minX<=b.maxX && a.maxX>=b.minX && a.minY<=b.maxY && a.maxY>=b.minY && a.minZ<=b.maxZ && a.maxZ>=b.minZ;
    }

    /** Reverse before the next physics step can cross the buffer, retaining one escape heading until clear. */
    public static boolean enforce(ServerSubLevel ship,Vector3dc localForward) {
        return enforce(ship,localForward,null);
    }

    /** Recheck the velocity an AI impulse is about to submit, including skill acceleration. */
    public static boolean enforce(ServerSubLevel ship,Vector3dc localForward,Vector3dc requestedVelocity) {
        if (ship.isRemoved()) return false;
        var level=ship.getLevel();
        var body=RigidBodyHandle.of(ship);
        if (body==null || !body.isValid()) return false;
        var current=body.getLinearVelocity(new Vector3d());
        if (!current.isFinite()) return false;
        AABB bounds=hull(ship);
        Vector3dc predicted=requestedVelocity==null ? current : requestedVelocity;
        if (!Double.isFinite(predicted.x()) || !Double.isFinite(predicted.y()) || !Double.isFinite(predicted.z())) return false;
        var omega=body.getAngularVelocity(new Vector3d());
        double radius=Math.sqrt(Math.pow(bounds.maxX-bounds.minX,2)+Math.pow(bounds.maxY-bounds.minY,2)
                +Math.pow(bounds.maxZ-bounds.minZ,2))*.5;
        double rotationReach=omega.isFinite() ? Math.min(2,omega.length()*.1)*radius : 0;
        AABB sweep=bounds.expandTowards(predicted.x()*.1,predicted.y()*.1,predicted.z()*.1).inflate(rotationReach);
        AABB threat=null;
        for (var forbidden:forbiddenBounds(level))
            if (touches(sweep,forbidden)) {threat=forbidden;break;}
        var states=ESCAPES.computeIfAbsent(level,key -> new HashMap<>());
        var escape=states.get(ship.getUniqueId());
        var forward=ship.logicalPose().orientation().transform(new Vector3d(localForward)).normalize();
        if (threat==null && escape==null) return false;
        if (escape==null) {
            Vector3d outward=outward(bounds,threat);
            Vector3d reversed=current.lengthSquared()>1e-8 ? new Vector3d(current).negate().normalize()
                    : new Vector3d(forward).negate();
            // If already overlapping a cube, the nearest outward face takes priority over another inward heading.
            if (reversed.dot(outward)<=.05) reversed.set(outward);
            escape=new Escape(reversed,Math.max(10,current.length()));
            states.put(ship.getUniqueId(),escape);
            LogUtils.getLogger().info("[AeroIE PlanetGuard] event=TURN_AWAY ship={} position={} velocity={} direction={}",
                    ship.getUniqueId(),ship.logicalPose().position(),current,reversed);
        }
        double dot=Math.clamp(forward.dot(escape.direction),-1,1);
        if (threat==null && dot>.98) {states.remove(ship.getUniqueId());return false;}
        Vector3d axis=forward.cross(escape.direction,new Vector3d());
        double angle=Math.acos(dot);
        if (axis.lengthSquared()<1e-8 && dot<0) {
            // A horizontal U-turn keeps the ship upright instead of pitching it upside down.
            axis.set(Math.abs(forward.y)<.9 ? new Vector3d(0,1,0) : new Vector3d(1,0,0));
        }
        var angular=axis.lengthSquared()<1e-8 ? new Vector3d() : axis.normalize().mul(Math.min(Math.PI,angle*4));
        // Emergency reversal bypasses ordinary thrust/acceleration limits, then guides the nose outward.
        body.addLinearAndAngularVelocity(new Vector3d(escape.direction).mul(escape.speed).sub(current),
                angular.sub(body.getAngularVelocity(new Vector3d())));
        return true;
    }

    private static Vector3d outward(AABB hull,AABB zone) {
        double[] distance={Math.abs(hull.maxX-zone.minX),Math.abs(zone.maxX-hull.minX),
                Math.abs(hull.maxY-zone.minY),Math.abs(zone.maxY-hull.minY),
                Math.abs(hull.maxZ-zone.minZ),Math.abs(zone.maxZ-hull.minZ)};
        int face=0;
        for(int i=1;i<6;i++) if(distance[i]<distance[face]) face=i;
        return new Vector3d().setComponent(face/2,face%2==0 ? -1 : 1);
    }
}

