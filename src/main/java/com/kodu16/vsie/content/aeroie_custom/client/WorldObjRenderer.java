package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.worldobj.WorldObjBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.Vec3;

/** Sable's block-entity dispatcher already applies the containing ship pose exactly once. */
public final class WorldObjRenderer implements BlockEntityRenderer<WorldObjBlockEntity> {
    public WorldObjRenderer(BlockEntityRendererProvider.Context context) { }
    @Override public void render(WorldObjBlockEntity block, float tick, PoseStack stack, MultiBufferSource buffers, int light, int overlay) {
        WorldObjClient.render(block, stack, buffers, light);
        var player = net.minecraft.client.Minecraft.getInstance().player;
        // The invisible original-position anchor stays findable after its mesh is moved or shrunk.
        if (player != null && (player.getMainHandItem().is(com.kodu16.vsie.registries.vsieItems.WORLD_OBJ_TOOL.get())
                || player.getOffhandItem().is(com.kodu16.vsie.registries.vsieItems.WORLD_OBJ_TOOL.get())))
            net.minecraft.client.renderer.LevelRenderer.renderLineBox(stack, buffers.getBuffer(net.minecraft.client.renderer.RenderType.lines()),
                    new net.minecraft.world.phys.AABB(0, 0, 0, 1, 1, 1), 1, 1, 0, 1);
    }
    @Override public int getViewDistance() { return 8192; }
    @Override public net.minecraft.world.phys.AABB getRenderBoundingBox(WorldObjBlockEntity block) {
        var bounds = block.renderBounds().minmax(new net.minecraft.world.phys.AABB(block.getBlockPos()));
        if (!onShip(block)) return bounds;
        var pos = block.getBlockPos();
        double[] centered = com.kodu16.vsie.content.worldobj.WorldObjRenderCoordinates.centeredBounds(
                new double[]{bounds.minX, bounds.minY, bounds.minZ, bounds.maxX, bounds.maxY, bounds.maxZ},
                pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        return new net.minecraft.world.phys.AABB(centered[0], centered[1], centered[2], centered[3], centered[4], centered[5]);
    }
    @Override public boolean shouldRender(WorldObjBlockEntity block, Vec3 camera) { return true; }
    @Override public boolean shouldRenderOffScreen(WorldObjBlockEntity block) {
        // Ship anchors must stay in Sable's compiled BE list rather than the main-world global path.
        return com.kodu16.vsie.content.worldobj.WorldObjRenderCoordinates.globalRenderer(onShip(block));
    }
    private static boolean onShip(WorldObjBlockEntity block) {
        return block.getLevel() != null && dev.ryanhcode.sable.Sable.HELPER.getContaining(block.getLevel(), block.getBlockPos()) != null;
    }
}
