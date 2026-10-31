package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceAnchor;
import com.kodu16.vsie.content.aeroie_custom.CustomTurretBlockEntity;
import com.kodu16.vsie.content.aeroie_custom.CustomDeviceGeoModel;
import com.kodu16.vsie.content.aeroie_custom.CustomTurretRuntimePose;
import com.kodu16.vsie.foundation.AlwaysRenderGeoBlockRenderer;
import com.kodu16.vsie.content.turret.AbstractTurretBlockEntity;
import com.kodu16.vsie.content.turret.AbstractTurretBlock;
import com.kodu16.vsie.content.turret.client.TurretMountTransform;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;

/** Runs the passive custom mesh skeleton inside VSIE's GeckoLib block-entity render path. */
public final class CustomTurretGeoRenderer extends AlwaysRenderGeoBlockRenderer<CustomTurretBlockEntity> {
    public CustomTurretGeoRenderer(BlockEntityRendererProvider.Context context) {
        super(new CustomDeviceGeoModel<>());
    }

    @Override
    protected void rotateBlock(Direction facing, PoseStack poseStack) {
        TurretMountTransform.apply(facing, poseStack);
    }

    @Override
    public void render(CustomTurretBlockEntity blockEntity, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        // Advance once per render invocation for both sources, before GeckoLib applies its cached model pose.
        blockEntity.updateRenderedRotation(partialTick);
        super.render(blockEntity, partialTick, poseStack, bufferSource, packedLight, packedOverlay);
        CustomDeviceHighlight.render(poseStack, bufferSource);
        // Full GeckoLib geometry already rendered; OBJ composition is exclusive to the other source.
        if (blockEntity.getDefinition().isGeckoAsset()) return;
        poseStack.pushPose();
        // Function: reproduce GeckoLib's centered pre-render transform before drawing the external OBJ skeleton.
        poseStack.translate(0.5F, 0.0F, 0.5F);
        rotateBlock(blockEntity.getBlockState().getValue(AbstractTurretBlock.FACING), poseStack);
        float[] anchorOffset = CustomDeviceAnchor.rootPivotOffset(blockEntity.getDefinition());
        // Function: remove the center already applied above, then anchor the authored root pivot at the mount origin.
        poseStack.translate(anchorOffset[0] - 0.5F, anchorOffset[1], anchorOffset[2] - 0.5F);
        // The same pre-render pose drives the composed geometry.
        CustomDeviceMeshRenderer.render(blockEntity.getDefinition(), blockEntity, poseStack, bufferSource, packedLight,
                blockEntity.prevxrot, blockEntity.prevyrot, this.blockRenderTranslations);
        poseStack.popPose();
    }

    @Override
    public void renderRecursively(PoseStack stack, CustomTurretBlockEntity device, software.bernie.geckolib.cache.object.GeoBone bone,
            net.minecraft.client.renderer.RenderType type, MultiBufferSource buffers,
            com.mojang.blaze3d.vertex.VertexConsumer buffer, boolean reRender, float partialTick,
            int light, int overlay, int colour) {
        float animatedX = bone.getRotX(), animatedY = bone.getRotY();
        // Add aim to the current animated pose, then restore it so cache hits and extra passes never accumulate rotation.
        try {
            if (device.getDefinition().isGeckoAsset()) {
                if ("cannon".equals(bone.getName())) bone.setRotX(animatedX + device.prevxrot);
                else if ("turret".equals(bone.getName())) bone.setRotY(animatedY + device.prevyrot);
            }
            super.renderRecursively(stack, device, bone, type, buffers, buffer, reRender, partialTick, light, overlay, colour);
            if (!reRender) CustomGeckoPointLayer.render(device, bone, stack, this.blockRenderTranslations, buffers);
        } finally {
            bone.setRotX(animatedX); bone.setRotY(animatedY);
        }
    }
}
