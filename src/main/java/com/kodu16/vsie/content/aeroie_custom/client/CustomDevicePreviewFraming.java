package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceDefinition;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;

/** Measures passive preview geometry after its bone and camera transforms, including off-origin OBJ/Gecko assets. */
final class CustomDevicePreviewFraming {
    record Frame(float scale, float panX, float panY) { }

    private CustomDevicePreviewFraming() { }

    static Frame fit(CustomDeviceDefinition definition, float width, float height, float yaw, float pitch) {
        if (definition == null) return new Frame(36.0F, 0, 0);
        Bounds bounds = new Bounds();
        PoseStack stack = new PoseStack();
        stack.mulPose(Axis.XP.rotationDegrees(pitch));
        stack.mulPose(Axis.YP.rotationDegrees(yaw));
        // Reuse the actual passive renderer so pivots, nested scale, Gecko mirrors and multiple meshes agree.
        if (definition.isGeckoAsset()) CustomGeckoPreview.render(definition, stack, ignored -> bounds, LightTexture.FULL_BRIGHT);
        else CustomDeviceMeshRenderer.render(definition, stack, ignored -> bounds, LightTexture.FULL_BRIGHT);
        if (!Float.isFinite(bounds.minX)) return new Frame(Math.max(1, Math.min(width, height) / 4), 0, 0);
        float spanX = Math.max(0.01F, bounds.maxX - bounds.minX);
        float spanY = Math.max(0.01F, bounds.maxY - bounds.minY);
        float scale = Math.clamp(Math.min(Math.max(1, width) / spanX, Math.max(1, height) / spanY) * 0.78F, 0.00001F, 4096.0F);
        // GUI rendering inverts Y. Center the projected bounds without changing authored model coordinates or gizmos.
        return new Frame(scale, -(bounds.minX + bounds.maxX) * 0.5F * scale,
                (bounds.minY + bounds.maxY) * 0.5F * scale);
    }

    /** Measure the complete selected subtree in the selected bone's own coordinate space. */
    static org.joml.Vector3f groupCenter(CustomDeviceDefinition definition,String group,org.joml.Matrix4f localFromModel) {
        var copy=definition.copy();
        for(var bone:copy.bones) {
            var ancestor=bone;boolean included=false;
            for(int depth=0;ancestor!=null && depth<copy.bones.size();depth++) {
                if(group.equals(ancestor.id)){included=true;break;}ancestor=copy.findBone(ancestor.parent);
            }
            if(!included)bone.model="";
        }
        Bounds bounds=new Bounds(localFromModel);
        if(copy.isGeckoAsset())CustomGeckoPreview.renderSubtree(copy,new PoseStack(),ignored->bounds,LightTexture.FULL_BRIGHT,group);
        else CustomDeviceMeshRenderer.render(copy,new PoseStack(),ignored->bounds,LightTexture.FULL_BRIGHT);
        if(!Float.isFinite(bounds.minX))return null;
        return new org.joml.Vector3f((bounds.minX+bounds.maxX)*.5F,(bounds.minY+bounds.maxY)*.5F,(bounds.minZ+bounds.maxZ)*.5F);
    }

    /** A measurement-only sink: no GPU buffers, animation ticks, or gameplay emitters are created. */
    private static final class Bounds implements VertexConsumer {
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ=Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ=Float.NEGATIVE_INFINITY;
        private final org.joml.Matrix4f localFromModel;
        Bounds(){localFromModel=null;}
        Bounds(org.joml.Matrix4f transform){localFromModel=new org.joml.Matrix4f(transform);}
        @Override public VertexConsumer addVertex(float x, float y, float z) {
            if(localFromModel!=null){var point=localFromModel.transformPosition(new org.joml.Vector3f(x,y,z));x=point.x;y=point.y;z=point.z;}
            if (Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(z)) {
                minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
            }
            return this;
        }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }
}
