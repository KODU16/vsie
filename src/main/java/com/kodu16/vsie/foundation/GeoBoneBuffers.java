package com.kodu16.vsie.foundation;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.util.RenderUtil;
import java.util.*;

/** Bone-local rigid geometry. The live pose still carries animations, camera zoom and Sable interpolation. */
public final class GeoBoneBuffers {
    private static final IdentityHashMap<GeoBone, Shape> shapes = new IdentityHashMap<>();
    private static final LinkedHashMap<Key, Entry> buffers = new LinkedHashMap<>(64,.75f,true);
    private static final long LIMIT = 64L << 20;
    private static long bytes, hits, uploads, culled, reduced, detailed, nextLog;
    private record Key(Shape shape, int light, int detail) {}
    private record Entry(VertexBuffer buffer, long bytes) {}
    private static final class Shape {
        final List<GeoCube> full, medium = new ArrayList<>(), coarse = new ArrayList<>();
        final Vector3f center = new Vector3f();
        float radius;
        Shape(GeoBone bone) {
            full = bone.getCubes();
            Vector3f min = new Vector3f(Float.POSITIVE_INFINITY), max = new Vector3f(Float.NEGATIVE_INFINITY);
            var stack = new PoseStack();
            float biggest = -1;
            GeoCube primary = null;
            for (var cube : full) {
                stack.pushPose();
                RenderUtil.translateToPivotPoint(stack,cube);
                RenderUtil.rotateMatrixAroundCube(stack,cube);
                RenderUtil.translateAwayFromPivotPoint(stack,cube);
                var lo = new Vector3f(Float.POSITIVE_INFINITY);
                var hi = new Vector3f(Float.NEGATIVE_INFINITY);
                for (var quad : cube.quads()) if (quad != null) for (var vertex : quad.vertices()) {
                    var point = stack.last().pose().transformPosition(new Vector3f(vertex.position()));
                    min.min(point); max.max(point); lo.min(point); hi.max(point);
                }
                stack.popPose();
                if (!lo.isFinite()) continue;
                float span = hi.distance(lo);
                if (span > biggest) { biggest = span; primary = cube; }
                if (span >= .125f) medium.add(cube);
                if (span >= .5f) coarse.add(cube);
            }
            if (primary != null) {
                if (medium.isEmpty()) medium.add(primary);
                if (coarse.isEmpty()) coarse.add(primary);
                min.add(max,center).mul(.5f);
                radius = center.distance(max) + .02f;
            }
        }
    }

    // Test only lateral planes: distant ships deliberately bypass the vanilla far plane.
    static List<GeoCube> visible(GeoBone bone, PoseStack poses) {
        if (shapes.size() > 4096) clear();
        var shape = shapes.computeIfAbsent(bone, Shape::new);
        var projection = RenderSystem.getProjectionMatrix();
        if (projection.m23() != -1f || shape.radius == 0) return shape.full;
        var clip = new Matrix4f(projection).mul(RenderSystem.getModelViewMatrix()).mul(poses.last().pose());
        var p = clip.transform(new Vector4f(shape.center,1));
        float sx = clip.getRow(0,new Vector4f()).setComponent(3,0).length();
        float sy = clip.getRow(1,new Vector4f()).setComponent(3,0).length();
        float sw = clip.getRow(3,new Vector4f()).setComponent(3,0).length();
        float nearest = p.w - shape.radius * sw;
        if (p.w + shape.radius * sw < 0 || Math.abs(p.x) > p.w + shape.radius*(sx+sw)
                || Math.abs(p.y) > p.w + shape.radius*(sy+sw)) {
            culled++; return List.of();
        }
        if (!(nearest > 0)) return shape.full;
        // Use the largest projected scale, including spyglass, asymmetric zoom and nonuniform transforms.
        var client = Minecraft.getInstance();
        // Spyglasses force full detail. Other zoom implementations can also narrow the active projection.
        double normal = 1.0 / Math.tan(Math.toRadians(client.options.fov().get() * .5));
        if ((client.player != null && client.player.isScoping()) || Math.abs(projection.m11()) > normal * 1.10) {
            detailed++;
            return shape.full;
        }
        var window = client.getWindow();
        float pixels = Math.max(sx*window.getWidth(),sy*window.getHeight())*.5f/nearest;
        var selected = pixels < 1.5f ? shape.coarse : pixels < 6f ? shape.medium : shape.full;
        if (selected.size() < shape.full.size()) reduced++;
        return selected;
    }

    interface Bake { void emit(PoseStack stack, VertexConsumer consumer); }
    static boolean draw(GeoBone bone, List<GeoCube> cubes, PoseStack stack, RenderType type, int light, Bake bake) {
        var shape = shapes.get(bone);
        if (shape == null || cubes.size() < 8 || type == null || type.format()!=DefaultVertexFormat.NEW_ENTITY
                || type.mode()!=VertexFormat.Mode.QUADS) return false;
        var key = new Key(shape,light,cubes==shape.full?0:cubes==shape.medium?1:2);
        var entry = buffers.get(key);
        if (entry == null) {
            // Bake with GeckoLib's own UV, pivot, normal and flat-face correction logic.
            try (var arena = new ByteBufferBuilder(8192)) {
                var builder = new BufferBuilder(arena,type.mode(),type.format());
                bake.emit(new PoseStack(),builder);
                var data = builder.build();
                if (data == null) return true;
                long size = data.vertexBuffer().remaining();
                if (size > LIMIT) { data.close(); return false; }
                while (bytes+size>LIMIT || buffers.size()>=512) {
                    var oldest = buffers.pollFirstEntry().getValue();
                    oldest.buffer.close(); bytes-=oldest.bytes;
                }
                var gpu = new VertexBuffer(VertexBuffer.Usage.STATIC);
                try { gpu.bind(); gpu.upload(data); }
                catch (RuntimeException | Error ex) { gpu.close(); throw ex; }
                finally { VertexBuffer.unbind(); }
                entry = new Entry(gpu,size);
                buffers.put(key,entry); bytes+=size; uploads++;
            }
        } else hits++;
        var previous = RenderSystem.getShader();
        type.setupRenderState();
        try {
            var shader = RenderSystem.getShader();
            if (shader == null) return false;
            entry.buffer.bind();
            entry.buffer.drawWithShader(new Matrix4f(RenderSystem.getModelViewMatrix()).mul(stack.last().pose()),
                    RenderSystem.getProjectionMatrix(),shader);
        } finally {
            VertexBuffer.unbind(); type.clearRenderState(); RenderSystem.setShader(()->previous);
        }
        return true;
    }

    static void report() {
        long now=System.nanoTime();
        if (now<nextLog) return;
        if (nextLog!=0) com.mojang.logging.LogUtils.getLogger().info(
                "[AeroIE Geo] hits={} uploads={} culledBones={} reducedBones={} zoomFullBones={} bytes={}",hits,uploads,culled,reduced,detailed,bytes);
        hits=uploads=culled=reduced=detailed=0; nextLog=now+10_000_000_000L;
    }

    public static void clear() {
        if (!RenderSystem.isOnRenderThread()) { RenderSystem.recordRenderCall(GeoBoneBuffers::clear); return; }
        buffers.values().forEach(e->e.buffer.close());
        buffers.clear(); shapes.clear(); bytes=0;
    }
}
