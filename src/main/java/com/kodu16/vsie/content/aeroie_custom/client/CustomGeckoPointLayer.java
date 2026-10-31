package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceBlockEntity;
import com.kodu16.vsie.content.aeroie_custom.CustomDeviceDefinition;
import com.kodu16.vsie.content.aeroie_custom.CustomDevicePointTransform;
import com.kodu16.vsie.content.aeroie_custom.CustomTurretBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.util.RenderUtil;

/** Adapts native attachment pivots to the OBJ path's existing point synchronization and FX. */
public final class CustomGeckoPointLayer {
    private CustomGeckoPointLayer() { }

    public static void render(CustomDeviceBlockEntity device, GeoBone bone, PoseStack stack,
                              Matrix4f blockOrigin, MultiBufferSource buffers) {
        boolean originEmitter = device.getDefinition().usesOriginFirepoint() && "root".equals(bone.getName());
        if (!device.getDefinition().isGeckoAsset() || "decoration".equals(device.getDefinition().deviceType)
                || !(originEmitter || CustomDeviceDefinition.isFirepointBoneGroup(bone.getName())
                || CustomDeviceDefinition.isFlamepointBoneGroup(bone.getName())
                || CustomDeviceDefinition.isTrailpointBoneGroup(bone.getName()))) return;
        stack.pushPose();
        RenderUtil.prepMatrixForBone(stack, bone);
        // Virtual firepoints use authored coordinate zero, not the root pivot.
        if (!originEmitter) RenderUtil.translateToPivotPoint(stack, bone);
        else if (device instanceof CustomTurretBlockEntity turret) {
            stack.mulPose(Axis.YP.rotation(turret.prevyrot));
            stack.mulPose(Axis.XP.rotation(turret.prevxrot));
        }
        // Built-in GeckoLib models face -Z; the shared point/beam helpers use +Z.
        stack.mulPose(Axis.YP.rotationDegrees(180));
        PoseStack samples = new PoseStack();
        samples.mulPose(CustomDevicePointTransform.toBlockLocal(blockOrigin, stack.last().pose()));
        CustomDeviceMeshRenderer.renderGeckoPoint(device, originEmitter ? "firepoint1" : bone.getName(), stack, samples, buffers);
        stack.popPose();
    }
}
