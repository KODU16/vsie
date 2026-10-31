package com.kodu16.vsie.content.thruster;

/** Converts flight-control impulse back to dimensionless engine utilization. */
public final class ThrusterDemandUnits {
    private ThrusterDemandUnits() {}

    public static double impulseRatio(double impulse, double capacity, double controlScale, double timeStep) {
        double fullImpulse = capacity * controlScale * timeStep;
        // Never turn invalid or paused physics steps into full throttle.
        if (!Double.isFinite(impulse) || !Double.isFinite(fullImpulse) || fullImpulse <= 1E-12) return 0;
        return Math.max(0,Math.min(1,impulse/fullImpulse));
    }
}
