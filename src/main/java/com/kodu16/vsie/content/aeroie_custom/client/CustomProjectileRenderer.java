package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomTurretProjectileEntity;
import com.kodu16.vsie.content.bullet.BulletRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The same renderer handles independent-flight render objects and native client entity tracking. */
public final class CustomProjectileRenderer extends BulletRenderer<CustomTurretProjectileEntity> {
    private record Ready(long checked, boolean available) {}
    private static final java.util.Map<com.kodu16.vsie.content.aeroie_custom.CustomProjectileModel, Ready> READY = new java.util.WeakHashMap<>();
    public CustomProjectileRenderer(EntityRendererProvider.Context context) { super(context); }

    // Probe once per shared configuration, allowing downloaded assets to appear without per-round missing-file logs.
    private static boolean ready(com.kodu16.vsie.content.aeroie_custom.CustomProjectileModel model, CustomTurretProjectileEntity projectile) {
        long now = System.currentTimeMillis();
        Ready previous = READY.get(model);
        if (previous != null && now >= previous.checked() && now - previous.checked() < 250) return previous.available();
        boolean available = com.kodu16.vsie.content.aeroie_custom.CustomDeviceResourceGuard
                .firstMissingObj(model.visualDefinition(true)).isEmpty();
        if (!available) {
            // Request only while missing and at the same throttled cadence as the file probe.
            com.kodu16.vsie.integration.blueprint.BlueprintAssetsClient.ensure(projectile.modelSourcePos(), model.visualDefinition(true));
        }
        READY.put(model, new Ready(now, available));
        return available;
    }

    @Override public void render(CustomTurretProjectileEntity projectile, float yaw, float partial,
            PoseStack stack, MultiBufferSource buffers, int light) {
        var model = projectile.projectileModel();
        if (!model.enabled()) { super.render(projectile, yaw, partial, stack, buffers, light); return; }
        var definition = model.visualDefinition(true);
        // Blueprint requests retain the existing nearby-loaded-device authorization check.
        if (!ready(model, projectile)) { super.render(projectile, yaw, partial, stack, buffers, light); return; }
        stack.pushPose();
        // Managed visual objects sit one eye-height below the authoritative flight point.
        stack.translate(0, projectile.getEyeHeight(), 0);
        // Flight packets use +yaw toward +X and +pitch upward, opposite the vanilla view-angle signs.
        Vec3 forward = Vec3.directionFromRotation(-Mth.rotLerp(partial, projectile.xRotO, projectile.getXRot()),
                -Mth.rotLerp(partial, projectile.yRotO, projectile.getYRot()));
        stack.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 0, -1), forward.toVector3f()));
        float scale = projectile.projectileModelScale();
        stack.scale(scale, scale, scale);
        stack.translate(model.offset[0], model.offset[1], model.offset[2]);
        stack.mulPose(Axis.ZP.rotationDegrees(model.rotation[2]));
        stack.mulPose(Axis.YP.rotationDegrees(model.rotation[1]));
        stack.mulPose(Axis.XP.rotationDegrees(model.rotation[0]));
        // Decorations are geometry only: no gameplay bones, beam emitters or block entities are created per shot.
        if (definition.isGeckoAsset()) CustomGeckoPreview.render(definition, stack, buffers, light);
        else CustomDeviceMeshRenderer.render(definition, stack, buffers, light);
        stack.popPose();
    }
}
