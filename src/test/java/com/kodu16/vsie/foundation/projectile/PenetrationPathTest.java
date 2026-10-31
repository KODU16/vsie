package com.kodu16.vsie.foundation.projectile;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import java.util.HashSet;
import java.util.Set;
import java.util.SplittableRandom;
import static org.junit.jupiter.api.Assertions.*;

/** Pure geometry regressions for gap-free, duplicate-free, instantaneous penetration. */
class PenetrationPathTest {
    private record Cell(int x,int y,int z) {}
    private Set<Cell> cells(Vector3d from, Vector3d to, double radius, Vector3d scale, PenetrationPath.Bounds bounds) {
        var result=new HashSet<Cell>();
        PenetrationPath.visit(from,to,radius,scale,bounds,(x,y,z) -> assertTrue(result.add(new Cell(x,y,z)),"duplicate voxel"));
        return result;
    }

    @Test void durationIsFullDistanceFromExactContactNotRemainingLifetime() {
        Vector3d contact=new Vector3d(12.125,80.75,-16.25),velocity=new Vector3d(60,0,0);
        assertEquals(new Vector3d(612.125,80.75,-16.25),PenetrationPath.end(contact,velocity,10));
        assertEquals(new Vector3d(12.125,80.75,-16.25),contact);
        assertEquals(contact,PenetrationPath.end(contact,velocity,0));
        var path=cells(contact,PenetrationPath.end(contact,velocity,10),0,new Vector3d(1),
                new PenetrationPath.Bounds(-1000,0,-1000,1000,255,1000));
        for (int x=12;x<=612;x++) assertTrue(path.contains(new Cell(x,80,-17)),"missing x="+x);
        assertFalse(path.contains(new Cell(11,80,-17)));
        assertFalse(path.contains(new Cell(613,80,-17)));
    }

    @Test void reverseContactDoesNotDestroyTheBoxBehindTheStartingFace() {
        var path=cells(new Vector3d(100,.5,.5),new Vector3d(40,.5,.5),0,new Vector3d(1),
                new PenetrationPath.Bounds(-200,-10,-10,200,10,10));
        assertFalse(path.contains(new Cell(100,0,0)));
        for (int x=40;x<100;x++) assertTrue(path.contains(new Cell(x,0,0)));
    }

    @Test void diagonalSweepsGrowWithPathLengthNotEnclosingCubeVolume() {
        var path=cells(new Vector3d(.25),new Vector3d(1000.25),1,new Vector3d(1),
                new PenetrationPath.Bounds(-2,-2,-2,1002,1002,1002));
        for (int x=0;x<=1000;x++) assertTrue(path.contains(new Cell(x,x,x)));
        assertTrue(path.size()<30000,"Should not enumerate the billion-voxel enclosing cube");
    }

    @Test void scaledCapsuleMatchesIndependentConvexDistanceOracle() {
        var random=new SplittableRandom(20261014);
        Vector3d scale=new Vector3d(2,.5,3);
        for (int trial=0;trial<30;trial++) {
            Vector3d a=new Vector3d(random.nextDouble(-2,2),random.nextDouble(-2,2),random.nextDouble(-2,2));
            Vector3d b=new Vector3d(random.nextDouble(-2,2),random.nextDouble(-2,2),random.nextDouble(-2,2));
            double radius=random.nextDouble(.1,1.5);
            var actual=cells(a,b,radius,scale,new PenetrationPath.Bounds(-4,-4,-4,4,4,4));
            for (int x=-4;x<=4;x++) for (int y=-4;y<=4;y++) for (int z=-4;z<=4;z++) {
                Cell cell=new Cell(x,y,z);
                double lo=0,hi=1;
                // Independent convex minimization, not the production piecewise-quadratic algorithm.
                for (int i=0;i<70;i++) {
                    double u=lo+(hi-lo)/3,v=hi-(hi-lo)/3;
                    if (distance(a,b,scale,cell,u)<distance(a,b,scale,cell,v)) hi=v; else lo=u;
                }
                double d=Math.min(distance(a,b,scale,cell,0),Math.min(distance(a,b,scale,cell,1),distance(a,b,scale,cell,(lo+hi)/2)));
                assertEquals(d<=radius*radius,actual.contains(cell),"trial="+trial+", cell="+cell);
            }
        }
    }

    private double distance(Vector3d a,Vector3d b,Vector3d scale,Cell cell,double t) {
        double sum=0;
        for (int axis=0;axis<3;axis++) {
            double p=a.get(axis)+(b.get(axis)-a.get(axis))*t;
            int min=axis==0 ? cell.x : axis==1 ? cell.y : cell.z;
            double d=(p<min ? min-p : p>min+1 ? p-min-1 : 0)*scale.get(axis);
            sum+=d*d;
        }
        return sum;
    }
}
