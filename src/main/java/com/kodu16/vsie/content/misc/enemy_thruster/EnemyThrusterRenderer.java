package com.kodu16.vsie.content.misc.enemy_thruster;

import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import com.kodu16.vsie.foundation.ServerShipUtils;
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
        // The world pass owns both exhaust layers for tracked ships.
        if (entity.getLevel() == null || ServerShipUtils.getSubLevelAtBlockPos(entity.getLevel(), entity.getBlockPos())
                instanceof ClientSubLevel) return;
        var state = com.kodu16.vsie.foundation.client.AeroIEPhotonRenderState.INSTANCE;
        if (com.kodu16.vsie.foundation.client.AeroIEEffectRenderPolicy.active(state)) {
            renderEffects(entity, partialTick, pose, buffers);
            return;
        }
        // Covers render paths that do not pass through Sable's controller-ship wrapper.
        if (buffers instanceof MultiBufferSource.BufferSource source) source.endBatch();
        com.kodu16.vsie.foundation.client.AeroIEEffectRenderPolicy.renderUnlimited(state, () -> {
            try { renderEffects(entity, partialTick, pose, buffers); }
            finally { if (buffers instanceof MultiBufferSource.BufferSource source) source.endBatch(); }
        });
    }

    private void renderEffects(EnemyThrusterBlockEntity entity, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        if (!com.kodu16.vsie.content.worldobj.WorldObjPreviewScope.active())
            entity.sampleClientTrailFrame(EnemyThrusterTrailRenderPass.renderClock(partialTick));
        ThrusterTrailRenderer.render(pose, entity, buffers, 4, EnemyThrusterBlockEntity.NOZZLE_SIDE * .5f,
                1, .12f, .08f, entity.getMaxTrailLength(), partialTick);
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
        return new AABB(entity.getBlockPos()).inflate(entity.getRetainedTrailReach() + 0.5);
    }
    @Override public boolean shouldRender(EnemyThrusterBlockEntity entity, net.minecraft.world.phys.Vec3 camera) {
        return !entity.isRemoved() && entity.getLevel() != null && entity.getMaxTrailLength() > 0;
    }
    @Override public boolean shouldRenderOffScreen(EnemyThrusterBlockEntity entity) { return true; }
    @Override public int getViewDistance() { return Integer.MAX_VALUE; }
}
