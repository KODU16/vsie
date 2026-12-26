package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomTurretBlockEntity;
import com.kodu16.vsie.content.aeroie_custom.CustomDeviceGeoModel;
import com.kodu16.vsie.content.aeroie_custom.CustomTurretRuntimePose;
import com.kodu16.vsie.foundation.AlwaysRenderGeoBlockRenderer;
import com.kodu16.vsie.content.turret.AbstractTurretBlockEntity;
import com.kodu16.vsie.content.turret.AbstractTurretBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;

/** Runs the passive custom mesh skeleton inside VSIE's GeckoLib block-entity render path. */
public final class CustomTurretGeoRenderer extends AlwaysRenderGeoBlockRenderer<CustomTurretBlockEntity> {
    public CustomTurretGeoRenderer(BlockEntityRendererProvider.Context context) {
        super(new CustomDeviceGeoModel<>());
    }

    private static void captureDiagnosticPose(CustomTurretBlockEntity turret,String phase,PoseStack stack) {
        if(com.kodu16.vsie.content.aeroie_custom.CustomTurretDiagnostics.enabled())
            turret.diagnosticRenderContext(phase,stack.last().pose(),net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
    }

    @Override
    protected void rotateBlock(Direction facing, PoseStack poseStack) {
        // GeckoLib has already centered X/Z; replace ordinary face-edge offsets with the shared custom mount.
        if (getAnimatable() != null) {
            poseStack.mulPose(new org.joml.Matrix4f().translation(-0.5F, 0, -0.5F).mul(
                    com.kodu16.vsie.content.aeroie_custom.CustomDevicePointTransform.mountPose(
                            getAnimatable().getDefinition(), facing.getSerializedName())));
            captureDiagnosticPose(getAnimatable(),"NATIVE_MOUNT",poseStack);
        }
    }

    @Override
    public void render(CustomTurretBlockEntity blockEntity, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        // Advance once per render invocation for both sources, before GeckoLib applies its cached model pose.
        blockEntity.updateRenderedRotation(partialTick);
        // Log the supplied ship/camera pose separately from bone angles, without changing the render matrix.
        captureDiagnosticPose(blockEntity,"ENTRY",poseStack);
        super.render(blockEntity, partialTick, poseStack, bufferSource, packedLight, packedOverlay);
        CustomDeviceHighlight.render(poseStack, bufferSource);
        // Full GeckoLib geometry already rendered; OBJ composition is exclusive to the other source.
        if (blockEntity.getDefinition().isGeckoAsset()) return;
        poseStack.pushPose();
        // OBJ geometry uses exactly the same center and pivot as native geometry and server muzzle math.
        poseStack.mulPose(com.kodu16.vsie.content.aeroie_custom.CustomDevicePointTransform.mountPose(
                blockEntity.getDefinition(), blockEntity.getBlockState().getValue(AbstractTurretBlock.FACING).getSerializedName()));
        captureDiagnosticPose(blockEntity,"OBJ_MOUNT",poseStack);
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
