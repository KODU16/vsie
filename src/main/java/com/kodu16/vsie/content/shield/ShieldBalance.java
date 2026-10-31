package com.kodu16.vsie.content.shield;

/** Interception cost follows generator spacing, with the same charge on every linked generator. */
public final class ShieldBalance {
    private ShieldBalance() { }

    public static int projectileCostPerGenerator(double min, double max) {
        if (!Double.isFinite(min) || !Double.isFinite(max) || min <= 0 || max < min) return 0;
        // FE is integral: round once per generator, never divide a rounded total and lose its remainder.
        double ratio = max / min;
        return (int)Math.ceil(1_000.0D * ratio * ratio);
    }

    public static double projectileCost(int generators, double min, double max) {
        return Math.max(0, generators) * (double)projectileCostPerGenerator(min, max);
    }
}
