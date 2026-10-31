package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.vsie;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import java.io.IOException;
import java.util.*;

/** Immutable OBJ vertices live on the GPU; per-instance poses and lights remain uniforms. */
@SuppressWarnings("removal")
@EventBusSubscriber(modid = vsie.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class CustomObjGpu {
    private static final int MIN_VERTICES = 4096;
    private static final long MAX_BYTES = 128L * 1024 * 1024;
    private record Key(CustomObjMesh mesh, String material, boolean preview) { }
    private record Entry(VertexBuffer buffer, long bytes) { }
    private static final LinkedHashMap<Key, Entry> CACHE = new LinkedHashMap<>(16, .75f, true);
    private static long bytes;
    private static ShaderInstance shader;

    private CustomObjGpu() { }

    @SubscribeEvent
    public static void shaders(RegisterShadersEvent event) throws IOException {
        // Resource reloads discard GPU buffers without invalidating exportable CPU geometry.
        clear();
        shader = null;
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(vsie.ID, "obj_static"), DefaultVertexFormat.NEW_ENTITY),
                loaded -> shader = loaded);
    }

    static boolean draw(CustomObjMesh mesh, String material, boolean preview, PoseStack poses,
                        MultiBufferSource buffers, ResourceLocation texture, int light) {
        int count = mesh.vertexCount(material);
        // Wrapped consumers own outline/crumbling passes; small meshes benefit more from native batching.
        if (count < MIN_VERTICES || !(buffers instanceof MultiBufferSource.BufferSource source)
                || (!preview && shader == null)) return false;
        long size = (long) count * (preview ? DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize()
                : DefaultVertexFormat.NEW_ENTITY.getVertexSize());
        if (size > MAX_BYTES) return false;
        Key key = new Key(mesh, material, preview);
        Entry entry = CACHE.get(key);
        if (entry == null) {
            while (bytes + size > MAX_BYTES && !CACHE.isEmpty()) {
                var iterator = CACHE.entrySet().iterator();
                Entry oldest = iterator.next().getValue();
                iterator.remove(); bytes -= oldest.bytes; oldest.buffer.close();
            }
            VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            try (ByteBufferBuilder arena = new ByteBufferBuilder((int) Math.min(size, 1024 * 1024))) {
                BufferBuilder builder = new BufferBuilder(arena, VertexFormat.Mode.QUADS,
                        preview ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.NEW_ENTITY);
                mesh.writeGpu(builder, material, preview);
                buffer.bind();
                buffer.upload(builder.buildOrThrow());
            } catch (RuntimeException | Error error) {
                buffer.close(); throw error;
            } finally { VertexBuffer.unbind(); }
            entry = new Entry(buffer, size); CACHE.put(key, entry); bytes += size;
        }
        // Flush preceding geometry before immediate draws, retaining GUI/world depth ordering.
        source.endBatch();
        RenderType type = preview ? WorldObjRenderTypes.preview(texture) : WorldObjRenderTypes.world(texture);
        ShaderInstance previous = RenderSystem.getShader();
        type.setupRenderState();
        try {
            ShaderInstance active = preview ? RenderSystem.getShader() : shader;
            Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix());
            if (preview) modelView.mul(poses.last().pose());
            else {
                RenderSystem.setShader(() -> shader);
                shader.safeGetUniform("ObjPose").set(poses.last().pose());
                shader.safeGetUniform("ObjNormal").set(poses.last().normal());
                shader.safeGetUniform("ObjLight").set((float) (light & 65535), (float) (light >>> 16));
            }
            entry.buffer.bind();
            entry.buffer.drawWithShader(modelView, RenderSystem.getProjectionMatrix(), active);
        } finally {
            VertexBuffer.unbind(); type.clearRenderState();
            RenderSystem.setShader(() -> previous);
        }
        return true;
    }

    /** Called by model replacement, editor refresh and session shutdown. */
    static void release(CustomObjMesh mesh) {
        var iterator = CACHE.entrySet().iterator();
        while (iterator.hasNext()) {
            var item = iterator.next();
            if (item.getKey().mesh == mesh) {
                bytes -= item.getValue().bytes; item.getValue().buffer.close(); iterator.remove();
            }
        }
    }

    static void clear() {
        CACHE.values().forEach(entry -> entry.buffer.close()); CACHE.clear(); bytes = 0;
    }
}
