package com.kodu16.vsie.content.aeroie_custom;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Imports full GeckoLib geometry while sharing the existing gameplay definition and point conventions. */
public final class CustomGeckoAsset {
    private CustomGeckoAsset() { }

    public static CustomDeviceDefinition importModel(String type, String id, String model, String texture) throws IOException {
        CustomDeviceDefinition definition = CustomDeviceDefinition.createNew(id, type);
        definition.assetSource = "geckolib";
        // Source folders are independent from the chosen gameplay type.
        SourceAsset sourceModel = sourceAsset(type, model);
        SourceAsset sourceTexture = sourceAsset(type, texture);
        definition.geckoModel = sourceModel.relative;
        definition.geckoTexture = sourceTexture.relative;
        // Native geometry from a published package stays in the read-only runtime tree.
        if (CustomDeviceStorage.isLibraryPath(Path.of(definition.geckoModel))
                || CustomDeviceStorage.isLibraryPath(Path.of(definition.geckoTexture)))
            throw new IOException("Published AeroIE parts are read-only");
        if (!definition.geckoModel.startsWith("geckolib/") || !definition.geckoTexture.startsWith("geckolib/")) {
            throw new IllegalArgumentException("Place native assets in AeroIE_custom/<type>/geckolib/");
        }
        Path png = CustomDeviceStorage.resolveResource(sourceTexture.type, sourceTexture.relative);
        Path geometryPath = CustomDeviceStorage.resolveResource(sourceModel.type, sourceModel.relative);
        if (!Files.isRegularFile(png) || Files.size(png) > 16L * 1024 * 1024) {
            throw new IOException("Missing or oversized GeckoLib PNG");
        }
        JsonObject geometry = readGeometry(geometryPath, !"decoration".equals(type));
        // Check the PNG header before allocating image memory or opening the texture in the client.
        try (var stream = Files.newInputStream(png)) {
            byte[] header = stream.readNBytes(24);
            if (header.length != 24 || !java.util.Arrays.equals(java.util.Arrays.copyOf(header, 8),
                    new byte[]{(byte) 137, 80, 78, 71, 13, 10, 26, 10})) {
                throw new IOException("Invalid GeckoLib PNG header");
            }
            var size = java.nio.ByteBuffer.wrap(header).order(java.nio.ByteOrder.BIG_ENDIAN);
            int width = size.getInt(16), height = size.getInt(20);
            JsonObject description = geometry.getAsJsonObject("description");
            if (width < 1 || height < 1 || width > 8192 || height > 8192
                    || width != description.get("texture_width").getAsInt()
                    || height != description.get("texture_height").getAsInt()) {
                throw new IOException("PNG dimensions must match the model's texture_width/texture_height (maximum 8192)");
            }
        }
        definition.bones = new ArrayList<>();
        for (var entry : geometry.getAsJsonArray("bones")) {
            JsonObject raw = entry.getAsJsonObject();
            CustomDeviceDefinition.Bone bone = CustomDeviceDefinition.Bone.root(raw.get("name").getAsString());
            if (raw.has("parent")) bone.parent = raw.get("parent").getAsString();
            float[] pivot = vector(raw, "pivot");
            bone.pivot = new float[]{-pivot[0] / 16, pivot[1] / 16, pivot[2] / 16};
            float[] rotation = vector(raw, "rotation");
            bone.rotation = new float[]{-rotation[0], -rotation[1], rotation[2]};
            definition.bones.add(bone);
        }
        // Decoration/projectile geometry may contain these names without declaring gameplay emitters.
        boolean decoration = "decoration".equals(type);
        definition.firepointCount = decoration ? 0 : count(definition, "firepoint");
        definition.flamepointCount = decoration ? 0 : count(definition, "flamepoint");
        definition.trailpointCount = decoration ? 0 : count(definition, "trailpoint");
        try {
            definition.normalizeAndValidate();
            if ("turret".equals(type)) {
                requireAncestor(definition, "turret", "root");
                requireAncestor(definition, "cannon", "turret");
                for (int i = 1; i <= definition.firepointCount; i++) requireAncestor(definition, "firepoint" + i, "cannon");
            } else if ("weapon".equals(type)) {
                for (int i = 1; i <= definition.firepointCount; i++) requireAncestor(definition, "firepoint" + i, "root");
            } else if ("thruster".equals(type)) {
                for (int i = 1; i <= definition.flamepointCount; i++) requireAncestor(definition, "flamepoint" + i, "root");
                for (int i = 1; i <= definition.trailpointCount; i++) requireAncestor(definition, "trailpoint" + i, "root");
            }
        } catch (IllegalArgumentException exception) {
            throw new SkeletonValidationException(exception.getMessage(), exception);
        }
        if (!type.equals(sourceModel.type) || !type.equals(sourceTexture.type)) {
            // Copy validated cross-type assets into the destination root so saved references remain portable.
            String folder = "geckolib/" + definition.id + "/";
            String targetModel = folder + geometryPath.getFileName();
            String targetTexture = folder + png.getFileName();
            Path modelTarget = CustomDeviceStorage.rootForDeviceType(type).resolve(targetModel);
            Path textureTarget = CustomDeviceStorage.rootForDeviceType(type).resolve(targetTexture);
            checkImportTarget(geometryPath, modelTarget);
            checkImportTarget(png, textureTarget);
            Files.createDirectories(modelTarget.getParent());
            if (!Files.exists(modelTarget)) Files.copy(geometryPath, modelTarget);
            if (!Files.exists(textureTarget)) Files.copy(png, textureTarget);
            definition.geckoModel = targetModel;
            definition.geckoTexture = targetTexture;
            definition.normalizeAndValidate();
        }
        bindCompanionAnimation(definition, sourceModel);
        return definition;
    }

