package com.kodu16.vsie.content.controlseat;

/** Per-pilot preferences, bounded again on the server before they reach the physics controller. */
public record SeatSteeringSettings(float yawDegrees, float pitchDegrees, float rollDegrees, float response) {
    public static final SeatSteeringSettings DEFAULT = new SeatSteeringSettings(75, 75, 90, 8);

    public SeatSteeringSettings {
        yawDegrees = bounded(yawDegrees, 15, 180, 75);
        pitchDegrees = bounded(pitchDegrees, 15, 180, 75);
        rollDegrees = bounded(rollDegrees, 15, 240, 90);
        response = bounded(response, 2, 20, 8);
    }

    private static float bounded(float value, float min, float max, float fallback) {
        return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : fallback;
    }
}
