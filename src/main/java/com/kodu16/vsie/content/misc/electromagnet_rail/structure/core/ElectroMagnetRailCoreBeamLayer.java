package com.kodu16.vsie.content.misc.electromagnet_rail.structure.core;

import com.kodu16.vsie.foundation.translucentbeamrendertype;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

public class ElectroMagnetRailCoreBeamLayer extends GeoRenderLayer<ElectroMagnetRailCoreBlockEntity> {
    private static final int FULL_BRIGHT = 0xF000F0;
    private static final float MODEL_SCALE = 3.0f;

    public ElectroMagnetRailCoreBeamLayer(GeoRenderer<ElectroMagnetRailCoreBlockEntity> renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack poseStack, ElectroMagnetRailCoreBlockEntity animatable, BakedGeoModel model,
                       RenderType renderType, MultiBufferSource buffers, VertexConsumer buffer,
                       float partialTick, int packedLight, int packedOverlay) {
        if (!animatable.hasValidTerminalBinding()) return;
        float length = Math.min(animatable.getBeamRenderDistance(),
                (float) Math.sqrt(animatable.getBlockPos().distSqr(animatable.getTerminalPos())));
        // The opening is 6 model pixels forward, enlarged by the model renderer.
        if (length <= 6.0f / 16.0f * MODEL_SCALE) return;
        VertexConsumer consumer = buffers.getBuffer(translucentbeamrendertype.SOLID_TRANSLUCENT_BEAM);
        drawRail(consumer, poseStack.last(), model, "railright", 1, length);
        drawRail(consumer, poseStack.last(), model, "railleft", -1, length);
    }

    private void drawRail(VertexConsumer consumer, PoseStack.Pose pose, BakedGeoModel model,
                          String name, int side, float length) {
        GeoBone main = model.getBone(name + "Main").orElse(null);
        GeoBone upper = model.getBone(name + "Part1").orElse(null);
        GeoBone lower = model.getBone(name + "Part2").orElse(null);
        if (main == null || upper == null || lower == null) return;

        // Match the spine rectangle and the trapezoid between the animated upper/lower rails.
        drawSection(consumer, pose, new Vector3f[]{
                point(main, side * 3, 1), point(main, side * 4, 1),
                point(main, side * 4, 6), point(main, side * 3, 6)
        }, length, side);
        drawSection(consumer, pose, new Vector3f[]{
                point(lower, side * 3.85f, 2), point(lower, side * 8, 2),
                point(upper, side * 8, 5), point(upper, side * 3.85f, 5)
        }, length, side);
    }

    private Vector3f point(GeoBone bone, float x, float y) {
        PoseStack bones = new PoseStack();
        applyParents(bones, bone);
        // GeckoLib mirrors Bedrock X; the renderer's Y reversal turns -Z toward the terminal.
        return new Vector3f(-x / 16.0f, y / 16.0f, -6.0f / 16.0f)
                .mulPosition(bones.last().pose());
    }

    private void applyParents(PoseStack stack, GeoBone bone) {
        if (bone.getParent() != null) applyParents(stack, bone.getParent());
        RenderUtil.prepMatrixForBone(stack, bone);
    }

    private void drawSection(VertexConsumer consumer, PoseStack.Pose pose, Vector3f[] points,
                             float length, int side) {
        // End at the terminal's distance, not distance plus the model's forward offset.
        float endZ = -length / MODEL_SCALE;
        for (int i = 0; i < points.length; i++) {
            Vector3f a = points[i], b = points[(i + 1) % points.length];
            if (side < 0) { Vector3f swap = a; a = b; b = swap; }
            Vector3f normal = new Vector3f(b.y - a.y, a.x - b.x, 0).normalize();
            normal.mul(pose.normal()).normalize();
            vertex(consumer, pose.pose(), normal, a.x, a.y, a.z, 0.85f);
            vertex(consumer, pose.pose(), normal, b.x, b.y, b.z, 0.85f);
            vertex(consumer, pose.pose(), normal, b.x, b.y, endZ, 0.15f);
            vertex(consumer, pose.pose(), normal, a.x, a.y, endZ, 0.15f);
        }
    }

    private void vertex(VertexConsumer consumer, Matrix4f pose, Vector3f normal,
                        float x, float y, float z, float alpha) {
        consumer.addVertex(pose, x, y, z).setColor(0.25f, 0.75f, 1.0f, alpha)
                .setOverlay(0).setLight(FULL_BRIGHT).setNormal(normal.x, normal.y, normal.z);
    }
}
