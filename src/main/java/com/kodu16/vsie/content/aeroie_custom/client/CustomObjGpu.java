package com.kodu16.vsie.content.aeroie_custom.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import java.util.*;

/** Immutable OBJ vertices stay resident on the GPU while each draw uses the active render type. */
@SuppressWarnings("removal")
public final class CustomObjGpu {
    // Small parts are grouped by texture across the complete device.
    static final int MIN_VERTICES = 4096;
    private static final long MAX_BYTES = 128L * 1024 * 1024;
    private record Key(CustomObjMesh mesh, String material, boolean preview, int light) { }
    private record Entry(VertexBuffer buffer, long bytes) { }
    private static final LinkedHashMap<Key, Entry> CACHE = new LinkedHashMap<>(16, .75f, true);
    private static long bytes;
    private static long draws,hits,uploads,fallbacks,wrappedDraws,uploadNanos,drawNanos,nextReport;
    private static final Map<String,Long> FALLBACKS = new LinkedHashMap<>();

    private CustomObjGpu() { }

    static boolean draw(CustomObjMesh mesh, String material, boolean preview, PoseStack poses,
                        MultiBufferSource buffers, ResourceLocation texture, int light) {
        // ReforgedPlay owns the render pass and projection during playback and video export.
        if (!preview && com.kodu16.vsie.integration.replay.ReplayAssets.active()) return fallback("replay");
        int count = mesh.vertexCount(material);
        // Wrapped consumers own outline/crumbling passes; small meshes benefit more from native batching.
        if (count < MIN_VERTICES) return fallback("small_mesh");
        // Iris shader packs must route OBJ geometry through their entity render-type wrappers.
        // Iris supplies a BufferSourceWrapper rather than the vanilla BufferSource.  A static VBO draw
        // does not need a VertexConsumer, so keep the GPU path and flush only an unwrapped source.
        MultiBufferSource.BufferSource source = unwrapBufferSource(buffers);
        if (source == null) return fallback("unknown_wrapper:" + buffers.getClass().getName());
        boolean wrapped = source != buffers;
        if (wrapped) wrappedDraws++;
        long drawStarted=System.nanoTime();
        long size = (long) count * (preview ? DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize()
                : DefaultVertexFormat.NEW_ENTITY.getVertexSize());
        if (size > MAX_BYTES) return fallback("budget");
        Key key = new Key(mesh, material, preview, preview ? 0 : light);
        Entry entry = CACHE.get(key);
        if (entry == null) {
            long uploadStarted=System.nanoTime();
            var indexed=mesh.indexed(material);
            var format=preview?DefaultVertexFormat.POSITION_TEX_COLOR:DefaultVertexFormat.NEW_ENTITY;
            size=(long)indexed.vertices().size()*format.getVertexSize()+(long)indexed.indices().length*4;
            while (bytes + size > MAX_BYTES && !CACHE.isEmpty()) {
                var iterator = CACHE.entrySet().iterator();
                Entry oldest = iterator.next().getValue();
                iterator.remove(); bytes -= oldest.bytes; oldest.buffer.close();
            }
            VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            try (ByteBufferBuilder arena = new ByteBufferBuilder((int)Math.max(256,size));
                 ByteBufferBuilder indexArena = new ByteBufferBuilder(Math.max(4,indexed.indices().length*4))) {
                BufferBuilder builder = new BufferBuilder(arena,VertexFormat.Mode.TRIANGLES,format);
                indexed.write(builder,preview,mesh,light);
                try (MeshData vertices=builder.buildOrThrow()) {
                    long address=indexArena.reserve(indexed.indices().length*4);
                    for (int i=0;i<indexed.indices().length;i++) org.lwjgl.system.MemoryUtil.memPutInt(address+i*4L,indexed.indices()[i]);
                    try (var indexData=indexArena.build()) {
                        // VertexBuffer consumes this view synchronously; the owning arenas close afterward.
                        MeshData indexedData=new MeshData(null,new MeshData.DrawState(format,indexed.vertices().size(),
                                indexed.indices().length,VertexFormat.Mode.TRIANGLES,VertexFormat.IndexType.INT)) {
                            @Override public java.nio.ByteBuffer vertexBuffer() { return vertices.vertexBuffer(); }
                            @Override public java.nio.ByteBuffer indexBuffer() { return indexData.byteBuffer(); }
                            @Override public void close() { }
                        };
                        buffer.bind(); buffer.upload(indexedData);
                    }
                }
            } catch (RuntimeException | Error error) {
                buffer.close(); throw error;
            } finally { VertexBuffer.unbind(); }
            uploads++; uploadNanos+=System.nanoTime()-uploadStarted;
            com.mojang.logging.LogUtils.getLogger().info("[AeroIE OBJ] upload expandedVertices={} uniqueVertices={} triangleIndices={} bytes={} preview={}",
                    count,indexed.vertices().size(),indexed.indices().length,size,preview);
            entry = new Entry(buffer, size); CACHE.put(key, entry); bytes += size;
        } else hits++;
        // Flush preceding geometry before immediate draws, retaining GUI/world depth ordering.
        RenderType type = preview ? WorldObjRenderTypes.preview(texture) : WorldObjRenderTypes.world(texture);
        // GUI order needs a full flush; opaque world meshes only flush their compatible texture batch.
        if (source != null) {
            // Wrapped Iris sources can defer every RenderType, so flush their complete group before
            // the immediate VBO draw.  Native sources retain the narrower texture-batch flush.
            if (wrapped || preview) source.endBatch(); else source.endBatch(type);
        }
        ShaderInstance previous = RenderSystem.getShader();
        type.setupRenderState();
        try {
            ShaderInstance active = RenderSystem.getShader();
            Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix());
            modelView.mul(poses.last().pose());
            entry.buffer.bind();
            entry.buffer.drawWithShader(modelView, RenderSystem.getProjectionMatrix(), active);
        } finally {
            VertexBuffer.unbind(); type.clearRenderState();
            RenderSystem.setShader(() -> previous);
        }
        draws++; drawNanos+=System.nanoTime()-drawStarted; report();
        return true;
    }

    /** Unwrap Iris' public BufferSourceWrapper without a hard compile-time Iris dependency. */
    private static MultiBufferSource.BufferSource unwrapBufferSource(MultiBufferSource buffers) {
        MultiBufferSource current = buffers;
        for (int depth = 0; depth < 4; depth++) {
            if (current instanceof MultiBufferSource.BufferSource nativeSource) return nativeSource;
            try {
                var method = current.getClass().getMethod("getOriginal");
                Object original = method.invoke(current);
                if (!(original instanceof MultiBufferSource next) || next == current) return null;
                current = next;
            } catch (ReflectiveOperationException | SecurityException ignored) {
                return null;
            }
        }
        return null;
    }

    /** Aggregated ten-second diagnostics avoid a log line per face or per render call. */
    private static boolean fallback(String reason) {
        fallbacks++; FALLBACKS.merge(reason,1L,Long::sum); report(); return false;
    }
    private static void report() {
        long now=System.nanoTime();
        if (nextReport==0) { nextReport=now+10_000_000_000L; return; }
        if (now<nextReport) return;
        com.mojang.logging.LogUtils.getLogger().info("[AeroIE OBJ] draws={} cacheHits={} uploads={} wrappedGpu={} fallback={} uploadMs={} submitMs={} residentMiB={} reasons={}",
                draws,hits,uploads,wrappedDraws,fallbacks,uploadNanos/1e6,drawNanos/1e6,bytes/1048576.0,FALLBACKS);
        draws=hits=uploads=fallbacks=wrappedDraws=uploadNanos=drawNanos=0; FALLBACKS.clear();nextReport=now+10_000_000_000L;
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
