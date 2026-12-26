package com.kodu16.vsie.integration.blueprint;

import com.kodu16.vsie.content.aeroie_custom.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.UnaryOperator;
import java.util.function.Function;

/** Snapshots reusable device assets without overwriting or deleting the player's original library. */
public final class BlueprintCustomAssets {
    private BlueprintCustomAssets() { }

    public static byte[] capture(CustomDeviceDefinition source) throws IOException {
        return capture(source, path -> CustomDeviceStorage.resolveResource(source.deviceType, path), CustomFxResources::resolve,
                path -> CustomDeviceStorage.resolveResource(source.projectileModel.resourceType, path));
    }
    /** Captures standalone component roots for portable resource libraries. */
    public static byte[] capture(CustomDeviceDefinition source, Path deviceRoot, Path fxRoot) throws IOException {
        return capture(source, deviceRoot::resolve, path -> fxRoot.resolve(path + ".fx"), deviceRoot::resolve);
    }
    private static byte[] capture(CustomDeviceDefinition source, Function<String, Path> devicePath,
            Function<String, Path> fxPath, Function<String, Path> projectilePath) throws IOException {
        if (source.isLibraryPart() || source.usesLibraryAssets()) throw new IOException("Published AeroIE parts are read-only");
        Map<String, byte[]> files = new TreeMap<>();
        Set<String> device = new LinkedHashSet<>(), fx = new LinkedHashSet<>();
        add(device, source.geckoModel); add(device, source.geckoTexture); add(device, source.fireAnimation);
        add(fx, source.projectileFx.fx);
        for (var bone : source.bones) { add(device, bone.model); add(device, bone.texture); add(fx, bone.pointFx.fx); }
        ArrayDeque<String> queue = new ArrayDeque<>(device);
        while (!queue.isEmpty()) {
            String path = queue.removeFirst();
            byte[] bytes = read(devicePath.apply(path));
            files.put("device/" + logical(path), bytes);
            List<String> dependencies = new ArrayList<>();
            // Match the case-insensitive extension check used by definitions and archive paths.
            String lower = path.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".obj")) {
                dependencies.addAll(WavefrontMaterialContract.materialLibraries(new String(bytes, StandardCharsets.UTF_8)));
                // Legacy models may omit mtllib but still have a same-name material file.
                if (dependencies.isEmpty()) {
                    String mtl = path.substring(0, path.length() - 4) + ".mtl";
                    if (Files.isRegularFile(devicePath.apply(mtl)) && device.add(mtl)) queue.add(mtl);
                }
            } else if (lower.endsWith(".mtl"))
                dependencies.addAll(WavefrontMaterialContract.diffuseTexturesByMaterial(new String(bytes, StandardCharsets.UTF_8)).values());
            for (String dependency : dependencies) {
                Path parent = Path.of(path).getParent();
                String sibling = CustomDeviceStorage.normalizeRelativePath((parent == null ? Path.of(dependency) : parent.resolve(dependency)).toString());
                if (device.add(sibling)) queue.add(sibling);
            }
            if (device.size() + fx.size() > 256) throw new IOException("Blueprint file limit");
        }
        for (String path : fx) files.put("fx/" + logical(path) + ".fx", read(fxPath.apply(path)));
        // OGG bytes travel inside the same bounded snapshot as model and Photon dependencies.
        for (String path : new LinkedHashSet<>(List.of(source.fireSound, source.workSound)))
            if (!path.isBlank()) files.put("sound/" + logical(path), CustomSoundResources.read(CustomSoundResources.resolve(path)));
        CustomDeviceDefinition definition = CustomDeviceDefinition.fromJson(source.toJson());
        // Snapshot projectile dependencies from their own library into this blueprint's isolated device root.
        captureProjectile(source.projectileModel, projectilePath, files);
        if (definition.projectileModel.enabled()) {
            definition.projectileModel.remap(BlueprintCustomAssets::projectileLogical);
            definition.projectileModel.resourceType = definition.deviceType;
        }
        remap(definition, BlueprintCustomAssets::logical);
        return new BlueprintAssetBundle(definition.toJson(), files).encode();
    }

    // Preserve relative OBJ/MTL dependencies while preventing collisions with the weapon's own assets.
    private static String projectileLogical(String path) {
        String clean = logical(path);
        if (clean.startsWith("projectile_assets/") || clean.startsWith("geckolib/projectile_assets/")) return clean;
        return clean.startsWith("geckolib/") ? "geckolib/projectile_assets/" + clean.substring(9) : "projectile_assets/" + clean;
    }

    private static void captureProjectile(CustomProjectileModel model, Function<String, Path> resolver,
            Map<String, byte[]> files) throws IOException {
        Set<String> included = new LinkedHashSet<>(model.paths());
        ArrayDeque<String> queue = new ArrayDeque<>(included);
        while (!queue.isEmpty()) {
            String path = queue.removeFirst();
            byte[] bytes = read(resolver.apply(path));
            String key = "device/" + projectileLogical(path);
            if (files.putIfAbsent(key, bytes) != null) throw new IOException("Projectile blueprint asset collision: " + key);
            List<String> dependencies = new ArrayList<>();
            String lower = path.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".obj")) {
                dependencies.addAll(WavefrontMaterialContract.materialLibraries(new String(bytes, StandardCharsets.UTF_8)));
                if (dependencies.isEmpty()) {
                    String mtl = path.substring(0, path.length() - 4) + ".mtl";
                    if (Files.isRegularFile(resolver.apply(mtl)) && included.add(mtl)) queue.add(mtl);
                }
            } else if (lower.endsWith(".mtl"))
                dependencies.addAll(WavefrontMaterialContract.diffuseTexturesByMaterial(new String(bytes, StandardCharsets.UTF_8)).values());
            for (String dependency : dependencies) {
                Path parent = Path.of(path).getParent();
                String sibling = CustomDeviceStorage.normalizeRelativePath((parent == null ? Path.of(dependency) : parent.resolve(dependency)).toString());
                if (included.add(sibling)) queue.add(sibling);
            }
            if (files.size() > 256) throw new IOException("Blueprint file limit");
        }
    }

    private static void add(Set<String> paths, String path) { if (path != null && !path.isBlank()) paths.add(path); }
    private static byte[] read(Path path) throws IOException {
        if (!Files.isRegularFile(path) || Files.size(path) > BlueprintAssetBundle.MAX_FILE_BYTES) throw new IOException("Missing or oversized blueprint asset: " + path);
        return Files.readAllBytes(path);
    }

    private static String logical(String path) {
        if (path.isBlank()) return path;
        return path.replaceFirst("^(geckolib/)?_blueprints/[a-f0-9]{64}/", "$1");
    }
    public static String importedPath(String hash, String path) {
        return importedPath(hash, path, "_blueprints");
    }

    private static String importedPath(String hash, String path, String cacheFolder) {
        if (path.isBlank()) return path;
        return path.startsWith("geckolib/") ? "geckolib/" + cacheFolder + "/" + hash + "/" + path.substring(9)
                : cacheFolder + "/" + hash + "/" + path;
    }

    public static Optional<String> hash(CustomDeviceDefinition definition) {
        List<String> paths = new ArrayList<>(List.of(definition.geckoModel, definition.geckoTexture, definition.fireAnimation));
        for (var bone : definition.bones) { paths.add(bone.model); paths.add(bone.texture); paths.add(bone.pointFx.fx); }
        paths.add(definition.projectileFx.fx);
        paths.add(definition.fireSound); paths.add(definition.workSound);
        paths.addAll(definition.projectileModel.paths());
        for (String path : paths) {
            var matcher = java.util.regex.Pattern.compile("^(?:geckolib/)?_blueprints/([a-f0-9]{64})/").matcher(path);
            if (matcher.find()) return Optional.of(matcher.group(1));
        }
        return Optional.empty();
    }

    public static CustomDeviceDefinition install(byte[] bytes, String hash) throws IOException {
        var bundle = BlueprintAssetBundle.decode(bytes);
        var definition = CustomDeviceDefinition.fromJson(bundle.definition());
        return install(bytes, hash, CustomDeviceStorage.rootForDeviceType(definition.deviceType), CustomFxResources.root());
    }

    /** Installs a verified snapshot into an explicit, isolated library root. */
    public static CustomDeviceDefinition install(byte[] bytes, String hash, Path deviceRoot, Path fxRoot) throws IOException {
        return install(bytes, hash, deviceRoot, fxRoot, CustomSoundResources.root(), "_blueprints");
    }

    /** Library assets use a reserved runtime directory, outside authoring choosers. */
    public static CustomDeviceDefinition installLibrary(byte[] bytes, String hash, String type) throws IOException {
        Path root = CustomLibraryPackages.directory();
        return install(bytes, hash, root.resolve(type), root.resolveSibling("AeroIE").resolve("fx"),
                root.resolve("sounds"), "_library_assets");
    }

    private static CustomDeviceDefinition install(byte[] bytes, String hash, Path deviceRoot, Path fxRoot,
                                                  Path soundRoot, String cacheFolder) throws IOException {
        if (!BlueprintAssetBundle.hash(bytes).equals(hash)) throw new IOException("Blueprint asset hash mismatch");
        var bundle = BlueprintAssetBundle.decode(bytes);
        CustomDeviceDefinition definition = CustomDeviceDefinition.fromJson(bundle.definition());
        // A portable bundle cannot assign its own package origin.
        definition.clearLibraryOrigin();
        // Validate every target before writing; only this package's isolated hash directory is writable.
        Map<Path, byte[]> targets = new LinkedHashMap<>();
        for (var file : bundle.files().entrySet()) {
            String key = BlueprintAssetBundle.safePath(file.getKey());
            Path root = key.startsWith("device/") ? deviceRoot : key.startsWith("sound/") ? soundRoot : fxRoot;
            if (key.startsWith("sound/")) CustomSoundResources.normalize(key.substring(6));
            String relative = importedPath(hash, key.substring(key.indexOf('/') + 1), cacheFolder);
            Path target = root.resolve(relative).toAbsolutePath().normalize();
            if (!target.startsWith(root.toAbsolutePath().normalize())) throw new IOException("Blueprint asset escapes root");
            // Imported files may not follow a pre-existing symlink out of their owned directory.
            for (Path cursor = target; cursor != null && cursor.startsWith(root.toAbsolutePath().normalize()); cursor = cursor.getParent())
                if (Files.isSymbolicLink(cursor)) throw new IOException("Symlink in blueprint cache");
            if (targets.put(target, file.getValue()) != null) throw new IOException("Duplicate blueprint target");
        }
        for (var target : targets.entrySet()) {
            Files.createDirectories(target.getKey().getParent());
            if (Files.exists(target.getKey())) {
                if (Files.size(target.getKey()) != target.getValue().length
                        || !Arrays.equals(Files.readAllBytes(target.getKey()), target.getValue())) throw new IOException("Blueprint cache conflict");
            } else Files.write(target.getKey(), target.getValue(), StandardOpenOption.CREATE_NEW);
        }
        remap(definition, path -> importedPath(hash, path, cacheFolder));
        definition.normalizeAndValidate();
        return definition;
    }

    private static void remap(CustomDeviceDefinition definition, UnaryOperator<String> map) {
        definition.geckoModel = map.apply(definition.geckoModel); definition.geckoTexture = map.apply(definition.geckoTexture);
        definition.fireAnimation = map.apply(definition.fireAnimation); definition.projectileFx.fx = map.apply(definition.projectileFx.fx);
        definition.projectileModel.remap(map);
        definition.fireSound = map.apply(definition.fireSound); definition.workSound = map.apply(definition.workSound);
        for (var bone : definition.bones) { bone.model = map.apply(bone.model); bone.texture = map.apply(bone.texture); bone.pointFx.fx = map.apply(bone.pointFx.fx); }
    }
}
