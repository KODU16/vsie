package com.kodu16.vsie.content.aeroie_custom.client;

import com.google.gson.*;
import com.kodu16.vsie.content.aeroie_custom.*;
import org.joml.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;


/** Writes editable GeckoLib projects, with native cubes or texture-baked OBJ planes and original bone groups. */
final class CustomDeviceBlockbenchExporter {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String[] SIDES = {"north", "east", "south", "west", "up", "down"};
    private CustomDeviceBlockbenchExporter() { }

    static void export(CustomDeviceDefinition source, String folder, String name) throws IOException {
        var definition = source.copy(); definition.normalizeAndValidate();
        String id = CustomDeviceStorage.definitionId(name);
        String relative = CustomDeviceStorage.normalizeRelativePath(folder);
        if (relative.isBlank()) relative = "geckolib/" + id;
        Path root = CustomDeviceStorage.ensureRootForDeviceType(definition.deviceType);
        Path directory = root.resolve(relative).normalize();
        if (!directory.startsWith(root)) throw new IOException("Export destination escapes device root");
        JsonObject geometry;
        BufferedImage texture;
        if (definition.isGeckoAsset()) {
            // Revalidate edited files before linking their hierarchy into a project tree.
            CustomGeckoAsset.importModel(definition.deviceType, definition.id, definition.geckoModel, definition.geckoTexture);
            geometry = CustomGeckoAsset.readGeometry(CustomDeviceStorage.resolveResource(definition.deviceType, definition.geckoModel), !"decoration".equals(definition.deviceType)).deepCopy();
            texture = readImage(CustomDeviceStorage.resolveResource(definition.deviceType, definition.geckoTexture));
        } else {
            Baked baked = bakeObj(definition); geometry = baked.geometry; texture = baked.texture;
        }
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        if (!ImageIO.write(texture, "png", png)) throw new IOException("No PNG encoder available");
        JsonObject project = project(id, geometry, png.toByteArray());
        JsonObject document = new JsonObject(); document.addProperty("format_version", "1.12.0");
        JsonArray geometries = new JsonArray(); geometries.add(geometry); document.add("minecraft:geometry", geometries);
        // Validate all selected resources before publishing any output file.
        byte[] animation = null;
        if (!definition.fireAnimation.isBlank()) {
            CustomTurretAnimationResources.validate(definition.deviceType, definition.fireAnimation);
            animation = Files.readAllBytes(CustomDeviceStorage.resolveResource(definition.deviceType, definition.fireAnimation));
        }
        // Publish each completed file through a temporary sibling.
        Files.createDirectories(directory);
        publish(directory.resolve(id + ".png"), png.toByteArray());
        publish(directory.resolve(id + ".geo.json"), JSON.toJson(document).getBytes(StandardCharsets.UTF_8));
        publish(directory.resolve(id + ".bbmodel"), JSON.toJson(project).getBytes(StandardCharsets.UTF_8));
        // Keep an existing firing clip alongside exported geometry so it can be rebound after Blockbench editing.
        if (animation != null) publish(directory.resolve(id + ".animation.json"), animation);
    }

