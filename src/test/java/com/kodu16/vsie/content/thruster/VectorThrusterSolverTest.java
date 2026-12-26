package com.kodu16.vsie.content.thruster;

import com.kodu16.vsie.content.vectorthruster.VectorThrusterAim;
import com.kodu16.vsie.content.vectorthruster.VectorThrusterPose;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

/** Independent reconstruction of rendered directions, including rotated/scaled ships and elapsed-time steering. */
class VectorThrusterSolverTest {
    private static final int[][] FACINGS = {{0,-1,0},{0,1,0},{1,0,0},{-1,0,0},{0,0,1},{0,0,-1}};
    private Vector3d boneNozzle(double roll,double pitch) {
        // Reconstruct the renderer's bones independently of the shared jet-frame matrix.
        return new Matrix3d().rotateZ(roll).rotateY(Math.PI).rotateX(Math.PI-pitch).transform(new Vector3d(0,1,0));
    }

    @Test void allSixFacingsAndIndependentCornerStopsMatchTheRequestedWorldDirection() {
        var random = new Random(20261013);
        for (int[] facing : FACINGS) for (var scale : new Vector3d[]{new Vector3d(.5),new Vector3d(1),new Vector3d(2,.5,3)}) {
            var basis = VectorThrusterAim.installationBasis(facing[0],facing[1],facing[2]);
            for (int sample=0;sample<250;sample++) {
                double roll = Math.toRadians(sample == 0 ? 30 : random.nextDouble()*60-30);
                double pitch = Math.toRadians(sample == 0 ? 30 : random.nextDouble()*60-30);
                var rotation = new Quaterniond().rotationXYZ(random.nextDouble()*6,random.nextDouble()*6,random.nextDouble()*6);
                Vector3d requested = rotation.transform(basis.transform(boneNozzle(roll,pitch).negate()).mul(scale)).normalize(100);
                Vector3d lever = new Vector3d(3,-2,5);
                Vector3d worldLever = rotation.transform(new Vector3d(lever).mul(scale));
                Vector3d torque = sample == 0 ? new Vector3d() : new Vector3d(random.nextDouble()*20,random.nextDouble()*20,random.nextDouble()*20);
                // Independently build the world-space torque contribution, then require the full pipeline to invert it.
                Vector3d torqueForce = new Vector3d(torque).cross(worldLever).div(worldLever.lengthSquared());
                var aim = VectorThrusterAim.solve(new Vector3d(requested).sub(torqueForce),torque,lever,rotation,scale,basis);
                assertEquals(roll,aim.angles().roll(),1E-10);
                assertEquals(pitch,aim.angles().pitch(),1E-10);
                assertEquals(100,aim.projectedDemand(),1E-9);
                Vector3d rendered = rotation.transform(basis.transform(boneNozzle(aim.angles().roll(),aim.angles().pitch()).negate()).mul(scale)).normalize(100);
                assertTrue(requested.distance(rendered) < 1E-9);
            }
        }
    }

    @Test void torqueUsesMetricLeverArmAndPreservesItsSignOnScaledRotatedShips() {
        for (double size : new double[]{.25,1,4}) {
            var rotation = new Quaterniond().rotationXYZ(.4,1.3,-.7);
            var torque = rotation.transform(new Vector3d(0,0,5*size));
            var aim = VectorThrusterAim.solve(new Vector3d(),torque,new Vector3d(1,0,0),rotation,new Vector3d(size),new Matrix3d());
            assertEquals(0,aim.angles().roll(),1E-12); assertEquals(0,aim.angles().pitch(),1E-12);
            assertEquals(5,aim.projectedDemand(),1E-10);
        }
        var atCenter = VectorThrusterAim.solve(new Vector3d(),new Vector3d(0,0,5),new Vector3d(),
                new Quaterniond(),new Vector3d(1),new Matrix3d());
        assertEquals(0,atCenter.projectedDemand());
    }

    @Test void zeroReverseAndInvalidDemandsStayNeutralAndFinite() {
        for (Vector3d force : new Vector3d[]{new Vector3d(),new Vector3d(0,-100,0),new Vector3d(Double.NaN,0,0),new Vector3d(Double.POSITIVE_INFINITY,0,0)}) {
            var aim = VectorThrusterAim.solve(force,new Vector3d(),new Vector3d(1,0,0),new Quaterniond(),new Vector3d(1),new Matrix3d());
            assertEquals(0,aim.projectedDemand()); assertEquals(0,aim.angles().roll()); assertEquals(0,aim.angles().pitch());
        }
    }

    @Test void sameElapsedTimeProducesTheSamePoseFromTenToTwoFortyFps() {
        Vector3d expected = null;
        for (int frames : new int[]{1,2,3,6,24}) {
            var pose = new VectorThrusterPose(); pose.sample(0,0,0);
            for (int frame=1;frame<=frames;frame++) pose.sample(Math.toRadians(30),Math.toRadians(-25),2.0*frame/frames);
            var angles = pose.angles(); var emitted = boneNozzle(angles.roll(),angles.pitch());
            if (expected == null) expected = emitted;
            else assertTrue(expected.distance(emitted) < 1E-8);
        }
    }

    @Test void duplicatePausedAndShadowPassesCannotAdvanceTheSameTimestamp() {
        var pose = new VectorThrusterPose(); var initial = pose.sample(0,0,10);
        for (int i=0;i<100;i++) assertSame(initial,pose.sample(.5,.5,10));
        assertSame(initial,pose.sample(.5,.5,9.5));
        assertNotEquals(initial,pose.sample(.5,.5,10.25));
    }

    @Test void interpolationCannotLeaveEitherStopAndInstancesDoNotShareState() {
        var first = new VectorThrusterPose(); var other = new VectorThrusterPose();
        double stop = Math.toRadians(30);
        first.sample(-stop,stop,0); other.sample(0,0,0);
        for (int frame=1;frame<=240;frame++) {
            var angles = first.sample(stop,stop,frame/12.0);
            assertTrue(Math.abs(angles.roll()) <= stop+1E-12); assertTrue(Math.abs(angles.pitch()) <= stop+1E-12);
        }
        assertEquals(0,other.angles().roll()); assertEquals(0,other.angles().pitch());
        assertEquals(stop,first.angles().roll(),1E-10); assertEquals(stop,first.angles().pitch(),1E-10);
    }
}
