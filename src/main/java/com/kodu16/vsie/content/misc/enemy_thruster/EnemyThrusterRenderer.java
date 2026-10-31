package com.kodu16.vsie.content.misc.enemy_thruster;

import com.kodu16.vsie.content.thruster.client.trailflame.ThrusterTrailRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.world.phys.AABB;

/** The block itself is baked; only its red square-section trail needs a block-entity renderer. */
public class EnemyThrusterRenderer implements BlockEntityRenderer<EnemyThrusterBlockEntity> {
    public EnemyThrusterRenderer(BlockEntityRendererProvider.Context context) { }
    @Override public void render(EnemyThrusterBlockEntity entity, float partialTick, PoseStack pose,
                                 MultiBufferSource buffers, int light, int overlay) {
        ThrusterTrailRenderer.render(pose, entity, buffers, 4, EnemyThrusterBlockEntity.NOZZLE_SIDE * 0.5F,
                1.0F, 0.12F, 0.08F, entity.getMaxTrailLength());
        if (!entity.shouldRenderFlame()) return;
        var nozzle = entity.getBlockState().getValue(EnemyThrusterBlock.FACING).getOpposite();
        pose.pushPose();
        try {
            // The baked model's mouth is half a block from center, emitting along local +Z.
            pose.translate(.5, .5, .5);
            pose.mulPose(new org.joml.Quaternionf().rotationTo(0, 0, 1,
                    nozzle.getStepX(), nozzle.getStepY(), nozzle.getStepZ()));
            pose.translate(0, 0, .5);
            float time = (entity.getLevel() == null ? 0 : entity.getLevel().getGameTime()) + partialTick;
            com.kodu16.vsie.content.thruster.client.trailflame.ThrusterFlameLayer.renderFlameMesh(
                    pose, buffers, Math.min((float) entity.getMaxTrailLength(), entity.getRaycastDistance() * 1.5F),
                    EnemyThrusterBlockEntity.NOZZLE_SIDE * .5F, entity.getBlockPos().asLong(), time, 4, true);
        } finally {
            pose.popPose();
        }
    }
    @Override public AABB getRenderBoundingBox(EnemyThrusterBlockEntity entity) {
        // Include retained trail history when the nozzle itself is just outside the camera frustum.
        // Arc-length clipping keeps the complete trail inside this local sphere even on a moving sublevel.
        return new AABB(entity.getBlockPos()).inflate(entity.getMaxTrailLength() + 0.5);
    }
    @Override public int getViewDistance() { return 256; }
}
