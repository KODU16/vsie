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
        if (!ControllerSubLevelPolicy.hasController(ship)) {
            original.call(entity, matrices, partialTick, x, y, z);
            return;
        }
        // Drain earlier terrain/entities before changing fog; restore state only after this mesh is drawn.
        renderBuffers.bufferSource().endBatch();
        renderBuffers.crumblingBufferSource().endBatch();
        AeroIEEffectRenderPolicy.renderUnlimited(AeroIEPhotonRenderState.INSTANCE, () -> {
            try {
                original.call(entity, matrices, partialTick, x, y, z);
            } finally {
                renderBuffers.bufferSource().endBatch();
                renderBuffers.crumblingBufferSource().endBatch();
            }
        });
    }
}
