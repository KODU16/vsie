package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.ControllerSubLevelPolicy;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Devices on retained ships must pass vanilla block-entity distance checks as well. */
@Mixin(value = BlockEntityRenderDispatcher.class, remap = false)
public abstract class SableControllerBlockEntityDistanceMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderer;shouldRender(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/phys/Vec3;)Z"))
    private boolean vsie$keepDistantDevice(BlockEntityRenderer<BlockEntity> renderer, BlockEntity entity,
                                          Vec3 camera, Operation<Boolean> original) {
        // Never revive a removed/replaced instance while bypassing its renderer's distance limit.
        if (original.call(renderer, entity, camera)) return true;
        if (entity.isRemoved() || entity.getLevel() == null) return false;
        var ship = ServerShipUtils.getSubLevelAtBlockPos(entity.getLevel(), entity.getBlockPos());
        return ControllerSubLevelPolicy.hasController(ship)
                && entity.getLevel().getBlockEntity(entity.getBlockPos()) == entity
                && entity.getType().isValid(entity.getLevel().getBlockState(entity.getBlockPos()));
    }
}
