package com.kodu16.vsie.content.aeroie_custom.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.Util;
import net.minecraft.client.renderer.GameRenderer;
import java.util.function.Function;

/** World surfaces reuse vanilla rendering; GUI surfaces explicitly retain scene depth. */
public final class WorldObjRenderTypes extends RenderType {
    private WorldObjRenderTypes(String name, com.mojang.blaze3d.vertex.VertexFormat format,
                               VertexFormat.Mode mode, int size, boolean crumbling, boolean sort,
                               Runnable setup, Runnable clear) {
        super(name, format, mode, size, crumbling, sort, setup, clear);
    }

    // GUI previews use a fog-free shader and share the same depth buffer as their neighbors.
    private static final Function<ResourceLocation, RenderType> PREVIEW = Util.memoize(texture -> create(
            "world_obj_preview", DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
            CompositeState.builder().setShaderState(new ShaderStateShard(GameRenderer::getPositionTexColorShader))
                    .setTextureState(new TextureStateShard(texture, false, false))
                    .setTransparencyState(NO_TRANSPARENCY).setCullState(NO_CULL)
                    .setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_DEPTH_WRITE)
                    .createCompositeState(false)));

    // This was the visible world path before the custom-shader regression; keep its native fog/cutout/depth.
    static RenderType world(ResourceLocation texture) { return RenderType.entityCutoutNoCull(texture); }
    static RenderType preview(ResourceLocation texture) { return PREVIEW.apply(texture); }
}
