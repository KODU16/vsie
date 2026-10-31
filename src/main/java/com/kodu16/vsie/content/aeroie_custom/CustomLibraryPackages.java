package com.kodu16.vsie.content.aeroie_custom;

import com.google.gson.*;
import com.kodu16.vsie.integration.blueprint.*;
import net.neoforged.fml.loading.FMLPaths;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Portable multi-selection libraries reuse blueprint isolation and preserve relative asset references. */
public final class CustomLibraryPackages {
    private static final String MANIFEST = "aeroie-library.json";
    private static final long MAX_TOTAL = 256L * 1024 * 1024;
    private static final Map<Path, String> LOADED = new HashMap<>();
    private static List<Path> packs = List.of();
    public record Selection(String kind, String label, CustomDeviceDefinition definition, Path root) { }
    private CustomLibraryPackages() { }
    public static Path directory() { return FMLPaths.GAMEDIR.get().resolve("AeroIE"); }
    public static synchronized List<Path> packs() { return packs; }

    /** Scan only on startup or explicit refresh; no world-tick filesystem polling. */
    public static synchronized List<String> refresh() {
        List<String> errors = new ArrayList<>();
        List<Path> found = new ArrayList<>();
        try {
            Files.createDirectories(directory());
            try (var stream = Files.list(directory())) {
                for (Path path : stream.filter(p -> p.getFileName().toString().endsWith(".zip")).sorted().toList()) {
                    try {
                        String stamp = Files.size(path) + ":" + Files.getLastModifiedTime(path).toMillis();
                        if (!stamp.equals(LOADED.get(path))) {
                            if (!install(path)) continue;
                            LOADED.put(path, stamp);
                        }
                        found.add(path);
                    } catch (Exception ex) { errors.add(path.getFileName() + ": " + ex.getMessage()); }
                }
            }
        } catch (IOException ex) { errors.add(ex.getMessage()); }
        packs = List.copyOf(found);
        return errors;
    }

    /** Only saved, loadable object definitions can be selected; their dependencies are captured automatically. */
    public static List<Selection> selections() {
        return CustomDeviceStorage.loadAllDefinitions().stream()
                .filter(CustomDeviceResourceGuard::isLoadableDefinition)
                .map(def -> new Selection("device", def.deviceType + " / " + def.name + " [" + def.id + "]", def, null))
                .toList();
    }

    /** Write to a temporary archive and publish only after every dependency has been captured. */
    public static Path export(String name, List<Selection> selections, LibraryFxAssets collector) throws IOException {
        if (!name.matches("[a-z0-9][a-z0-9_-]{0,63}")) throw new IOException("包名仅限小写字母、数字、下划线和短横线（1–64 位）");
        if (selections.isEmpty()) throw new IOException("请至少选择一项资源");
        Files.createDirectories(directory());
        Path target = directory().resolve(name + ".zip");
        if (Files.exists(target)) throw new IOException("同名压缩包已存在，请更换包名");
        JsonObject manifest = new JsonObject();
        manifest.addProperty("version", 1);
        manifest.addProperty("namespace", collector.namespace());
        JsonArray entries = new JsonArray();
        Map<String, byte[]> files = new TreeMap<>();
        long captured = 0;
        for (Selection selection : selections) {
            // Enforce object-only exports in the backend too; never fabricate definitions for loose resources.
            if (!"device".equals(selection.kind()) || selection.root() != null || selection.definition() == null)
                throw new IOException("仅能打包已保存定义的 AeroIE 自定义物体");
            var definition = CustomDeviceDefinition.fromJson(selection.definition().toJson());
            if (!CustomDeviceResourceGuard.isLoadableDefinition(definition))
                throw new IOException("自定义物体引用的模型资源缺失: " + definition.name);
            byte[] bytes = BlueprintCustomAssets.capture(definition);
            bytes = collector.rewriteBundle(bytes);
            String hash = BlueprintAssetBundle.hash(bytes);
            if (files.putIfAbsent("bundles/" + hash + ".bin", bytes) == null) captured += bytes.length;
            if (captured > MAX_TOTAL || entries.size() >= 4096) throw new IOException("资源包过大");
            JsonObject item = new JsonObject();
            item.addProperty("kind", selection.kind()); item.addProperty("hash", hash);
            item.addProperty("label", selection.label()); entries.add(item);
        }
        manifest.add("entries", entries);
        files.putAll(collector.assets());
        files.put(MANIFEST, manifest.toString().getBytes(StandardCharsets.UTF_8));
        files.put("pack.mcmeta", "{\"pack\":{\"pack_format\":34,\"description\":\"AeroIE shared library\"}}".getBytes(StandardCharsets.UTF_8));
        long total = files.values().stream().mapToLong(b -> b.length).sum();
        if (total > MAX_TOTAL || files.size() > 4096) throw new IOException("资源包过大");
        Path temp = Files.createTempFile(directory(), "library-", ".tmp");
        try {
            try (var zip = new ZipOutputStream(Files.newOutputStream(temp))) {
                for (var file : files.entrySet()) {
                    zip.putNextEntry(new ZipEntry(file.getKey())); zip.write(file.getValue()); zip.closeEntry();
                }
            }
            Files.move(temp, target);
        } finally { Files.deleteIfExists(temp); }
        return target;
    }

