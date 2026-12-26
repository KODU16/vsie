package com.kodu16.vsie.content.thruster.client.trailflame;

import com.kodu16.vsie.content.thruster.AbstractThrusterBlockEntity;
import com.kodu16.vsie.content.thruster.client.FlameColorJitter;
import com.kodu16.vsie.foundation.translucentbeamrendertype;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

public class ThrusterFlameLayer extends GeoRenderLayer<AbstractThrusterBlockEntity> {
    private static final int SEGMENTS = 6;
    private static final int LENGTH_SEGMENTS = 16;
    private static final RenderType FLAME_RENDER_TYPE = translucentbeamrendertype.SOLID_TRANSLUCENT_BEAM;
    private static final int FULL_BRIGHT = 0xF000F0;
    private static final float M_2PI = (float) (Math.PI * 2);

    public ThrusterFlameLayer(GeoRenderer<AbstractThrusterBlockEntity> entityRendererIn) {
        super(entityRendererIn);
    }

    @Override
    public void render(PoseStack poseStack, AbstractThrusterBlockEntity animatable,
                       software.bernie.geckolib.cache.object.BakedGeoModel bakedModel,
                       RenderType renderType, MultiBufferSource bufferSource, VertexConsumer buffer,
                       float partialTick, int packedLight, int packedOverlay) {
        poseStack.pushPose();
        ThrusterTrailRenderer.render(poseStack, animatable, bufferSource);
        poseStack.popPose();

        // Function: keep the rail-acceleration trail while suppressing the separate nozzle-flame pass.
        if (!animatable.shouldRenderFlame()) {
            return;
        }
        poseStack.pushPose();
        renderflame(poseStack, animatable, bufferSource, partialTick);
        poseStack.popPose();
    }

    public void renderflame(PoseStack poseStack, AbstractThrusterBlockEntity animatable,
                            MultiBufferSource bufferSource, float partialTick) {
        poseStack.mulPose(Axis.XP.rotationDegrees(270f));
        poseStack.translate(0, 0, 0.2);

        renderFlameMesh(poseStack, bufferSource, animatable.getRaycastDistance() * 1.5f,
                animatable.getflamewidth(), animatable.getBlockPos().asLong(), getRenderTime(animatable, partialTick),
                SEGMENTS, false);
    }

    // Share longitudinal fades, deterministic color jitter and buffering with the enemy square nozzle.
    public static void renderFlameMesh(PoseStack poseStack, MultiBufferSource bufferSource, float flameLength,
                                       float baseRadius, long seed, float time, int sides, boolean squareRed) {
        VertexConsumer vc = bufferSource.getBuffer(squareRed ? translucentbeamrendertype.ENEMY_EXHAUST : FLAME_RENDER_TYPE);
        float[][] layers = new float[LENGTH_SEGMENTS + 1][];

        for (int i = 0; i <= LENGTH_SEGMENTS; i++) {
            float t = i / (float) LENGTH_SEGMENTS;
            float z = t * flameLength;
            float radius = squareRed ? baseRadius : baseRadius + (-0.05f * baseRadius) * t;

            float r = squareRed ? lerp(1.0f, 0.7f, t) : lerp(0.4f, 0.3f, t);
            float g = squareRed ? lerp(0.12f, 0.03f, t) : lerp(0.6f, 0.3f, t);
            float b = squareRed ? lerp(0.08f, 0.02f, t) : lerp(0.6f, 0.9f, t);
            float a = lerp(0.7f, 0.0f, t);
            // Function: longitudinal color jitter breaks up the solid glow while staying deterministic per thruster.
            float[] color = FlameColorJitter.apply(seed, time, t, r, g, b, a);

            layers[i] = new float[]{z, radius * (squareRed ? (float) Math.sqrt(2) : 1), color[0], color[1], color[2], color[3]};
        }

        PoseStack.Pose last = poseStack.last();
        Matrix4f pose = last.pose();
        Matrix3f normal = last.normal();

        for (int seg = 0; seg < sides; seg++) {
            float a1 = seg / (float) sides * M_2PI + (squareRed ? M_2PI / 8 : 0);
            float a2 = (seg + 1) / (float) sides * M_2PI + (squareRed ? M_2PI / 8 : 0);

            float cos1 = (float) Math.cos(a1);
            float sin1 = (float) Math.sin(a1);
            float cos2 = (float) Math.cos(a2);
            float sin2 = (float) Math.sin(a2);

            for (int i = 0; i < LENGTH_SEGMENTS; i++) {
                float[] p1 = layers[i];
                float[] p2 = layers[i + 1];

                vertex(vc, pose, normal, p1[1] * cos1, p1[1] * sin1, p1[0], p1[2], p1[3], p1[4], p1[5]);
                vertex(vc, pose, normal, p1[1] * cos2, p1[1] * sin2, p1[0], p1[2], p1[3], p1[4], p1[5]);
                vertex(vc, pose, normal, p2[1] * cos2, p2[1] * sin2, p2[0], p2[2], p2[3], p2[4], p2[5]);
                vertex(vc, pose, normal, p2[1] * cos1, p2[1] * sin1, p2[0], p2[2], p2[3], p2[4], p2[5]);
            }
        }
    }

    private static float getRenderTime(AbstractThrusterBlockEntity animatable, float partialTick) {
        return (animatable.getLevel() == null ? 0.0F : animatable.getLevel().getGameTime()) + partialTick;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static void vertex(VertexConsumer vc, Matrix4f pose, Matrix3f normal,
                               float x, float y, float z, float r, float g, float b, float a) {
        vc.addVertex(pose, x, y, z)
                .setColor(r, g, b, a)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(0f, 1f, 0f);
    }
}
