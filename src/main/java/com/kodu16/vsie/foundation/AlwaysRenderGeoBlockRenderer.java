package com.kodu16.vsie.foundation;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

public class AlwaysRenderGeoBlockRenderer<T extends BlockEntity & GeoAnimatable> extends GeoBlockRenderer<T> {
    private static final double GECKO_RENDER_BOUNDS_RADIUS = 128.0D;
    private static final int LIGHT_SAMPLE_HORIZONTAL_RADIUS = 2;
    private static final int LIGHT_SAMPLE_DOWN = 1;
    private static final int LIGHT_SAMPLE_UP = 4;

    private record LightSample(int levelId, long tick, BlockPos position, int light) {}
    private final java.util.Map<BlockEntity,LightSample> lights = new java.util.WeakHashMap<>();
    private RenderType rigidType, defaultType;
    private boolean worldPass;

    // Only cache the default opaque pass; preserve outlines, destruction overlays and animated layers.
    @Override
    public void renderRecursively(PoseStack stack, T device, GeoBone bone, RenderType type,
                                  MultiBufferSource buffers, VertexConsumer consumer, boolean reRender,
                                  float partial, int light, int overlay, int tint) {
        RenderType previous = rigidType;
        // Resolve dynamic textures once for the entire recursive model, not once per bone.
        if (worldPass && defaultType == null && !reRender)
            defaultType = RenderType.entityCutoutNoCull(getTextureLocation(device));
        rigidType = worldPass && !reRender && type != null && consumer instanceof BufferBuilder
                && type == defaultType ? type : null;
        try {
            super.renderRecursively(stack, device, bone, type, buffers, consumer, reRender, partial, light, overlay, tint);
        } finally {
            rigidType = previous;
        }
    }

    @Override
    public void renderCubesOfBone(PoseStack stack, GeoBone bone, VertexConsumer consumer, int light, int overlay, int tint) {
        if (!worldPass) {
            super.renderCubesOfBone(stack,bone,consumer,light,overlay,tint);
            return;
        }
        if (bone.isHidden() || bone.getCubes().isEmpty()) return;
        var cubes = GeoBoneBuffers.visible(bone,stack);
        if (cubes.isEmpty()) return;
        if (rigidType != null && tint == -1 && overlay == OverlayTexture.NO_OVERLAY
                && GeoBoneBuffers.draw(bone,cubes,stack,rigidType,light,
                    (pose,out)->emitCubes(pose,cubes,out,light,overlay,tint))) return;
        emitCubes(stack,cubes,consumer,light,overlay,tint);
    }

    private void emitCubes(PoseStack stack, java.util.List<GeoCube> cubes, VertexConsumer out, int light, int overlay, int tint) {
        for (var cube : cubes) {
            stack.pushPose();
            try { renderCube(stack,cube,out,light,overlay,tint); }
            finally { stack.popPose(); }
        }
    }

    public AlwaysRenderGeoBlockRenderer(GeoModel<T> model) {
        super(model);
    }

    @Override
    public void render(T blockEntity, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource,
                       int packedLight, int packedOverlay) {
        // Function: oversized Gecko models should use nearby visible light, not only the origin block's light.
        boolean previous = worldPass;
        RenderType oldType = defaultType;
        defaultType = null;
        worldPass = blockEntity.getLevel() != null && blockEntity.getLevel() == net.minecraft.client.Minecraft.getInstance().level
                && !com.kodu16.vsie.content.worldobj.WorldObjPreviewScope.active()
                && !com.kodu16.vsie.integration.replay.ReplayAssets.active();
        try {
            if (worldPass) GeoBoneBuffers.report();
            super.render(blockEntity, partialTick, poseStack, bufferSource, sampledModelLight(blockEntity, packedLight), packedOverlay);
        } finally { worldPass = previous; defaultType = oldType; }
    }

    @Override
    public AABB getRenderBoundingBox(T blockEntity) {
        // Function: Sable/NeoForge frustum checks use this box before shouldRender(), so cover oversized Gecko models.
        return new AABB(blockEntity.getBlockPos()).inflate(GECKO_RENDER_BOUNDS_RADIUS);
    }

    @Override
    public boolean shouldRenderOffScreen(T blockEntity) {
        // Function: large Gecko models should not disappear when their origin block leaves the camera frustum.
        return true;
    }

    @Override
    public boolean shouldRender(T blockEntity, Vec3 cameraPos) {
        // Function: large Gecko block models must not disappear when only their origin block leaves the frustum.
        return true;
    }

    private int sampledModelLight(BlockEntity blockEntity, int fallbackLight) {
        Level level = blockEntity.getLevel();
        if (level == null) {
            return fallbackLight;
        }

        // Never retain the level through weak-map values. Cache only ambient samples. Dynamic light supplied by the dispatcher remains live.
        long tick = level.getGameTime();
        LightSample old = lights.get(blockEntity);
        if (old != null && old.levelId == System.identityHashCode(level) && old.tick == tick && old.position.equals(blockEntity.getBlockPos()))
            return brighter(old.light, fallbackLight);
        int maxBlockLight = 0, maxSkyLight = 0;
        BlockPos origin = blockEntity.getBlockPos();
        BlockPos.MutableBlockPos samplePos = new BlockPos.MutableBlockPos();

        for (int x = -LIGHT_SAMPLE_HORIZONTAL_RADIUS; x <= LIGHT_SAMPLE_HORIZONTAL_RADIUS; x++) {
            for (int y = -LIGHT_SAMPLE_DOWN; y <= LIGHT_SAMPLE_UP; y++) {
                for (int z = -LIGHT_SAMPLE_HORIZONTAL_RADIUS; z <= LIGHT_SAMPLE_HORIZONTAL_RADIUS; z++) {
                    samplePos.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
                    if (!level.isLoaded(samplePos)) {
                        continue;
                    }
                    int sampledLight = LevelRenderer.getLightColor(level, samplePos);
                    maxBlockLight = Math.max(maxBlockLight, LightTexture.block(sampledLight));
                    maxSkyLight = Math.max(maxSkyLight, LightTexture.sky(sampledLight));
                }
            }
        }

        int ambient = LightTexture.pack(maxBlockLight, maxSkyLight);
        lights.put(blockEntity,new LightSample(System.identityHashCode(level),tick,origin.immutable(),ambient));
        return brighter(ambient,fallbackLight);
    }

    private static int brighter(int a,int b) {
        return LightTexture.pack(Math.max(LightTexture.block(a),LightTexture.block(b)),
                Math.max(LightTexture.sky(a),LightTexture.sky(b)));
    }
}
