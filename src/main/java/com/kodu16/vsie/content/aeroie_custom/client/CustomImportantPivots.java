package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceDefinition;
import net.minecraft.network.chat.Component;
import org.joml.Vector3f;

/** Shared semantic descriptions for OBJ and native GeckoLib editor pivot inspection. */
final class CustomImportantPivots {
    record Point(String bone, Vector3f position, Component heading, Component description, boolean warning) { }
    private static final String PREFIX = "screen.vsie.custom_turret_editor.important_pivots.";
    private CustomImportantPivots() { }

    static String role(CustomDeviceDefinition definition, String bone, boolean gecko) {
        if ("decoration".equals(definition.deviceType)) return null;
        if ("root".equals(bone)) return gecko ? "native_root" : "anchor";
        if ("turret".equals(definition.deviceType)) {
            if ("turret".equals(bone)) return "yaw";
            if ("cannon".equals(bone)) return "pitch";
            if ("long_cannon".equals(bone)) return "barrel";
        }
        if (("turret".equals(definition.deviceType) || "weapon".equals(definition.deviceType))
                && CustomDeviceDefinition.isFirepointBoneGroup(bone)) return "muzzle";
        if ("thruster".equals(definition.deviceType)) {
            if (CustomDeviceDefinition.isFlamepointBoneGroup(bone)) return "exhaust";
            if (CustomDeviceDefinition.isTrailpointBoneGroup(bone)) return "trail";
        }
        return null;
    }

    static Point point(String bone, Vector3f position, String role) {
        // Identify the bone separately so every annotation has a stable heading and a function line.
        Component heading = Component.translatable(PREFIX + ("placement_origin".equals(role) || "missing_origin".equals(role)
                ? "origin_heading" : "fallback_muzzle".equals(role) ? "fallback_heading" : "bone_heading"), bone);
        return new Point(bone, position, heading, Component.translatable(PREFIX + role), "missing_origin".equals(role));
    }
}