    /** Blockbench exports geometry and animation separately; carry the matching sidecar across type roots. */
    private static void bindCompanionAnimation(CustomDeviceDefinition definition, SourceAsset source) throws IOException {
        if (!("turret".equals(definition.deviceType) || "weapon".equals(definition.deviceType))) return;
        Path model = CustomDeviceStorage.resolveResource(source.type, source.relative);
        String base = model.getFileName().toString().replaceFirst("\\.geo\\.json$", "");
        Path animation = null;
        for (String suffix : List.of(".animation.json", ".animations.json")) {
            Path candidate = model.resolveSibling(base + suffix);
            if (Files.isRegularFile(candidate)) { animation = candidate; break; }
        }
        if (animation == null) return;
        String relative = CustomDeviceStorage.rootForDeviceType(source.type).relativize(animation).toString().replace('\\', '/');
        CustomTurretAnimationResources.validate(source.type, relative);
        Path targetModel = CustomDeviceStorage.resolveResource(definition.deviceType, definition.geckoModel);
        Path target = targetModel.resolveSibling(animation.getFileName());
        checkImportTarget(animation, target);
        if (!Files.exists(target)) Files.copy(animation, target);
        definition.fireAnimation = CustomDeviceStorage.rootForDeviceType(definition.deviceType).relativize(target).toString().replace('\\', '/');
        definition.fireAnimationName = CustomTurretAnimationResources.defaultAnimationName(definition.deviceType, definition.fireAnimation);
        definition.normalizeAndValidate();
    }

    /** Keep the precise missing group/hierarchy reason available to the localized import screen. */
    public static final class SkeletonValidationException extends IllegalArgumentException {
        public SkeletonValidationException(String message, Throwable cause) { super(message, cause); }
    }

    private record SourceAsset(String type, String relative) { }

    private static SourceAsset sourceAsset(String targetType, String path) {
        int colon = path.indexOf(':');
        String sourceType = colon < 0 ? targetType : path.substring(0, colon);
        if (!CustomDeviceDefinition.DEVICE_TYPES.contains(sourceType)) {
            throw new IllegalArgumentException("Invalid GeckoLib source type: " + sourceType);
        }
        return new SourceAsset(sourceType, CustomDeviceStorage.normalizeRelativePath(colon < 0 ? path : path.substring(colon + 1)));
    }

