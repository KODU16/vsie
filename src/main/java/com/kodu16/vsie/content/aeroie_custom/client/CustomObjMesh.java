package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.WavefrontFaceContract;
import com.kodu16.vsie.content.aeroie_custom.WavefrontBoundsContract;
import com.kodu16.vsie.content.aeroie_custom.WavefrontMaterialContract;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector2f;
import org.joml.Vector3f;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Minimal Wavefront mesh supporting positions, UVs, normals and quad-buffer-compatible polygon fans. */
final class CustomObjMesh {
    static final CustomObjMesh EMPTY = new CustomObjMesh(Map.of(), null);
    private static final int MAX_SOURCE_LINES = 2_000_000;
    private final Map<String, List<DrawVertex>> trianglesByMaterial;
    private final Vector3f center;
    private final Map<List<String>,CustomObjMesh> groupedMeshes = new LinkedHashMap<>();
    private final float localLightRadius;

    private CustomObjMesh(Map<String, List<DrawVertex>> trianglesByMaterial, Vector3f center) {
        this.trianglesByMaterial = trianglesByMaterial;
        this.center = center;
        // The mesh-local light bounds are immutable and need not be scanned again every frame.
        float radius = 1;
        if (center != null)
            for (var vertices : trianglesByMaterial.values())
                for (DrawVertex draw : vertices) radius = Math.max(radius, draw.vertex.position.distance(center));
        localLightRadius = radius;
    }

    static CustomObjMesh load(Path path) throws IOException {
        return load(path, null);
    }

    /** Embedded structures reuse the mesh parser but never resolve external MTL paths. */
    static CustomObjMesh loadMemory(String source) throws IOException {
        return load(null, source);
    }

