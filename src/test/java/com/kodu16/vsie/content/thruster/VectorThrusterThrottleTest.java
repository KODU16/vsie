package com.kodu16.vsie.content.thruster;

import com.kodu16.vsie.content.vectorthruster.VectorThrusterThrottle;
import org.joml.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Exercises actual force-demand and angular-impulse inputs without starting Minecraft. */
class VectorThrusterThrottleTest {
    private double demand(Vector3d force, Vector3d torque, Vector3d lever, double limit) {
        return VectorThrusterThrottle.calculate(force, torque, lever, new Quaterniond(),
                new Vector3d(1), new Matrix3d(), 200000, 800000, limit);
    }

    @Test void translationRetainsPilotFractionAcrossSameFacingEngines() {
        assertEquals(.7, demand(new Vector3d(0,560000,0),new Vector3d(),new Vector3d(10,0,0),1),1E-12);
    }

    @Test void angularUtilizationDoesNotShrinkWithImpulseStepOrLeverLength() {
        for (double impulse : new double[]{.01,1,100,10000}) {
            for (double arm : new double[]{1,10,100}) {
                assertEquals(1, demand(new Vector3d(),new Vector3d(0,0,impulse),new Vector3d(arm,0,0),1),1E-12);
            }
        }
    }

    @Test void respectsTorqueLimitAndCannotFireForOppositeTorqueOrZeroLever() {
        assertEquals(.3,demand(new Vector3d(),new Vector3d(0,0,1),new Vector3d(10,0,0),.3),1E-12);
        assertEquals(0,demand(new Vector3d(),new Vector3d(0,0,-1),new Vector3d(10,0,0),1),1E-12);
        assertEquals(0,demand(new Vector3d(),new Vector3d(0,0,1),new Vector3d(),1),1E-12);
    }

    @Test void translationAndRotationCombineWithoutExceedingFullThrottle() {
        assertEquals(.8,demand(new Vector3d(0,400000,0),new Vector3d(0,0,1),new Vector3d(10,0,0),.3),1E-12);
        assertEquals(1,demand(new Vector3d(0,800000,0),new Vector3d(0,0,1),new Vector3d(10,0,0),1),1E-12);
    }

    @Test void allFacingsAndScaledRotatedShipsPreserveUtilization() {
        Quaterniond rotation = new Quaterniond().rotateXYZ(.7,-1.2,.3);
        Vector3d scale = new Vector3d(2,.5,3);
        for (int[] facing : new int[][]{{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}}) {
            Matrix3d basis = com.kodu16.vsie.content.vectorthruster.VectorThrusterAim
                    .installationBasis(facing[0],facing[1],facing[2]);
            Vector3d axis = rotation.transform(basis.transform(new Vector3d(0,1,0)).mul(scale)).normalize();
            Vector3d lever = new Vector3d(3,4,5);
            Vector3d torque = rotation.transform(new Vector3d(lever).mul(scale)).cross(axis).normalize();
            assertEquals(.75,VectorThrusterThrottle.calculate(new Vector3d(axis).mul(400000),torque,lever,
                    rotation,scale,basis,200000,800000,.25),1E-12);
            // Inputs must remain snapshots; neither the rotation nor torque may be mutated by the calculation.
            assertEquals(1,torque.length(),1E-12);
        }
    }

    @Test void invalidDemandsStayIdleAndForceLimitDoesNotDisableTorqueAuthority() {
        assertEquals(0,demand(new Vector3d(Double.NaN,0,0),new Vector3d(),new Vector3d(),1));
        assertEquals(0,demand(new Vector3d(),new Vector3d(0,Double.POSITIVE_INFINITY,0),new Vector3d(1,0,0),1));
        assertEquals(.4,VectorThrusterThrottle.calculate(new Vector3d(),new Vector3d(0,0,1),new Vector3d(10,0,0),
                new Quaterniond(),new Vector3d(1),new Matrix3d(),0,0,.4),1E-12);
    }
}
