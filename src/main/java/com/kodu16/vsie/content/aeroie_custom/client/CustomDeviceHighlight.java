package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.registries.vsieItems;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.AABB;

/** Uses the live device render pass for yellow placement markers, with no world or chunk scans. */
final class CustomDeviceHighlight {
    private static final AABB ANCHOR = new AABB(0, 0, 0, 1, 1, 1);
    private CustomDeviceHighlight() { }
    static void render(PoseStack pose, MultiBufferSource buffers) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;
        boolean open = client.screen instanceof CustomDeviceSelectorScreen;
        if (!open && !client.player.getMainHandItem().is(vsieItems.CUSTOM_DEVICE_PLACER.get())
                && !client.player.getOffhandItem().is(vsieItems.CUSTOM_DEVICE_PLACER.get())) return;
        // Same anchor bounds and line renderer as save-local structures; Sable already supplies its ship transform.
        LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()), ANCHOR, 1F, 1F, 0F, 1F);
    }
}
