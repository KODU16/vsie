package com.kodu16.vsie.content.thruster;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

/** Locks down impulse units and the thrust/exhaust boundary at the actual producer and consumer. */
class ThrusterDemandUnitsTest {
    @Test void assistUtilizationIsIndependentOfPhysicsStepAndFleetSize() {
        for (double capacity : new double[]{200000,800000,3200000}) {
            for (double step : new double[]{1.0/20,1.0/60,1.0/120,1.0/240}) {
                assertEquals(.6,ThrusterDemandUnits.impulseRatio(.6*capacity*.25*step,capacity,.25,step),1E-12);
            }
        }
        assertEquals(1,ThrusterDemandUnits.impulseRatio(10000,200000,.25,.05));
        assertEquals(0,ThrusterDemandUnits.impulseRatio(1,200000,.25,0));
        assertEquals(0,ThrusterDemandUnits.impulseRatio(Double.NaN,200000,.25,.05));
    }

    @Test void producerSelectsCapacityByThrustAndEmitsExhaustConvention() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/kodu16/vsie/content/controlseat/server/ServerShipHandler.java"));
        String assist = source.substring(source.indexOf("private Vector3d calculateVisualForceFromPhysicsForce"),source.indexOf("private Vec3 calculateVisualThrottleForce"));
        String throttle = source.substring(source.indexOf("private Vec3 calculateVisualThrottleForce"),source.indexOf("private Vec3 calculateVisualTranslationForce"));
        String translation = source.substring(source.indexOf("private Vec3 calculateVisualTranslationForce"),source.indexOf("private double sameFacingThrustForWorldThrustDirection"));
        // Asymmetric forward/reverse engine groups expose a wrong-sign capacity lookup.
        assertTrue(assist.contains("sameFacingThrustForWorldThrustDirection(subLevel, demandDirection.scale(-1)"));
        assertTrue(throttle.contains("sameFacingThrustForWorldThrustDirection(subLevel, demandDirection.scale(-1)"));
        assertTrue(translation.contains("sameFacingThrustForWorldThrustDirection(subLevel, demandDirection,"));
        assertTrue(translation.contains("return demandDirection.normalize().scale(-visualForceScale)"));
        assertTrue(assist.contains("ThrusterDemandUnits.impulseRatio"));
        assertTrue(source.contains("nonAntiGravityLinearImpulse, timeStep)"));
    }

    @Test void nozzleProjectionCannotDriveFuelThrottle() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/kodu16/vsie/content/vectorthruster/AbstractVectorThrusterBlockEntity.java"));
        assertTrue(source.contains("VectorThrusterThrottle.calculate"));
        assertFalse(source.contains("aim.projectedDemand()"));
        assertTrue(source.contains("applyThrottleDemand(safeThrottle)"));
    }
}