    private static boolean install(Path path) throws IOException {
        if (Files.size(path) > MAX_TOTAL) throw new IOException("资源包过大");
        try (ZipFile zip = new ZipFile(path.toFile())) {
            ZipEntry header = zip.getEntry(MANIFEST);
            if (header == null) return false;
            JsonObject manifest = JsonParser.parseString(new String(read(zip, header, 1024 * 1024), StandardCharsets.UTF_8)).getAsJsonObject();
            if (manifest.get("version").getAsInt() != 1) throw new IOException("不支持的资源包版本");
            String namespace = manifest.get("namespace").getAsString();
            if (!namespace.matches("aeroie_library_[a-f0-9]{32}")) throw new IOException("非法资源包命名空间");
            Set<String> names = new HashSet<>(); long total = 0;
            // Validate all ZIP names and expanded sizes before installing any definitions.
            for (var enumeration = zip.entries(); enumeration.hasMoreElements();) {
                var entry = enumeration.nextElement(); String key = entry.getName();
                if (!names.add(key) || key.contains("\\") || key.startsWith("/") || Arrays.asList(key.split("/", -1)).contains("..")
                        || !(key.equals(MANIFEST) || key.equals("pack.mcmeta") || key.matches("bundles/[a-f0-9]{64}\\.bin")
                        || key.startsWith("assets/" + namespace + "/"))) throw new IOException("非法 ZIP 路径: " + key);
                if (entry.getSize() < 0 || entry.getSize() > 32L * 1024 * 1024 || (total += entry.getSize()) > MAX_TOTAL || names.size() > 4096)
                    throw new IOException("ZIP 展开大小超限");
            }
            List<Map.Entry<String, byte[]>> verified = new ArrayList<>();
            Set<String> selected = new HashSet<>(); long verifiedBytes = 0;
            if (manifest.getAsJsonArray("entries").size() > 4096) throw new IOException("资源条目过多");
            for (JsonElement element : manifest.getAsJsonArray("entries")) {
                var item = element.getAsJsonObject(); String kind = item.get("kind").getAsString(), hash = item.get("hash").getAsString();
                if (!List.of("device", "component", "fx", "animation").contains(kind) || !hash.matches("[a-f0-9]{64}")) throw new IOException("非法资源条目");
                if (!selected.add(kind + ":" + hash)) continue;
                var entry = zip.getEntry("bundles/" + hash + ".bin");
                if (entry == null) throw new IOException("缺少资源快照");
                byte[] bytes = read(zip, entry, BlueprintAssetBundle.MAX_BYTES);
                if ((verifiedBytes += bytes.length) > MAX_TOTAL) throw new IOException("资源快照总大小超限");
                if (!BlueprintAssetBundle.hash(bytes).equals(hash)) throw new IOException("资源校验失败");
                CustomDeviceDefinition.fromJson(BlueprintAssetBundle.decode(bytes).definition());
                verified.add(Map.entry(kind, bytes));
            }
            for (var item : verified) {
                String hash = BlueprintAssetBundle.hash(item.getValue());
                var def = item.getKey().equals("component") ? BlueprintCustomAssets.install(item.getValue(), hash,
                        CustomDeviceStorage.rootForDeviceType("components"), CustomFxResources.root())
                        : BlueprintCustomAssets.install(item.getValue(), hash);
                if (item.getKey().equals("device")) {
                    Path folder = CustomDeviceStorage.rootForDeviceType(def.deviceType).resolve("_libraries").resolve(namespace);
                    // A separate filename preserves same-named models from different packages.
                    Path file = folder.resolve(hash + ".turret.json");
                    for (Path cursor = file; cursor != null; cursor = cursor.getParent())
                        if (Files.isSymbolicLink(cursor)) throw new IOException("资源目录包含符号链接");
                    Files.createDirectories(folder);
                    if (!Files.exists(file)) {
                        Path temporary = Files.createTempFile(folder, "library-", ".tmp");
                        try {
                            Files.writeString(temporary, def.toJson(), StandardCharsets.UTF_8);
                            Files.move(temporary, file);
                        } finally { Files.deleteIfExists(temporary); }
                    }
                }
            }
            return true;
        } catch (IllegalArgumentException | IllegalStateException ex) { throw new IOException("资源包清单无效", ex); }
    }
    private static byte[] read(ZipFile zip, ZipEntry entry, int limit) throws IOException {
        try (var in = zip.getInputStream(entry)) {
            byte[] bytes = in.readNBytes(limit + 1);
            if (bytes.length > limit) throw new IOException("资源文件过大");
            return bytes;
        }
    }
}
