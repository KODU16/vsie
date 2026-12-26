package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.registries.vsieItems;
import com.kodu16.vsie.vsie;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.extensions.common.*;

/** Draw the same portable icon in inventory, hand, item frame, and dropped-item contexts. */
@SuppressWarnings("removal")
@EventBusSubscriber(modid = vsie.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class CustomDevicePartRenderer extends BlockEntityWithoutLevelRenderer {
    private static CustomDevicePartRenderer renderer;
    private CustomDevicePartRenderer() { super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels()); }
    @SubscribeEvent public static void extensions(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) renderer = new CustomDevicePartRenderer();
                return renderer;
            }
        }, vsieItems.CUSTOM_DEVICE_PART.get());
    }
    @SubscribeEvent public static void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> {
            // Release stale model identities before rendering the new resource pack.
            CustomDeviceIcons.clear();
            com.kodu16.vsie.foundation.GeoBoneBuffers.clear();
        });
    }
    @Override public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        var icon = CustomDeviceIcons.icon(stack); var pose = poses.last();
        float w = (float)icon.width()/Math.max(icon.width(),icon.height()), h = (float)icon.height()/Math.max(icon.width(),icon.height());
        float x = (1-w)/2, y = (1-h)/2;
        var buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(icon.texture()));
        vertex(buffer, pose, x, y, 0, 1, light, overlay);
        vertex(buffer, pose, x+w, y, 1, 1, light, overlay);
        vertex(buffer, pose, x+w, y+h, 1, 0, light, overlay);
        vertex(buffer, pose, x, y+h, 0, 0, light, overlay);
    }
    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float u, float v, int light, int overlay) {
        buffer.addVertex(pose, x, y, .5F).setColor(255,255,255,255).setUv(u,v).setOverlay(overlay).setLight(light).setNormal(pose,0,0,1);
    }
}