    private static void checkImportTarget(Path source, Path target) throws IOException {
        // Re-importing identical assets is safe; unrelated files must never be overwritten.
        if (Files.exists(target) && (!Files.isRegularFile(target) || Files.mismatch(source, target) != -1)) {
            throw new IOException("Import target already contains a different asset; choose another ID: " + target);
        }
    }

    private static void requireAncestor(CustomDeviceDefinition definition, String child, String ancestor) {
        CustomDeviceDefinition.Bone bone = definition.findBone(child);
        while (bone != null && !bone.parent.isBlank()) {
            if (ancestor.equals(bone.parent)) return;
            bone = definition.findBone(bone.parent);
        }
        throw new IllegalArgumentException(child + " must descend from " + ancestor);
    }

    public static JsonObject readGeometry(Path path) throws IOException { return readGeometry(path, true); }

    /** Decorations keep authored bone names and roots; only functional devices normalize attachment groups. */
    public static JsonObject readGeometry(Path path, boolean functionalGroups) throws IOException {
        if (!Files.isRegularFile(path) || Files.size(path) > 2L * 1024 * 1024) {
            throw new IOException("Missing or oversized GeckoLib model");
        }
        JsonObject document = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
        JsonArray geometries = document.getAsJsonArray("minecraft:geometry");
        if (geometries == null || geometries.size() != 1) throw new IllegalArgumentException("Provide exactly one GeckoLib geometry");
        JsonObject geometry = geometries.get(0).getAsJsonObject();
        JsonObject description = geometry.getAsJsonObject("description");
        if (description == null || description.get("texture_width").getAsInt() < 1
                || description.get("texture_height").getAsInt() < 1) throw new IllegalArgumentException("Invalid texture dimensions");
        JsonArray bones = geometry.getAsJsonArray("bones");
        if (bones == null || bones.isEmpty()) {
            throw new IllegalArgumentException("Invalid GeckoLib bone count");
        }
        // Native detail groups use their own budget and remain intact during import.
        Set<String> names = new HashSet<>();
        for (var entry : bones) {
            JsonObject bone = entry.getAsJsonObject();
            String authoredName = bone.get("name").getAsString();
            String name = functionalGroups ? canonicalName(authoredName) : authoredName;
            if (name.isBlank() || name.length() > 128 || !names.add(name)) {
                throw new IllegalArgumentException("Invalid or duplicate GeckoLib bone: " + name);
            }
            bone.addProperty("name", name);
            if (functionalGroups && bone.has("parent")) bone.addProperty("parent", canonicalName(bone.get("parent").getAsString()));
            vector(bone, "pivot");
            vector(bone, "rotation");
        }
        // Built-in abstract models often omit root and use a single unsuffixed attachment point.
        if (functionalGroups && !names.contains("root")) {
            for (var entry : bones) {
                JsonObject bone = entry.getAsJsonObject();
                if (!bone.has("parent")) bone.addProperty("parent", "root");
            }
            JsonObject root = new JsonObject();
            root.addProperty("name", "root");
            root.add("pivot", JsonParser.parseString("[0,0,0]"));
            bones.add(root);
        }
        return geometry;
    }

    public static String canonicalName(String name) {
        return switch (name) {
            case "firepoint", "flamepoint", "trailpoint" -> name + "1";
            default -> name;
        };
    }

    private static int count(CustomDeviceDefinition definition, String prefix) {
        return (int) definition.bones.stream().filter(bone -> bone.id.matches(prefix + "[1-9][0-9]*")).count();
    }

    private static float[] vector(JsonObject object, String key) {
        if (!object.has(key)) return new float[]{0, 0, 0};
        JsonArray array = object.getAsJsonArray(key);
        if (array.size() != 3) throw new IllegalArgumentException("Invalid bone " + key);
        float[] values = new float[3];
        for (int i = 0; i < 3; i++) {
            values[i] = array.get(i).getAsFloat();
            if (!Float.isFinite(values[i])) throw new IllegalArgumentException("Non-finite bone " + key);
        }
        return values;
    }
}
