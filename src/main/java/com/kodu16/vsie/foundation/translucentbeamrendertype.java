package com.kodu16.vsie.foundation;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.renderer.RenderType;

public class translucentbeamrendertype extends RenderType {
    private translucentbeamrendertype(String name, VertexFormat fmt, VertexFormat.Mode mode, int bufSize, boolean affectsCrumbling, boolean sortOnUpload, Runnable setup, Runnable clear) {
        super(name, fmt, mode, bufSize, affectsCrumbling, sortOnUpload, setup, clear);
    }

    public static final RenderType SOLID_TRANSLUCENT_BEAM = beam("solid_translucent_beam", TRANSLUCENT_TARGET);
    // Enemy exhaust is flushed during the BE pass, before Fabulous clears its later translucent target.
    public static final RenderType ENEMY_EXHAUST = beam("enemy_exhaust", MAIN_TARGET);

    // Retained enemy wakes alpha-composite instead of adding RGB when many engines overlap.
    public static final RenderType ENEMY_WAKE = beam("enemy_wake", MAIN_TARGET, true);

    private static RenderType beam(String name, OutputStateShard target) {
        return beam(name, target, false);
    }

    private static RenderType beam(String name, OutputStateShard target, boolean nonAdditive) {
        return create(
            name,
            DefaultVertexFormat.POSITION_COLOR_NORMAL,
            VertexFormat.Mode.QUADS,
            256,
            false,
            true,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTextureState(NO_TEXTURE)
                    .setTransparencyState(nonAdditive ? TRANSLUCENT_TRANSPARENCY :
                            new TransparencyStateShard(
                                    "additive_transparency",
                                    () -> {
                                        RenderSystem.enableBlend();
                                        RenderSystem.blendFuncSeparate(
                                                GlStateManager.SourceFactor.SRC_ALPHA,
                                                GlStateManager.DestFactor.ONE,
                                                GlStateManager.SourceFactor.ONE,
                                                GlStateManager.DestFactor.ONE
                                        );
                                    },
                                    () -> {
                                        RenderSystem.disableBlend();
                                        RenderSystem.defaultBlendFunc();
                                    }
                            )
                    )
                    .setCullState(NO_CULL)
                    .setLightmapState(NO_LIGHTMAP)
                    .setOverlayState(NO_OVERLAY)
                    .setOutputState(target)
                    .setWriteMaskState(COLOR_WRITE)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .createCompositeState(false)
    );
    }
}
