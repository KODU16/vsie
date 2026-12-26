package com.kodu16.vsie.content.aeroie_custom.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.kodu16.vsie.content.aeroie_custom.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.object.*;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.json.typeadapter.KeyFramesAdapter;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.util.RenderUtil;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.Map;

/** Draws independent baked native geometry in the editor without touching runtime animation bones. */
final class CustomGeckoPreview implements GeoRenderer<GeoAnimatable> {
    private static final CustomGeckoPreview INSTANCE = new CustomGeckoPreview();
    private static final Map<Path, Entry> MODELS = new HashMap<>();
    private record Entry(FileTime time, String signature, BakedGeoModel model) { }

    static void render(CustomDeviceDefinition definition, PoseStack stack, MultiBufferSource buffers, int light) {
        renderSubtree(definition,stack,buffers,light,null);
    }

    /** Keep parent transforms while measuring only the selected native group and its descendants. */
    static void renderSubtree(CustomDeviceDefinition definition, PoseStack stack, MultiBufferSource buffers, int light,String group) {
        try {
            Path path = CustomDeviceStorage.resolveResource(definition.deviceType, definition.geckoModel);
            // Projectile bodies reuse this passive geometry renderer and the throttled file cache.
            FileTime time = CustomDeviceAssetCache.modified(path);
            Entry cached = MODELS.get(path);
            if (cached == null || !time.equals(cached.time()) || !CustomNativePivotGeometry.signature(definition).equals(cached.signature())) {
                JsonObject document = new JsonObject();
                document.addProperty("format_version", "1.12.0");
                JsonArray geometry = new JsonArray();
                geometry.add(CustomNativePivotGeometry.geometry(path, definition));
                document.add("minecraft:geometry", geometry);
                Model raw = KeyFramesAdapter.GEO_GSON.fromJson(document, Model.class);
                cached = new Entry(time, CustomNativePivotGeometry.signature(definition), BakedModelFactory.getForNamespace(CustomDeviceGeoResources.NAMESPACE)
                        .constructGeoModel(GeometryTree.fromModel(raw)));
                MODELS.put(path, cached);
            }
            var texture = CustomDeviceAssetCache.texture(definition.deviceType, definition.geckoTexture,
                    CustomDeviceMeshRenderer.FALLBACK_TEXTURE);
            VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
            for (GeoBone bone : cached.model().topLevelBones()) INSTANCE.drawBone(stack, bone, buffer, light,group,group==null);
        } catch (Exception ignored) {
            // Invalid/deleted assets leave the editor usable so players can import a replacement.
        }
    }

    /** Read the same baked hierarchy just rendered, without changing runtime animation bones. */
    static java.util.List<CustomImportantPivots.Point> importantPivots(CustomDeviceDefinition definition) {
        java.util.List<CustomImportantPivots.Point> points = new java.util.ArrayList<>();
        try {
            Entry cached = MODELS.get(CustomDeviceStorage.resolveResource(definition.deviceType, definition.geckoModel));
            if (cached != null) {
                PoseStack stack = new PoseStack();
                for (GeoBone bone : cached.model().topLevelBones()) collectPivots(definition, stack, bone, points);
            }
        } catch (Exception ignored) {
            // Missing assets keep the editor usable and simply omit unavailable bone markers.
        }
        return points;
    }

    private static void collectPivots(CustomDeviceDefinition definition, PoseStack stack, GeoBone bone,
                                      java.util.List<CustomImportantPivots.Point> points) {
        stack.pushPose();
        RenderUtil.prepMatrixForBone(stack, bone);
        String role = CustomImportantPivots.role(definition, bone.getName(), true);
        if (role != null) {
            // prepMatrixForBone ends with -pivot; adding the pivot cancels that translation before rotation/scale.
            org.joml.Vector3f position = stack.last().pose().transformPosition(
                    new org.joml.Vector3f(bone.getPivotX() / 16F, bone.getPivotY() / 16F, bone.getPivotZ() / 16F));
            points.add(CustomImportantPivots.point(bone.getName(), position, role));
        }
        for (GeoBone child : bone.getChildBones()) collectPivots(definition, stack, child, points);
        stack.popPose();
    }

    private void drawBone(PoseStack stack, GeoBone bone, VertexConsumer buffer, int light,String group,boolean included) {
        included=included || bone.getName().equals(group);
        stack.pushPose();
        RenderUtil.prepMatrixForBone(stack, bone);
        if(included)for (GeoCube cube : bone.getCubes()) {
            stack.pushPose();
            // World projectile bodies must not sample the damage-overlay row used by overlay UV zero.
            renderCube(stack, cube, buffer, light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, -1);
            stack.popPose();
        }
        for (GeoBone child : bone.getChildBones()) drawBone(stack, child, buffer, light,group,included);
        stack.popPose();
    }

    // Only the cube emission methods are used by this passive editor renderer.
    @Override public GeoModel<GeoAnimatable> getGeoModel() { return null; }
    @Override public GeoAnimatable getAnimatable() { return null; }
    @Override public void fireCompileRenderLayersEvent() { }
    @Override public void updateAnimatedTextureFrame(GeoAnimatable animatable) { }
    @Override public boolean firePreRenderEvent(PoseStack stack, BakedGeoModel model, MultiBufferSource buffers, float tick, int light) { return true; }
    @Override public void firePostRenderEvent(PoseStack stack, BakedGeoModel model, MultiBufferSource buffers, float tick, int light) { }
}
