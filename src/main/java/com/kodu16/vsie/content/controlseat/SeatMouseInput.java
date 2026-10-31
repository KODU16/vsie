package com.kodu16.vsie.content.controlseat;

/** Client mouse mapping and smoothing, independent of render frequency and Minecraft classes. */
public final class SeatMouseInput {
    public record Settings(double fullScaleDistance, double yawSensitivity, double pitchSensitivity,
                           double deadzone, double exponent, double smoothingSeconds,
                           boolean velocityMode, double velocityFullScale, boolean invertYaw, boolean invertPitch) {
        public static final Settings DEFAULT = new Settings(400, 1, 1, 0.005, 1.15, 0.025, false, 600, false, false);
    }
    public record Axes(double yaw, double pitch) { }
    private double positionX, positionY, pendingX, pendingY, yaw, pitch;
    private long lastSampleNanos;
    private Settings previousSettings;

    public void addDelta(double dx, double dy, Settings settings) {
        if (!Double.isFinite(dx) || !Double.isFinite(dy)) return;
        double rangeX = settings.fullScaleDistance() / settings.yawSensitivity();
        double rangeY = settings.fullScaleDistance() / settings.pitchSensitivity();
        positionX = Math.max(-rangeX, Math.min(rangeX, positionX + dx));
        positionY = Math.max(-rangeY, Math.min(rangeY, positionY + dy));
        pendingX += dx;
        pendingY += dy;
    }

    public Axes sampleAt(long nowNanos, Settings settings) {
        double seconds = lastSampleNanos == 0 ? 1.0 / 60 : (nowNanos - lastSampleNanos) * 1E-9;
        lastSampleNanos = nowNanos;
        return sample(seconds, settings);
    }

    public Axes sample(double seconds, Settings settings) {
        if (!(seconds > 0)) return new Axes(yaw, pitch);
        if (previousSettings != null && previousSettings.velocityMode() != settings.velocityMode()) reset();
        previousSettings = settings;
        double x = settings.velocityMode() ? pendingX / seconds / settings.velocityFullScale()
                : positionX / settings.fullScaleDistance();
        double y = settings.velocityMode() ? pendingY / seconds / settings.velocityFullScale()
                : positionY / settings.fullScaleDistance();
        pendingX = pendingY = 0;
        double targetYaw = curve(x * settings.yawSensitivity(), settings.deadzone(), settings.exponent());
        double targetPitch = curve(y * settings.pitchSensitivity(), settings.deadzone(), settings.exponent());
        if (settings.invertYaw()) targetYaw = -targetYaw;
        if (settings.invertPitch()) targetPitch = -targetPitch;
        double alpha = settings.smoothingSeconds() <= 0 ? 1 : -Math.expm1(-seconds / settings.smoothingSeconds());
        yaw += (targetYaw - yaw) * alpha;
        pitch += (targetPitch - pitch) * alpha;
        return new Axes(yaw, pitch);
    }

    public static double curve(double value, double deadzone, double exponent) {
        double magnitude = Math.min(1, Math.abs(value));
        if (magnitude <= deadzone) return 0;
        return Math.copySign(Math.pow((magnitude - deadzone) / (1 - deadzone), exponent), value);
    }

    public double positionX() { return positionX; }
    public double positionY() { return positionY; }

    public void reset() {
        positionX = positionY = pendingX = pendingY = yaw = pitch = 0;
        lastSampleNanos = 0;
        previousSettings = null;
    }
}
