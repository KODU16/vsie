package com.kodu16.vsie.foundation.projectile;

import net.minecraft.resources.ResourceLocation;

/** Small authored FX descriptor; no client renderer or external asset is read on the server. */
public record ProjectileFxSpec(ResourceLocation id, float scale, float rotX, float rotY, float rotZ, boolean alignY) {
    // Most existing assets use Photon XROT; retain a dedicated authored +Y forward option.
    public ProjectileFxSpec(ResourceLocation id, float scale, float rotX, float rotY, float rotZ) {
        this(id, scale, rotX, rotY, rotZ, false);
    }
    public ProjectileFxSpec(ResourceLocation id) { this(id, 1, 0, 0, 0); }
}