    private static void publish(Path target, byte[] data) throws IOException {
        Path temp = Files.createTempFile(target.getParent(), "aeroie_bb_", ".tmp");
        try {
            Files.write(temp, data);
            try { Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException exception) { Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
    }
    private static BufferedImage readImage(Path path) throws IOException {
        if (!Files.isRegularFile(path) || Files.size(path) > 32L * 1024 * 1024) throw new IOException("Missing or oversized texture: " + path);
        // Read dimensions first so a compressed image cannot allocate an unbounded bitmap.
        try (var input = ImageIO.createImageInputStream(path.toFile())) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Unsupported texture: " + path);
            var reader = readers.next();
            try {
                reader.setInput(input);
                if (reader.getWidth(0) > 8192 || reader.getHeight(0) > 8192) throw new IOException("Texture exceeds 8192 pixels");
                return reader.read(0);
            } finally { reader.dispose(); }
        }
    }
    private static JsonArray array(float... values) {
        JsonArray a = new JsonArray(); for (float value : values) a.add(value); return a;
    }
    private static float[] vector(JsonObject object, String key) {
        if (!object.has(key)) return new float[]{0, 0, 0};
        JsonArray a = object.getAsJsonArray(key);
        return new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
    }
    private static JsonArray flip(float[] v) { return array(-v[0], v[1], v[2]); }
    private static JsonArray rotation(float[] v) { return array(-v[0], -v[1], v[2]); }
    private static String uuid() { return UUID.randomUUID().toString(); }

    private static JsonObject project(String id, JsonObject geometry, byte[] png) {
        JsonObject description = geometry.getAsJsonObject("description");
        int w = description.get("texture_width").getAsInt(), h = description.get("texture_height").getAsInt();
        JsonObject model = new JsonObject(), meta = new JsonObject();
        meta.addProperty("format_version", "4.10"); meta.addProperty("model_format", "geckolib_model"); meta.addProperty("box_uv", false);
        model.add("meta", meta); model.addProperty("name", id); model.addProperty("model_identifier", id);
        model.addProperty("geckolib_modid", "vsie"); model.addProperty("geckolib_model_type", "Block");
        JsonObject resolution = new JsonObject(); resolution.addProperty("width", w); resolution.addProperty("height", h); model.add("resolution", resolution);
        JsonArray elements = new JsonArray(), outliner = new JsonArray(); Map<String, JsonObject> groups = new LinkedHashMap<>();
        for (var entry : geometry.getAsJsonArray("bones")) {
            JsonObject bone = entry.getAsJsonObject(), group = new JsonObject();
            String name = bone.get("name").getAsString(); group.addProperty("name", name); group.addProperty("uuid", uuid());
            group.add("origin", flip(vector(bone, "pivot"))); group.add("rotation", rotation(vector(bone, "rotation")));
            group.addProperty("export", true); group.addProperty("visibility", true); group.addProperty("isOpen", true); group.add("children", new JsonArray()); groups.put(name, group);
        }
        for (var entry : geometry.getAsJsonArray("bones")) {
            JsonObject bone = entry.getAsJsonObject(), group = groups.get(bone.get("name").getAsString());
            if (bone.has("cubes")) for (var raw : bone.getAsJsonArray("cubes")) {
                JsonObject cube = cube(raw.getAsJsonObject(), bone); elements.add(cube); group.getAsJsonArray("children").add(cube.get("uuid"));
            }
            if (bone.has("parent")) groups.get(bone.get("parent").getAsString()).getAsJsonArray("children").add(group);
            else outliner.add(group);
        }
        model.add("elements", elements); model.add("outliner", outliner); model.add("animations", new JsonArray());
        JsonObject texture = new JsonObject(); texture.addProperty("name", id + ".png"); texture.addProperty("id", "0"); texture.addProperty("uuid", uuid());
        texture.addProperty("width", w); texture.addProperty("height", h); texture.addProperty("uv_width", w); texture.addProperty("uv_height", h);
        texture.addProperty("mode", "bitmap"); texture.addProperty("internal", true); texture.addProperty("saved", true);
        texture.addProperty("source", "data:image/png;base64," + Base64.getEncoder().encodeToString(png));
        JsonArray textures = new JsonArray(); textures.add(texture); model.add("textures", textures); return model;
    }

    private static JsonObject cube(JsonObject raw, JsonObject bone) {
        float[] o = vector(raw, "origin"), size = vector(raw, "size");
        JsonObject cube = new JsonObject(); cube.addProperty("type", "cube"); cube.addProperty("uuid", uuid());
        cube.addProperty("name", bone.get("name").getAsString()); cube.add("from", array(-o[0] - size[0], o[1], o[2]));
        cube.add("to", array(-o[0], o[1] + size[1], o[2] + size[2])); cube.add("origin", flip(vector(raw, "pivot")));
        cube.add("rotation", rotation(vector(raw, "rotation"))); cube.addProperty("autouv", 0); cube.addProperty("export", true); cube.addProperty("visibility", true);
        cube.addProperty("inflate", raw.has("inflate") ? raw.get("inflate").getAsFloat() : bone.has("inflate") ? bone.get("inflate").getAsFloat() : 0);
        cube.addProperty("mirror_uv", raw.has("mirror") ? raw.get("mirror").getAsBoolean() : bone.has("mirror") && bone.get("mirror").getAsBoolean());
        JsonElement uv = raw.get("uv"); boolean box = uv != null && uv.isJsonArray(); cube.addProperty("box_uv", box);
        if (box) cube.add("uv_offset", uv.deepCopy());
        JsonObject faces = new JsonObject();
        for (String side : SIDES) {
            JsonObject face = new JsonObject();
            if (box) { face.add("uv", array(0, 0, 0, 0)); face.addProperty("texture", 0); }
            else if (uv != null && uv.isJsonObject() && uv.getAsJsonObject().has(side)) {
                JsonObject f = uv.getAsJsonObject().getAsJsonObject(side); JsonArray a = f.getAsJsonArray("uv"), b = f.getAsJsonArray("uv_size");
                float x = a.get(0).getAsFloat(), y = a.get(1).getAsFloat();
                float dx = b == null ? defaultUvSize(side, size)[0] : b.get(0).getAsFloat();
                float dy = b == null ? defaultUvSize(side, size)[1] : b.get(1).getAsFloat();
                face.add("uv", side.equals("up") || side.equals("down") ? array(x + dx, y + dy, x, y) : array(x, y, x + dx, y + dy));
                face.addProperty("texture", 0); if (f.has("uv_rotation")) face.add("rotation", f.get("uv_rotation"));
            } else { face.add("uv", array(0, 0, 0, 0)); face.add("texture", JsonNull.INSTANCE); }
            faces.add(side, face);
        }
        cube.add("faces", faces); return cube;
    }
    private static float[] defaultUvSize(String side, float[] size) {
        return switch (side) { case "up", "down" -> new float[]{size[0], size[2]}; case "east", "west" -> new float[]{size[2], size[1]}; default -> new float[]{size[0], size[1]}; };
    }
    private record Baked(JsonObject geometry, BufferedImage texture) { }
    private record Patch(JsonObject bone, Vector3f origin, float width, float height, Vector3f angles,
                         BufferedImage pixels) { }
    private record Placement(Patch patch, int x, int y) { }

    private static Baked bakeObj(CustomDeviceDefinition definition) throws IOException {
        JsonArray bones = new JsonArray(); Map<String, Matrix4f> poses = new HashMap<>();
        List<Patch> patches = new ArrayList<>(); Map<Path, BufferedImage> textures = new HashMap<>();
        long pixelBudget = 0; int budgetedPatches = 0;
        for (var bone : definition.bones) {
            Matrix4f pose = pose(definition, bone, poses);
            Vector3f pivot = convert(pose.transformPosition(new Vector3f(bone.pivot)));
            JsonObject raw = new JsonObject(); raw.addProperty("name", bone.id);
            if (!bone.parent.isBlank()) raw.addProperty("parent", bone.parent);
            raw.add("pivot", array(-pivot.x, pivot.y, pivot.z)); raw.add("cubes", new JsonArray()); bones.add(raw);
            // Functional point bones have no meshes: retain their bind orientation after baking ancestor transforms.
            if (CustomDeviceDefinition.isFirepointBoneGroup(bone.id) || CustomDeviceDefinition.isFlamepointBoneGroup(bone.id)
                    || CustomDeviceDefinition.isTrailpointBoneGroup(bone.id)) {
                Matrix4f oriented = new Matrix4f().rotateY((float)java.lang.Math.PI).mul(pose).rotateY((float)java.lang.Math.PI);
                Vector3f angles = oriented.getUnnormalizedRotation(new Quaternionf()).getEulerAnglesZYX(new Vector3f()).mul(180F / (float)java.lang.Math.PI);
                raw.add("rotation", rotation(new float[]{angles.x, angles.y, angles.z}));
            }
            if (bone.model.isBlank()) continue;
            Map<String, String> materials = CustomObjMaterialResolver.resolveTextures(definition.deviceType, bone.model);
            var mesh = CustomObjMesh.load(CustomDeviceStorage.resolveResource(definition.deviceType, bone.model));
            for (var face : mesh.exportFaces()) {
                String texturePath = bone.texture.isBlank() ? materials.getOrDefault(face.material(), "") : bone.texture;
                if (texturePath.isBlank()) throw new IOException("OBJ material has no texture: " + bone.id + "/" + face.material());
                Path path = CustomDeviceStorage.resolveResource(definition.deviceType, texturePath);
                BufferedImage image = textures.get(path);
                if (image == null) { image = readImage(path); textures.put(path, image); }
                Vector3f[] positions = new Vector3f[4];
                for (int i = 0; i < 4; i++) positions[i] = convert(pose.transformPosition(new Vector3f(face.positions()[i])));
                Vector3f normal = new Vector3f(positions[1]).sub(positions[0]).cross(new Vector3f(positions[2]).sub(positions[0])).normalize();
                if (java.lang.Math.abs(new Vector3f(positions[3]).sub(positions[0]).dot(normal)) < 0.001F) {
                    Patch patch = patch(raw, positions, face.uv(), image); if (patch != null) patches.add(patch);
                } else {
                    // Non-planar quads become two independently oriented native planes, without flattening geometry.
                    for (int[] triangle : new int[][]{{0, 1, 2}, {0, 2, 3}}) {
                        Vector3f[] p = {positions[triangle[0]], positions[triangle[1]], positions[triangle[2]], positions[triangle[2]]};
                        float[][] uv = {face.uv()[triangle[0]], face.uv()[triangle[1]], face.uv()[triangle[2]], face.uv()[triangle[2]]};
                        Patch patch = patch(raw, p, uv, image); if (patch != null) patches.add(patch);
                    }
                }
                // Bound temporary image storage before allocating a potentially enormous project atlas.
                while (budgetedPatches < patches.size()) {
                    Patch p = patches.get(budgetedPatches++); pixelBudget += (long)(p.pixels.getWidth() + 4) * (p.pixels.getHeight() + 4);
                }
                if (pixelBudget > 16L * 1024 * 1024) throw new IOException("BBMODEL texture budget exceeded; export smaller parts");
            }
        }
        // The importer may synthesize root for decoration rigs; leave its required bone slot available.
        if (definition.findBone("root") == null && definition.bones.size() >= CustomDeviceDefinition.MAX_BONES)
            throw new IOException("Leave one free bone slot for the GeckoLib root bone");
        patches.sort(Comparator.comparingInt((Patch p) -> p.pixels.getHeight()).reversed());
        List<Placement> placed = null; int size = 16;
        while (size <= 8192 && placed == null) { placed = place(patches, size); if (placed == null) size *= 2; }
        if (placed == null) throw new IOException("BBMODEL atlas exceeds 8192 pixels; export smaller parts");
        BufferedImage atlas = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        for (var placement : placed) {
            Patch p = placement.patch; int x = placement.x, y = placement.y, w = p.pixels.getWidth(), h = p.pixels.getHeight();
            for (int py = -2; py < h + 2; py++) for (int px = -2; px < w + 2; px++)
                atlas.setRGB(x + px, y + py, p.pixels.getRGB(java.lang.Math.clamp(px, 0, w - 1), java.lang.Math.clamp(py, 0, h - 1)));
            JsonObject cube = new JsonObject(); Vector3f o = p.origin;
            cube.add("origin", array(-o.x - p.width, o.y, o.z)); cube.add("size", array(p.width, p.height, 0));
            cube.add("pivot", array(-o.x, o.y, o.z)); cube.add("rotation", rotation(new float[]{p.angles.x, p.angles.y, p.angles.z}));
            JsonObject uv = new JsonObject(), face = new JsonObject();
            // South faces view the plane from +Z, so increasing model X runs toward decreasing U.
            face.add("uv", array(x + w, y)); face.add("uv_size", array(-w, h)); uv.add("south", face); cube.add("uv", uv);
            p.bone.getAsJsonArray("cubes").add(cube);
        }
        JsonObject geometry = new JsonObject(), description = new JsonObject();
        description.addProperty("identifier", "geometry." + definition.id); description.addProperty("texture_width", size); description.addProperty("texture_height", size);
        geometry.add("description", description); geometry.add("bones", bones); return new Baked(geometry, atlas);
    }

    private static Matrix4f pose(CustomDeviceDefinition definition, CustomDeviceDefinition.Bone bone, Map<String, Matrix4f> poses) {
        Matrix4f cached = poses.get(bone.id); if (cached != null) return new Matrix4f(cached);
        Matrix4f result = bone.parent.isBlank() ? new Matrix4f() : pose(definition, definition.findBone(bone.parent), poses);
        result.translate(bone.position[0], bone.position[1], bone.position[2]).translate(bone.pivot[0], bone.pivot[1], bone.pivot[2])
                .rotateZ((float)java.lang.Math.toRadians(bone.rotation[2])).rotateY((float)java.lang.Math.toRadians(bone.rotation[1]))
                .rotateX((float)java.lang.Math.toRadians(bone.rotation[0])).scale(bone.scale[0], bone.scale[1], bone.scale[2])
                .translate(-bone.pivot[0], -bone.pivot[1], -bone.pivot[2]);
        poses.put(bone.id, new Matrix4f(result)); return result;
    }
    private static Vector3f convert(Vector3f p) { return p.set(-p.x * 16, p.y * 16, -p.z * 16); }
    private static List<Placement> place(List<Patch> patches, int size) {
        List<Placement> result = new ArrayList<>(); int x = 2, y = 2, row = 0;
        for (Patch p : patches) {
            int w = p.pixels.getWidth(), h = p.pixels.getHeight();
            if (w + 4 > size || h + 4 > size) return null;
            if (x + w + 2 > size) { x = 2; y += row; row = 0; }
            if (y + h + 2 > size) return null;
            result.add(new Placement(p, x, y)); x += w + 4; row = java.lang.Math.max(row, h + 4);
        }
        return result;
    }

    private static Patch patch(JsonObject bone, Vector3f[] p, float[][] uv, BufferedImage image) throws IOException {
        Vector3f ex = new Vector3f(p[1]).sub(p[0]), normal = new Vector3f(ex).cross(new Vector3f(p[2]).sub(p[0]));
        if (ex.lengthSquared() < 1E-10F || normal.lengthSquared() < 1E-10F) return null;
        ex.normalize(); normal.normalize(); Vector3f ey = new Vector3f(normal).cross(ex).normalize();
        float[] x = new float[4], y = new float[4]; float minX = 0, minY = 0, maxX = 0, maxY = 0, density = 1;
        for (int i = 0; i < 4; i++) {
            Vector3f delta = new Vector3f(p[i]).sub(p[0]); x[i] = delta.dot(ex); y[i] = delta.dot(ey);
            minX = java.lang.Math.min(minX, x[i]); minY = java.lang.Math.min(minY, y[i]); maxX = java.lang.Math.max(maxX, x[i]); maxY = java.lang.Math.max(maxY, y[i]);
            int j = (i + 1) % 4; float length = p[i].distance(p[j]);
            if (length > 1E-5F) {
                float du = (uv[i][0] - uv[j][0]) * image.getWidth(), dv = (uv[i][1] - uv[j][1]) * image.getHeight();
                density = java.lang.Math.max(density, (float)java.lang.Math.sqrt(du * du + dv * dv) / length);
            }
        }
        float width = maxX - minX, height = maxY - minY;
        int w = java.lang.Math.max(1, (int)java.lang.Math.ceil(width * density)), h = java.lang.Math.max(1, (int)java.lang.Math.ceil(height * density));
        if (w > 4096 || h > 4096 || (long)w * h > 4L * 1024 * 1024) throw new IOException("One OBJ face exceeds the BBMODEL texture budget");
        BufferedImage pixels = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int py = 0; py < h; py++) for (int px = 0; px < w; px++) {
            float sx = minX + (px + 0.5F) * width / w, sy = maxY - (py + 0.5F) * height / h;
            for (int[] t : TRIANGLES) {
                float ax = x[t[0]], ay = y[t[0]], bx = x[t[1]], by = y[t[1]], cx = x[t[2]], cy = y[t[2]];
                float d = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy); if (java.lang.Math.abs(d) < 1E-8F) continue;
                float a = ((by - cy) * (sx - cx) + (cx - bx) * (sy - cy)) / d;
                float b = ((cy - ay) * (sx - cx) + (ax - cx) * (sy - cy)) / d, c = 1 - a - b;
                if (a < -1E-5F || b < -1E-5F || c < -1E-5F) continue;
                float u = a * uv[t[0]][0] + b * uv[t[1]][0] + c * uv[t[2]][0];
                float v = a * uv[t[0]][1] + b * uv[t[1]][1] + c * uv[t[2]][1];
                pixels.setRGB(px, py, image.getRGB(sample(u, image.getWidth()), sample(1 - v, image.getHeight()))); break;
            }
        }
        Vector3f origin = new Vector3f(p[0]).fma(minX, ex).fma(minY, ey);
        Matrix4f basis = new Matrix4f().m00(ex.x).m01(ex.y).m02(ex.z).m10(ey.x).m11(ey.y).m12(ey.z).m20(normal.x).m21(normal.y).m22(normal.z);
        Vector3f angles = basis.getNormalizedRotation(new Quaternionf()).getEulerAnglesZYX(new Vector3f()).mul(180F / (float)java.lang.Math.PI);
        return new Patch(bone, origin, width, height, angles, pixels);
    }
    private static final int[][] TRIANGLES = {{0, 1, 2}, {0, 2, 3}};
    private static int sample(float uv, int size) {
        if (uv >= 0 && uv <= 1) return java.lang.Math.clamp((int)(uv * size), 0, size - 1);
        return java.lang.Math.floorMod((int)java.lang.Math.floor(uv * size), size);
    }
}
