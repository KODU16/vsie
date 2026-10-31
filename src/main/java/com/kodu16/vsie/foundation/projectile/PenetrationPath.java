package com.kodu16.vsie.foundation.projectile;

import java.util.Arrays;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Continuous swept sphere, enumerated in disjoint voxel slices rather than tick-sized jumps. */
public final class PenetrationPath {
    private PenetrationPath() {}
    @FunctionalInterface public interface Visitor { void visit(int x, int y, int z); }
    public record Bounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {}

    public static Vector3d end(Vector3dc contact, Vector3dc velocityPerTick, int durationTicks) {
        // Speed is already blocks/tick. Duration controls range, never post-impact lifetime.
        if (!finite(contact) || !finite(velocityPerTick)) throw new IllegalArgumentException("Non-finite penetration path");
        return new Vector3d(velocityPerTick).mul(Math.max(0,durationTicks)).add(contact);
    }

    public static void visit(Vector3dc from, Vector3dc to, double radius, Vector3dc scale, Bounds bounds, Visitor visitor) {
        if (!finite(from) || !finite(to) || !finite(scale) || !Double.isFinite(radius) || radius < 0
                || scale.x() <= 0 || scale.y() <= 0 || scale.z() <= 0) return;
        double[] start = {from.x(),from.y(),from.z()}, delta = {to.x()-from.x(),to.y()-from.y(),to.z()-from.z()};
        double[] metric = {scale.x(),scale.y(),scale.z()}, reach = {radius/scale.x(),radius/scale.y(),radius/scale.z()};
        int[] low = {bounds.minX(),bounds.minY(),bounds.minZ()}, high = {bounds.maxX(),bounds.maxY(),bounds.maxZ()};
        int major = 0;
        for (int i=1;i<3;i++) if (Math.abs(delta[i]) > Math.abs(delta[major])) major = i;
        int u = (major+1)%3, v = (major+2)%3;
        int first = floorBound(Math.min(start[major],start[major]+delta[major])-reach[major],low[major],high[major]);
        int last = floorBound(Math.max(start[major],start[major]+delta[major])+reach[major],low[major],high[major]);
        double[] cuts = new double[8];
        int[] cell = new int[3];
        for (int slice=first;slice<=last;slice++) {
            double a=0,b=1;
            if (Math.abs(delta[major]) > 1E-12) {
                double t0=(slice-reach[major]-start[major])/delta[major];
                double t1=(slice+1.0+reach[major]-start[major])/delta[major];
                a=Math.max(0,Math.min(t0,t1)); b=Math.min(1,Math.max(t0,t1));
                if (a>b) continue;
            }
            int minU=floorBound(Math.min(start[u]+delta[u]*a,start[u]+delta[u]*b)-reach[u],low[u],high[u]);
            int maxU=floorBound(Math.max(start[u]+delta[u]*a,start[u]+delta[u]*b)+reach[u],low[u],high[u]);
            int minV=floorBound(Math.min(start[v]+delta[v]*a,start[v]+delta[v]*b)-reach[v],low[v],high[v]);
            int maxV=floorBound(Math.max(start[v]+delta[v]*a,start[v]+delta[v]*b)+reach[v],low[v],high[v]);
            cell[major]=slice;
            for (int i=minU;i<=maxU;i++) for (int j=minV;j<=maxV;j++) {
                cell[u]=i; cell[v]=j;
                // Each voxel belongs to exactly one major-axis slice: no huge deduplication set is needed.
                if (radius == 0) {
                    if (Double.isNaN(SegmentHitMath.forwardEntry(from.x(),from.y(),from.z(),to.x(),to.y(),to.z(),
                            cell[0],cell[1],cell[2],cell[0]+1.0,cell[1]+1.0,cell[2]+1.0))) continue;
                } else if (distanceSquared(start,delta,metric,cell,cuts) > radius*radius+1E-12) continue;
                visitor.visit(cell[0],cell[1],cell[2]);
            }
        }
    }

    // Clamp enumeration to world/plot bounds before iterating; never scan the diagonal path's enclosing volume.
    private static int floorBound(double value, int min, int max) {
        return (int)Math.max(min,Math.min(max,Math.floor(value)));
    }

    /** Exact segment-to-box distance in the ship's scaled metric; rotation preserves this distance. */
    private static double distanceSquared(double[] start, double[] delta, double[] scale, int[] cell, double[] cuts) {
        int count=2; cuts[0]=0; cuts[1]=1;
        for (int i=0;i<3;i++) if (Math.abs(delta[i]) > 1E-12) {
            for (int side=0;side<2;side++) {
                double t=(cell[i]+side-start[i])/delta[i];
                if (t>0 && t<1) cuts[count++]=t;
            }
        }
        Arrays.sort(cuts,0,count);
        double best=Double.POSITIVE_INFINITY;
        for (int interval=0;interval<count-1;interval++) {
            double a=cuts[interval],b=cuts[interval+1],mid=(a+b)*.5,aa=0,ab=0;
            for (int i=0;i<3;i++) {
                double p=start[i]+delta[i]*mid;
                double edge=p<cell[i] ? cell[i] : p>cell[i]+1.0 ? cell[i]+1.0 : p;
                if (edge == p) continue;
                double slope=delta[i]*scale[i],offset=(start[i]-edge)*scale[i];
                aa+=slope*slope; ab+=slope*offset;
            }
            double t=aa>0 ? Math.max(a,Math.min(b,-ab/aa)) : mid;
            double sum=0;
            for (int i=0;i<3;i++) {
                double p=start[i]+delta[i]*t;
                double d=(p<cell[i] ? cell[i]-p : p>cell[i]+1.0 ? p-cell[i]-1.0 : 0)*scale[i];
                sum+=d*d;
            }
            best=Math.min(best,sum);
        }
        return best;
    }

    private static boolean finite(Vector3dc vector) {
        return vector != null && Double.isFinite(vector.x()) && Double.isFinite(vector.y()) && Double.isFinite(vector.z());
    }
}
