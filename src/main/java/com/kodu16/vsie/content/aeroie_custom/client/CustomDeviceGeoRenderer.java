package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceBlockEntity;
import com.kodu16.vsie.content.aeroie_custom.CustomThrusterBlockEntity;
import com.kodu16.vsie.content.aeroie_custom.CustomDeviceAnchor;
import com.kodu16.vsie.content.aeroie_custom.CustomDeviceGeoModel;
import com.kodu16.vsie.content.aeroie_custom.CustomWeaponBlockEntity;
import com.kodu16.vsie.content.aeroie_custom.CustomDecorationBlock;
import com.kodu16.vsie.content.thruster.AbstractThrusterBlock;
import com.kodu16.vsie.content.weapon.AbstractWeaponBlock;
import com.kodu16.vsie.foundation.AlwaysRenderGeoBlockRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Renders non-turret custom device OBJ skeletons through the shared custom definition. */
public final class CustomDeviceGeoRenderer<T extends BlockEntity & software.bernie.geckolib.animatable.GeoAnimatable
        & CustomDeviceBlockEntity>
        extends AlwaysRenderGeoBlockRenderer<T> {
    public CustomDeviceGeoRenderer(BlockEntityRendererProvider.Context context) {
        super(new CustomDeviceGeoModel<>());
    }

    @Override
    public void render(T blockEntity, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        super.render(blockEntity, partialTick, poseStack, bufferSource, packedLight, packedOverlay);
        CustomDeviceHighlight.render(poseStack, bufferSource);
        // Full GeckoLib geometry already rendered; OBJ composition is exclusive to the other source.
        if (blockEntity.getDefinition().isGeckoAsset()) return;
        poseStack.pushPose();
        // Use the exact server attachment transform for every custom non-turret model source.
        poseStack.mulPose(com.kodu16.vsie.content.aeroie_custom.CustomDevicePointTransform.mountPose(blockEntity.getDefinition(),
                blockEntity.getBlockState().getValue(BlockStateProperties.FACING).getSerializedName()));
        if (blockEntity instanceof CustomThrusterBlockEntity thruster) {
            // Strip the containing render pose only when sampling gameplay points.
            CustomDeviceMeshRenderer.render(blockEntity.getDefinition(), thruster, poseStack, bufferSource, packedLight,
                    this.blockRenderTranslations);
        } else if (blockEntity instanceof CustomWeaponBlockEntity weapon) {
            CustomDeviceMeshRenderer.render(blockEntity.getDefinition(), weapon, poseStack, bufferSource, packedLight,
                    this.blockRenderTranslations);
        } else {
            CustomDeviceMeshRenderer.render(blockEntity.getDefinition(), poseStack, bufferSource, packedLight);
        }
        poseStack.popPose();
    }

    @Override
    public void renderRecursively(PoseStack stack, T device, software.bernie.geckolib.cache.object.GeoBone bone,
            net.minecraft.client.renderer.RenderType type, MultiBufferSource buffers,
            com.mojang.blaze3d.vertex.VertexConsumer buffer, boolean reRender, float partialTick,
            int light, int overlay, int colour) {
        super.renderRecursively(stack, device, bone, type, buffers, buffer, reRender, partialTick, light, overlay, colour);
        if (!reRender) CustomGeckoPointLayer.render(device, bone, stack, this.blockRenderTranslations, buffers);
    }

    @Override
    protected void rotateBlock(Direction facing, PoseStack stack) {
        if(getAnimatable()!=null && getAnimatable().getDefinition().isGeckoAsset()) {
            // Gecko pre-render already adds the block center; replace its relative mount with the shared full pose.
            var pose=new org.joml.Matrix4f().translation(-.5F,0,-.5F).mul(
                    com.kodu16.vsie.content.aeroie_custom.CustomDevicePointTransform.mountPose(getAnimatable().getDefinition(),facing.getSerializedName()));
            stack.mulPose(pose);
        } else super.rotateBlock(facing,stack);
    }
}
