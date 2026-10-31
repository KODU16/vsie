package com.kodu16.vsie.foundation.client;

import com.kodu16.vsie.foundation.ControllerSubLevelPolicy;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.renderer.ShaderInstance;

/** Draw controller geometry beyond chunk-view fog and the projection's far plane. */
public final class ControllerSubLevelRenderPolicy {
    private ControllerSubLevelRenderPolicy() { }

    public static void renderBatches(Iterable<ClientSubLevel> subLevels, ShaderInstance shader, boolean boundShader,
                                     Consumer<List<ClientSubLevel>> draw) {
        var ordinary = new ArrayList<ClientSubLevel>();
        var controlled = new ArrayList<ClientSubLevel>();
        for (var ship : subLevels) {
            (ControllerSubLevelPolicy.hasController(ship) ? controlled : ordinary).add(ship);
        }
        if (!ordinary.isEmpty()) draw.accept(ordinary);
        if (!controlled.isEmpty()) {
            float start = RenderSystem.getShaderFogStart(), end = RenderSystem.getShaderFogEnd();
            try {
                AeroIEEffectRenderPolicy.renderUnlimited(AeroIEPhotonRenderState.INSTANCE, () -> {
                    // Vanilla has already bound this shader; Fancy uploads defaults inside its draw call.
                    if (boundShader) uploadFog(shader, 1.0E30F, 2.0E30F);
                    draw.accept(controlled);
                });
            } finally {
                if (boundShader) uploadFog(shader, start, end);
            }
        }
    }

    private static void uploadFog(ShaderInstance shader, float start, float end) {
        if (shader.FOG_START != null) { shader.FOG_START.set(start); shader.FOG_START.upload(); }
        if (shader.FOG_END != null) { shader.FOG_END.set(end); shader.FOG_END.upload(); }
    }
}