    private static CustomObjMesh load(Path path, String source) throws IOException {
        List<Vector3f> positions = new ArrayList<>();
        List<Vector2f> uvs = new ArrayList<>();
        List<Vector3f> normals = new ArrayList<>();
        Map<String, List<DrawVertex>> trianglesByMaterial = new LinkedHashMap<>();
        Set<String> emissiveMaterials = new LinkedHashSet<>();
        if (source != null) emissiveMaterials.add("atlas_emissive");
        String currentMaterial = "";
        // Keep the parser safety limit, without collecting diagnostic-only face statistics.
        int lineCount = 0;

        try (BufferedReader reader = source == null ? Files.newBufferedReader(path, StandardCharsets.UTF_8)
                : new BufferedReader(new StringReader(source))) {
            String line;
            while ((line = reader.readLine()) != null) {
                // Refresh/logout can cancel a queued or active parse before it consumes more CPU and memory.
                if ((lineCount & 1023) == 0 && Thread.currentThread().isInterrupted())
                    throw new IOException("OBJ loading cancelled");
                if (++lineCount > MAX_SOURCE_LINES) {
                    throw new IOException("OBJ has too many lines");
                }
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                String[] parts = trimmed.split("\\s+");
                switch (parts[0]) {
                    case "v" -> {
                        positions.add(parseVector3(parts));
                    }
                    case "vt" -> {
                        uvs.add(parseVector2(parts));
                    }
                    case "vn" -> {
                        normals.add(parseVector3(parts));
                    }
                    case "mtllib" -> {
                        // Function: merge emissive flags across every referenced MTL so later libraries cannot erase earlier ones.
                        if (path != null) emissiveMaterials.addAll(loadEmissiveMaterials(path, trimmed));
                    }
                    case "usemtl" -> {
                        String material = trimmed.substring("usemtl".length()).strip();
                        int comment = material.indexOf('#');
                        currentMaterial = (comment >= 0 ? material.substring(0, comment) : material).strip();
                    }
                    case "f" -> appendFace(parts, positions, uvs, normals, trianglesByMaterial, currentMaterial,
                            emissiveMaterials.contains(currentMaterial));
                    default -> {
                        // Other material properties and groups are ignored; textures are resolved from MTL map_Kd links.
                    }
                }
            }
        } catch (NumberFormatException | IndexOutOfBoundsException exception) {
            throw new IOException("Malformed OBJ: " + (path == null ? "embedded structure" : path.getFileName()), exception);
        }
        Map<String, List<DrawVertex>> immutable = new LinkedHashMap<>();
        for (Map.Entry<String, List<DrawVertex>> entry : trianglesByMaterial.entrySet()) {
            immutable.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        return new CustomObjMesh(Collections.unmodifiableMap(immutable), calculateCenter(positions));
    }

    /** Export detached geometry without exposing mutable renderer vertices or accessing GPU state. */
    List<ExportFace> exportFaces() {
        List<ExportFace> result = new ArrayList<>();
        for (var entry : trianglesByMaterial.entrySet()) {
            for (int i = 0; i < entry.getValue().size(); i += 4) {
                float[][] positions = new float[4][3], uv = new float[4][2];
                for (int j = 0; j < 4; j++) {
                    Vertex vertex = entry.getValue().get(i + j).vertex;
                    positions[j] = new float[]{vertex.position.x, vertex.position.y, vertex.position.z};
                    uv[j] = new float[]{vertex.uv.x, vertex.uv.y};
                }
                result.add(new ExportFace(entry.getKey(), positions, uv));
            }
        }
        return result;
    }
    record ExportFace(String material, float[][] positions, float[][] uv) { }

    /** Returns the OBJ-local bounds center used by the editor's center-pivot action. */
    Vector3f center() {
        return center == null ? null : new Vector3f(center);
    }

    /** Returns the OBJ's materials in first-use order so the renderer can pick one texture per material. */
    List<String> materials() {
        return List.copyOf(trianglesByMaterial.keySet());
    }

    /** Re-emit buffered faces into a self-contained atlas OBJ for save-local component snapshots. */
    String embeddedObj(Map<String, float[]> atlasRects) throws IOException {
        java.io.StringWriter source = new java.io.StringWriter();
        int index = 1;
        for (var entry : trianglesByMaterial.entrySet()) {
            float[] rect = atlasRects.get(entry.getKey());
            List<DrawVertex> vertices = entry.getValue();
            for (int start = 0; start < vertices.size(); start += 4) {
                source.write("usemtl " + (vertices.get(start).emissive ? "atlas_emissive" : "atlas") + "\n");
                for (int j = 0; j < 4; j++) {
                    Vector3f v = vertices.get(start + j).vertex.position;
                    source.write(String.format(java.util.Locale.ROOT, "v %.6f %.6f %.6f\n", v.x, v.y, v.z));
                }
                for (int j = 0; j < 4; j++) {
                    Vector2f uv = vertices.get(start + j).vertex.uv;
                    float u = rect[0] + Math.clamp(uv.x, 0, 1) * rect[2];
                    float v = 1 - rect[1] - (1 - Math.clamp(uv.y, 0, 1)) * rect[3];
                    source.write(String.format(java.util.Locale.ROOT, "vt %.7f %.7f\n", u, v));
                }
                for (int j = 0; j < 4; j++) {
                    Vector3f n = vertices.get(start + j).vertex.normal;
                    if (n == null) n = new Vector3f(0, 1, 0);
                    source.write(String.format(java.util.Locale.ROOT, "vn %.6f %.6f %.6f\n", n.x, n.y, n.z));
                }
                source.write("f");
                for (int j = 0; j < 4; j++) source.write(" " + (index + j) + "/" + (index + j) + "/" + (index + j));
                source.write("\n"); index += 4;
                if (index > 160000 || source.getBuffer().length() > com.kodu16.vsie.content.worldobj.WorldObjAsset.MAX_OBJ_BYTES)
                    throw new IOException("OBJ part exceeds the save-local mesh budget");
            }
        }
        return source.toString();
    }

    private static Vector3f calculateCenter(List<Vector3f> positions) {
        List<float[]> vertices = positions.stream()
                .map(position -> new float[]{position.x, position.y, position.z})
                .toList();
        float[] center = WavefrontBoundsContract.center(vertices);
        return center == null ? null : new Vector3f(center[0], center[1], center[2]);
    }

    /** Large meshes reuse static buffers, while wrapped render passes retain the native consumer path. */
    void render(PoseStack poses, net.minecraft.client.renderer.MultiBufferSource buffers,
                net.minecraft.resources.ResourceLocation texture, int light) {
        if (!CustomObjGpu.draw(this, null, false, poses, buffers, texture, light))
            render(poses, buffers.getBuffer(WorldObjRenderTypes.world(texture)), light);
    }

    void renderMaterial(PoseStack poses, net.minecraft.client.renderer.MultiBufferSource buffers,
                        net.minecraft.resources.ResourceLocation texture, String material, int light) {
        if (!CustomObjGpu.draw(this, material, false, poses, buffers, texture, light))
            renderMaterial(poses, buffers.getBuffer(WorldObjRenderTypes.world(texture)), material, light);
    }

    void renderPreview(PoseStack poses, net.minecraft.client.renderer.MultiBufferSource buffers,
                       net.minecraft.resources.ResourceLocation texture) {
        if (!CustomObjGpu.draw(this, null, true, poses, buffers, texture, 0))
            renderLocallyLit(poses, buffers.getBuffer(WorldObjRenderTypes.preview(texture)));
    }

    int vertexCount(String material) {
        if (material != null) return trianglesByMaterial.getOrDefault(material, List.of()).size();
        int count = 0;
        for (var vertices : trianglesByMaterial.values()) count += vertices.size();
        return count;
    }

    // Upload local coordinates once; the GPU shader applies the current bone pose and packed light.
    void writeGpu(VertexConsumer consumer, String material, boolean preview) {
        PoseStack identity = new PoseStack();
        if (preview) renderLocallyLit(identity, consumer);
        else if (material == null) render(identity, consumer, 0);
        else renderMaterial(identity, consumer, material, 0);
    }

    /** Material groups with the same resolved texture share one immutable GPU allocation. */
    CustomObjMesh grouped(List<String> materials) {
        return groupedMeshes.computeIfAbsent(List.copyOf(materials), keys -> {
            List<DrawVertex> merged = new ArrayList<>();
            for (String key : keys) merged.addAll(trianglesByMaterial.getOrDefault(key,List.of()));
            return new CustomObjMesh(Map.of("",merged),center);
        });
    }

    /** Keep UV seams, hard normals and emissive flags in the full-attribute deduplication key. */
    Indexed indexed(String material) {
        var unique = new LinkedHashMap<DrawVertex,Integer>();
        var indices = new it.unimi.dsi.fastutil.ints.IntArrayList();
        var groups = material == null ? trianglesByMaterial.values()
                : List.of(trianglesByMaterial.getOrDefault(material,List.of()));
        for (var vertices : groups) for (int i=0;i+3<vertices.size();i+=4) {
            int[] quad = new int[4];
            for (int j=0;j<4;j++) quad[j]=unique.computeIfAbsent(vertices.get(i+j), ignored -> unique.size());
            indices.add(quad[0]); indices.add(quad[1]); indices.add(quad[2]);
            if (quad[2]!=quad[3]) { indices.add(quad[2]); indices.add(quad[3]); indices.add(quad[0]); }
        }
        return new Indexed(new ArrayList<>(unique.keySet()),indices.toIntArray());
    }
    record Indexed(List<DrawVertex> vertices,int[] indices) {
        void write(VertexConsumer consumer, boolean preview, CustomObjMesh owner, int light) {
            if (!preview) { renderVertices(new PoseStack(),consumer,vertices,light); return; }
            Vector3f origin=owner.center==null?new Vector3f():owner.center;
            for (var draw:vertices) {
                var p=draw.vertex.position; var n=draw.vertex.normal;
                float brightness=draw.emissive?1:com.kodu16.vsie.content.worldobj.WorldObjLocalLight.brightness(
                        p.x,p.y,p.z,n.x,n.y,n.z,origin.x,origin.y,origin.z,owner.localLightRadius);
                int shade=Math.round(255*brightness);
                consumer.addVertex(p.x,p.y,p.z).setColor(shade,shade,shade,255).setUv(draw.vertex.uv.x,1-draw.vertex.uv.y);
            }
        }
    }
    void closeGpu() {
        CustomObjGpu.release(this);
        groupedMeshes.values().forEach(CustomObjMesh::closeGpu);
        groupedMeshes.clear();
    }

    void render(PoseStack poseStack, VertexConsumer consumer, int light) {
        for (List<DrawVertex> materialTriangles : trianglesByMaterial.values()) {
            renderVertices(poseStack, consumer, materialTriangles, light);
        }
    }

    /** GUI-only point lighting writes exactly POSITION_TEX_COLOR, without world lightmap attributes. */
    void renderLocallyLit(PoseStack poseStack, VertexConsumer consumer) {
        PoseStack.Pose pose = poseStack.last();
        Vector3f origin = center == null ? new Vector3f() : center;
        for (var vertices : trianglesByMaterial.values()) {
            for (DrawVertex draw : vertices) {
                Vertex vertex = draw.vertex;
                Vector3f p = vertex.position, n = vertex.normal;
                float brightness = draw.emissive ? 1 : com.kodu16.vsie.content.worldobj.WorldObjLocalLight.brightness(
                        p.x, p.y, p.z, n.x, n.y, n.z, origin.x, origin.y, origin.z, localLightRadius);
                int shade = Math.round(255 * brightness);
                consumer.addVertex(pose.pose(), p.x, p.y, p.z).setColor(shade, shade, shade, 255)
                        .setUv(vertex.uv.x, 1 - vertex.uv.y);
            }
        }
    }

    void renderMaterial(PoseStack poseStack, VertexConsumer consumer, String material, int light) {
        List<DrawVertex> materialTriangles = trianglesByMaterial.get(material);
        if (materialTriangles != null && !materialTriangles.isEmpty()) {
            renderVertices(poseStack, consumer, materialTriangles, light);
        }
    }

    private static void renderVertices(PoseStack poseStack, VertexConsumer consumer,
                                       List<DrawVertex> materialTriangles, int light) {
        PoseStack.Pose pose = poseStack.last();
        for (DrawVertex drawVertex : materialTriangles) {
            Vertex vertex = drawVertex.vertex;
            consumer.addVertex(pose.pose(), vertex.position.x, vertex.position.y, vertex.position.z)
                    .setColor(255, 255, 255, 255)
                    .setUv(vertex.uv.x, 1.0F - vertex.uv.y)
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(drawVertex.emissive ? LightTexture.FULL_BRIGHT : light)
                    .setNormal(pose, vertex.normal.x, vertex.normal.y, vertex.normal.z);
        }
    }


    private static void appendFace(String[] parts, List<Vector3f> positions, List<Vector2f> uvs,
                                   List<Vector3f> normals, Map<String, List<DrawVertex>> trianglesByMaterial,
                                   String material,
                                   boolean emissive) throws IOException {
        if (parts.length < 4) {
            return;
        }
        List<Vertex> face = new ArrayList<>(parts.length - 1);
        for (int index = 1; index < parts.length; index++) {
            face.add(parseVertex(parts[index], positions, uvs, normals));
        }
        int[] fan = WavefrontFaceContract.quadCompatibleTriangleFan(face.size());
        for (int index = 0; index < fan.length; index += 4) {
            Vertex a = face.get(fan[index]);
            Vertex b = face.get(fan[index + 1]);
            Vertex c = face.get(fan[index + 2]);
            Vertex d = face.get(fan[index + 3]);
            Vector3f faceNormal = new Vector3f(b.position).sub(a.position)
                    .cross(new Vector3f(c.position).sub(a.position));
            if (faceNormal.lengthSquared() <= 1.0E-8F) {
                // Function: skip zero-area face fragments instead of rendering arbitrary fallback planes.
                continue;
            }
            faceNormal.normalize();
            List<DrawVertex> materialTriangles = trianglesByMaterial.computeIfAbsent(material,
                    ignored -> new ArrayList<>());
            materialTriangles.add(new DrawVertex(a.withFallbackNormal(faceNormal), emissive));
            materialTriangles.add(new DrawVertex(b.withFallbackNormal(faceNormal), emissive));
            materialTriangles.add(new DrawVertex(c.withFallbackNormal(faceNormal), emissive));
            materialTriangles.add(new DrawVertex(d.withFallbackNormal(faceNormal), emissive));
        }
    }

    private static Set<String> loadEmissiveMaterials(Path objPath, String mtllibLine) throws IOException {
        String libraries = mtllibLine.substring("mtllib".length()).strip();
        int comment = libraries.indexOf('#');
        libraries = (comment >= 0 ? libraries.substring(0, comment) : libraries).strip();
        if (libraries.isEmpty() || objPath.getParent() == null) {
            return Set.of();
        }
        Set<String> materials = new LinkedHashSet<>();
        for (String library : libraries.split("\\s+")) {
            Path mtlPath = objPath.getParent().resolve(library).normalize();
            if (Files.isRegularFile(mtlPath)) {
                materials.addAll(WavefrontMaterialContract.emissiveMaterials(
                        Files.readString(mtlPath, StandardCharsets.UTF_8)));
            }
        }
        return materials;
    }

    private static Vertex parseVertex(String token, List<Vector3f> positions, List<Vector2f> uvs,
                                      List<Vector3f> normals) throws IOException {
        String[] indices = token.split("/", -1);
        Vector3f position = positions.get(resolveIndex(indices[0], positions.size()));
        Vector2f uv = indices.length > 1 && !indices[1].isEmpty()
                ? uvs.get(resolveIndex(indices[1], uvs.size())) : new Vector2f();
        Vector3f normal = indices.length > 2 && !indices[2].isEmpty()
                ? normals.get(resolveIndex(indices[2], normals.size())) : null;
        return new Vertex(new Vector3f(position), new Vector2f(uv), normal == null ? null : new Vector3f(normal));
    }

    private static int resolveIndex(String value, int size) throws IOException {
        int parsed = Integer.parseInt(value);
        int resolved = parsed > 0 ? parsed - 1 : size + parsed;
        if (resolved < 0 || resolved >= size) {
            throw new IOException("OBJ index is out of range");
        }
        return resolved;
    }

    private static Vector3f parseVector3(String[] parts) {
        return new Vector3f(Float.parseFloat(parts[1]), Float.parseFloat(parts[2]), Float.parseFloat(parts[3]));
    }

    private static Vector2f parseVector2(String[] parts) {
        return new Vector2f(Float.parseFloat(parts[1]), Float.parseFloat(parts[2]));
    }

    private record Vertex(Vector3f position, Vector2f uv, Vector3f normal) {
        private Vertex withFallbackNormal(Vector3f fallback) {
            return normal == null ? new Vertex(position, uv, new Vector3f(fallback)) : this;
        }
    }

    private record DrawVertex(Vertex vertex, boolean emissive) {
    }

}
