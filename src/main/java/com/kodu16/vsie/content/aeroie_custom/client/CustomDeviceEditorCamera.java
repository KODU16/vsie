package com.kodu16.vsie.content.aeroie_custom.client;

/** Defines the editor's initial camera projection independently from Minecraft rendering state. */
public final class CustomDeviceEditorCamera {
    public static final float INITIAL_YAW_DEGREES = 35.0F;
    public static final float INITIAL_PITCH_DEGREES = 22.0F;

    /** OBJ points along +Z; native GeckoLib geometry points along -Z. Both project to screen bottom-right. */
    public static float initialYaw(boolean geckoAsset) {
        return INITIAL_YAW_DEGREES + (geckoAsset ? 180.0F : 0.0F);
    }

    private CustomDeviceEditorCamera() {
    }

    public static float[] projectInitialDirection(float x, float y, float z) {
        double yaw = Math.toRadians(INITIAL_YAW_DEGREES);
        double pitch = Math.toRadians(INITIAL_PITCH_DEGREES);
        // Function: mirror the editor's Y-then-X model-view rotation and its inverted screen Y axis.
        double yawX = Math.cos(yaw) * x + Math.sin(yaw) * z;
        double yawZ = -Math.sin(yaw) * x + Math.cos(yaw) * z;
        double pitchY = Math.cos(pitch) * y - Math.sin(pitch) * yawZ;
        return new float[]{(float) yawX, (float) -pitchY};
    }

    public static float[] pan(float currentX, float currentY, float dragX, float dragY) {
        // Function: screen-space panning follows the held left mouse button one-to-one in GUI pixels.
        return new float[]{currentX + dragX, currentY + dragY};
    }
}
