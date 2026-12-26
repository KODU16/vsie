package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.ControllerSubLevelPolicy;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.foundation.client.AeroIEEffectRenderPolicy;
import com.kodu16.vsie.foundation.client.AeroIEPhotonRenderState;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.ryanhcode.sable.mixinhelpers.sublevel_render.vanilla.VanillaSubLevelBlockEntityRenderer;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Flush deferred seat/device meshes while the controller ship's unlimited render state is active. */
@Mixin(value = VanillaSubLevelBlockEntityRenderer.class, remap = false)
public abstract class SableControllerBlockEntityMixin {
    @Shadow @Final private RenderBuffers renderBuffers;

    @WrapMethod(method = "renderSingleBE")
    private void vsie$drawDistantBlockEntity(BlockEntity entity, PoseStack matrices, float partialTick,
                                            double x, double y, double z, Operation<Void> original) {
        var ship = ServerShipUtils.getSubLevelAtBlockPos(entity.getLevel(), entity.getBlockPos());
        // Direct calls inside the fog-free range can share the native world batch.
        if (com.kodu16.vsie.foundation.client.ControllerSubLevelRenderPolicy.batching(ship)
                || !ControllerSubLevelPolicy.hasController(ship) || vsie$nearDevice(ship,entity)) {
            original.call(entity, matrices, partialTick, x, y, z);
            return;
        }
        // Drain earlier terrain/entities before changing fog; restore state only after this mesh is drawn.
        renderBuffers.bufferSource().endBatch();
        renderBuffers.crumblingBufferSource().endBatch();
        boolean clampDepth = com.kodu16.vsie.foundation.client.ControllerSubLevelRenderPolicy.depthClampSafe(
                ship, net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        AeroIEEffectRenderPolicy.renderUnlimited(AeroIEPhotonRenderState.INSTANCE, clampDepth, () -> {
            try {
                original.call(entity, matrices, partialTick, x, y, z);
            } finally {
                renderBuffers.bufferSource().endBatch();
                renderBuffers.crumblingBufferSource().endBatch();
            }
        });
    }
    @org.spongepowered.asm.mixin.Unique
    private static boolean vsie$nearDevice(dev.ryanhcode.sable.sublevel.SubLevel ship, BlockEntity entity) {
        if (!(ship instanceof dev.ryanhcode.sable.sublevel.ClientSubLevel client)) return false;
        var mc = net.minecraft.client.Minecraft.getInstance();
        double limit = Math.min(com.mojang.blaze3d.systems.RenderSystem.getShaderFogStart(),
                mc.gameRenderer.getDepthFar()) - 16;
        if (!(limit > 0)) return false;
        var point = client.renderPose().transformPosition(net.minecraft.world.phys.Vec3.atCenterOf(entity.getBlockPos()));
        return point.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition()) < limit*limit;
    }
}
