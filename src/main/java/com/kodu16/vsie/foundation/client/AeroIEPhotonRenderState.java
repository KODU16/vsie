package com.kodu16.vsie.foundation.client;

import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL32;

/** Render-thread-only OpenGL backend, separate from the mixin so no anonymous mixin class must be transformed. */
public enum AeroIEPhotonRenderState implements AeroIEEffectRenderPolicy.State {
    INSTANCE;

    public float fogStart() { return RenderSystem.getShaderFogStart(); }
    public float fogEnd() { return RenderSystem.getShaderFogEnd(); }
    public boolean depthClamp() { return GL32.glIsEnabled(GL32.GL_DEPTH_CLAMP); }
    public int depthFunction() { return GL32.glGetInteger(GL32.GL_DEPTH_FUNC); }
    public void fog(float start, float end) {
        RenderSystem.setShaderFogStart(start);
        RenderSystem.setShaderFogEnd(end);
    }
    public void depthClamp(boolean enabled) {
        // Do not replace the projection: clamping preserves depth values of loaded terrain and nearby effects.
        if (enabled) GL32.glEnable(GL32.GL_DEPTH_CLAMP); else GL32.glDisable(GL32.GL_DEPTH_CLAMP);
    }
    public void depthFunction(int function) { RenderSystem.depthFunc(function); }
}
