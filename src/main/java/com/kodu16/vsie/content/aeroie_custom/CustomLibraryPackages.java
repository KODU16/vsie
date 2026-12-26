package com.kodu16.vsie.content.aeroie_custom;

import com.google.gson.*;
import com.kodu16.vsie.integration.blueprint.*;
import com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryArchive;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Portable multi-selection libraries reuse blueprint isolation and preserve relative asset references. */
public final class CustomLibraryPackages {
    private static final String MANIFEST = "aeroie-library.json";
    private static final int VERSION = 2;
    private static final long MAX_TOTAL = 256L * 1024 * 1024;
    private static volatile Map<Path, Installed> loaded = Map.of();
    private record Installed(String hash, Path resourcePack, Map<Path, CustomDeviceDefinition> definitions) {
        boolean cachePresent() {
            return Files.isRegularFile(resourcePack) && definitions.keySet().stream().allMatch(Files::isRegularFile);
        }
    }
    public record Selection(String kind, String label, CustomDeviceDefinition definition, Path root) { }
    private CustomLibraryPackages() { }
    public static Path directory() { return CustomDeviceStorage.localRoot(); }
    public static List<Path> packs() {
        return loaded.values().stream().map(Installed::resourcePack).distinct().toList();
    }

    public static boolean validName(String name) {
        return validText(name, 64) && !name.endsWith(".") && !name.matches(".*[<>:\"/\\\\|?*].*")
                && !name.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³]) *(\\..*)?");
    }

    public static boolean validId(String id) { return validText(id, 128); }

    private static boolean validText(String value, int limit) {
        return value != null && !value.isBlank() && value.length() <= limit && value.equals(value.strip())
                && value.codePoints().noneMatch(Character::isISOControl);
    }

    /** Scan only on startup or explicit refresh; no world-tick filesystem polling. */
    public static synchronized List<String> refresh() {
        List<String> errors = new ArrayList<>();
        Map<Path, Installed> found = new LinkedHashMap<>();
        try {
            Files.createDirectories(directory());
            // Only ZIPs placed directly in this game instance's AeroIE_custom are auto-loaded.
            if (Files.isSymbolicLink(directory())) throw new IOException("AeroIE_custom cannot be a symbolic link");
            try (var stream = Files.list(directory())) {
                for (Path path : stream.filter(Files::isRegularFile).filter(p -> !Files.isSymbolicLink(p))
                        .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")).sorted().toList()) {
                    try {
                        if (Files.size(path) > MAX_TOTAL) throw new IOException("资源包过大");
                        String hash = ServerLibraryArchive.hash(path);
                        Installed installed = loaded.get(path);
                        if (installed == null || !hash.equals(installed.hash()) || !installed.cachePresent())
                            installed = install(path, hash);
                        if (installed != null) found.put(path, installed);
                    } catch (Exception ex) { errors.add(path.getFileName() + ": " + ex.getMessage()); }
                }
            }
        } catch (IOException ex) { errors.add(ex.getMessage()); }
        loaded = Collections.unmodifiableMap(found);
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
    public static Path export(String name, String id, List<Selection> selections, LibraryFxAssets collector) throws IOException {
        if (!validName(name) || !validId(id)) throw new IOException("资源包名称或 ID 无效");
        if (selections.isEmpty()) throw new IOException("请至少选择一项资源");
        Files.createDirectories(directory());
        Path target = directory().resolve(name + ".zip");
        if (Files.exists(target)) throw new IOException("同名压缩包已存在，请更换包名");
        JsonObject manifest = new JsonObject();
        manifest.addProperty("version", VERSION);
        manifest.addProperty("namespace", collector.namespace());
        manifest.addProperty("name", name);
        manifest.addProperty("id", id);
        JsonArray entries = new JsonArray();
        Map<String, byte[]> files = new TreeMap<>();
        long captured = 0;
        for (Selection selection : selections) {
            // Enforce object-only exports in the backend too; never fabricate definitions for loose resources.
            if (!"device".equals(selection.kind()) || selection.root() != null || selection.definition() == null
                    || selection.definition().isLibraryPart())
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
            entries.add(item);
        }
        manifest.add("entries", entries);
        files.putAll(collector.assets());
        String context = archiveContext(collector.namespace(), name, id);
        for (var entry : files.entrySet())
            entry.setValue(CustomLibraryCipher.encrypt(entry.getValue(), context + entry.getKey()));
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
            if (Files.size(temp) > MAX_TOTAL) throw new IOException("资源包过大");
            Files.move(temp, target);
        } finally { Files.deleteIfExists(temp); }
        return target;
    }

    private static Installed install(Path path, String archiveHash) throws IOException {
        try (ZipFile zip = new ZipFile(path.toFile())) {
            ZipEntry header = zip.getEntry(MANIFEST);
            if (header == null) return null;
            JsonObject manifest = JsonParser.parseString(new String(read(zip, header, 1024 * 1024), StandardCharsets.UTF_8)).getAsJsonObject();
            int version = manifest.get("version").getAsInt();
            if (version != 1 && version != VERSION) throw new IOException("不支持的资源包版本");
            String namespace = manifest.get("namespace").getAsString();
            if (!namespace.matches("aeroie_library_[a-f0-9]{32}")) throw new IOException("非法资源包命名空间");
            boolean encrypted = version == VERSION;
            String name = encrypted ? string(manifest, "name") : "";
            String id = encrypted ? string(manifest, "id") : "";
            if (encrypted && (!validName(name) || !validId(id))) throw new IOException("资源包名称或 ID 无效");
            String context = archiveContext(namespace, name, id);
            Set<String> names = new HashSet<>(); long total = 0;
            // Validate all ZIP names and expanded sizes before installing any definitions.
            for (var enumeration = zip.entries(); enumeration.hasMoreElements();) {
                var entry = enumeration.nextElement(); String key = entry.getName();
                if (entry.isDirectory() || !names.add(key) || key.contains("\\") || key.contains(":") || key.startsWith("/")
                        || Arrays.stream(key.split("/", -1)).anyMatch(part -> part.isEmpty() || part.equals(".") || part.equals(".."))
                        || !(key.equals(MANIFEST) || key.equals("pack.mcmeta") || key.matches("bundles/[a-f0-9]{64}\\.bin")
                        || key.startsWith("assets/" + namespace + "/"))) throw new IOException("非法 ZIP 路径: " + key);
                if (entry.getSize() < 0 || entry.getSize() > 32L * 1024 * 1024 || (total += entry.getSize()) > MAX_TOTAL || names.size() > 4096)
                    throw new IOException("ZIP 展开大小超限");
            }
            List<Map.Entry<String, byte[]>> verified = new ArrayList<>();
            Set<String> selected = new HashSet<>(); long verifiedBytes = 0;
            if (manifest.getAsJsonArray("entries").size() > 4096
                    || encrypted && (manifest.getAsJsonArray("entries").isEmpty() || !names.contains("pack.mcmeta")))
                throw new IOException("资源包条目或元数据无效");
            for (JsonElement element : manifest.getAsJsonArray("entries")) {
                var item = element.getAsJsonObject(); String kind = item.get("kind").getAsString(), hash = item.get("hash").getAsString();
                if (!(encrypted ? kind.equals("device") : List.of("device", "component", "fx", "animation").contains(kind))
                        || !hash.matches("[a-f0-9]{64}")) throw new IOException("非法资源条目");
                if (!selected.add(kind + ":" + hash)) continue;
                var entry = zip.getEntry("bundles/" + hash + ".bin");
                if (entry == null) throw new IOException("缺少资源快照");
                byte[] bytes = read(zip, entry, BlueprintAssetBundle.MAX_BYTES + (encrypted ? CustomLibraryCipher.OVERHEAD : 0));
                if (encrypted) bytes = CustomLibraryCipher.decrypt(bytes, context + entry.getName());
                if ((verifiedBytes += bytes.length) > MAX_TOTAL) throw new IOException("资源快照总大小超限");
                if (!BlueprintAssetBundle.hash(bytes).equals(hash)) throw new IOException("资源校验失败");
                CustomDeviceDefinition.fromJson(BlueprintAssetBundle.decode(bytes).definition());
                verified.add(Map.entry(kind, bytes));
            }
            Path resourcePack = encrypted ? runtimePack(zip, names, context, archiveHash) : path;
            Map<Path, CustomDeviceDefinition> definitions = new LinkedHashMap<>();
            for (var item : verified) {
                String hash = BlueprintAssetBundle.hash(item.getValue());
                var source = CustomDeviceDefinition.fromJson(BlueprintAssetBundle.decode(item.getValue()).definition());
                String type = item.getKey().equals("component") ? "components" : source.deviceType;
                var def = BlueprintCustomAssets.installLibrary(item.getValue(), hash, type);
                if (item.getKey().equals("device")) {
                    def.libraryNamespace = namespace;
                    def.libraryName = name;
                    def.libraryId = id;
                    Path folder = directory().resolve(def.deviceType).resolve("_libraries").resolve(namespace);
                    Path file = folder.resolve(hash + "-" + archiveHash + ".aeropart");
                    for (Path cursor = file; cursor != null; cursor = cursor.getParent())
                        if (Files.isSymbolicLink(cursor)) throw new IOException("资源目录包含符号链接");
                    Files.createDirectories(folder);
                    byte[] data = def.toJson().getBytes(StandardCharsets.UTF_8);
                    writeDefinition(file, data);
                    definitions.put(file, def);
                }
            }
            return new Installed(archiveHash, resourcePack, Collections.unmodifiableMap(definitions));
        } catch (IllegalArgumentException | IllegalStateException ex) { throw new IOException("资源包清单无效", ex); }
    }

    private static String string(JsonObject manifest, String key) throws IOException {
        JsonElement value = manifest.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
            throw new IOException("Missing AeroIE library " + key);
        return value.getAsString();
    }

    private static String archiveContext(String namespace, String name, String id) {
        // Bind the internal metadata and member path, never the outer ZIP filename.
        return MANIFEST + "\n" + namespace + "\n" + name + "\n" + id + "\n";
    }

    private static void writeDefinition(Path file, byte[] data) throws IOException {
        String context = snapshotContext(file);
        if (Files.isRegularFile(file) && Files.size(file) == data.length + CustomLibraryCipher.OVERHEAD) {
            try {
                // Preserve the cache bytes so unchanged libraries produce the same server snapshot.
                if (Arrays.equals(data, CustomLibraryCipher.decrypt(Files.readAllBytes(file), context))) return;
            } catch (IOException ignored) { }
        }
        Path temporary = Files.createTempFile(file.getParent(), "library-", ".tmp");
        try {
            Files.write(temporary, CustomLibraryCipher.encrypt(data, context));
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary); }
    }

    private static Path runtimePack(ZipFile zip, Set<String> names, String context, String hash) throws IOException {
        // Minecraft's resource manager needs regular resource-pack files for Photon lookups.
        Path folder = ServerLibraryArchive.cache().resolve("library_packs");
        Files.createDirectories(folder);
        Path target = folder.resolve(hash + ".zip");
        Path temporary = Files.createTempFile(folder, "pack-", ".tmp");
        try {
            try (var output = new ZipOutputStream(Files.newOutputStream(temporary))) {
                for (String name : names.stream().filter(n -> n.equals("pack.mcmeta") || n.startsWith("assets/")).sorted().toList()) {
                    byte[] bytes = read(zip, zip.getEntry(name), 32 * 1024 * 1024);
                    if (name.startsWith("assets/")) bytes = CustomLibraryCipher.decrypt(bytes, context + name);
                    ZipEntry entry = new ZipEntry(name);
                    entry.setTime(0);
                    output.putNextEntry(entry);
                    output.write(bytes);
                    output.closeEntry();
                }
            }
            if (!Files.isRegularFile(target) || Files.mismatch(temporary, target) != -1)
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            return target;
        } finally { Files.deleteIfExists(temporary); }
    }

    public static boolean isActiveDefinition(Path path) {
        return loaded.values().stream().anyMatch(pack -> pack.definitions().containsKey(path));
    }

    static List<CustomDeviceDefinition> localDefinitions() {
        // Only active ZIPs contribute definitions. A copied cache file is never a local source.
        var definitions = new LinkedHashMap<Path, CustomDeviceDefinition>();
        loaded.values().forEach(pack -> definitions.putAll(pack.definitions()));
        return definitions.values().stream().map(CustomDeviceDefinition::copy).toList();
    }

    static CustomDeviceDefinition readSyncedDefinition(Path path) throws IOException {
        if (Files.size(path) > CustomDeviceDefinition.MAX_JSON_LENGTH + CustomLibraryCipher.OVERHEAD) return null;
        byte[] json = CustomLibraryCipher.decrypt(Files.readAllBytes(path), snapshotContext(path));
        var definition = CustomDeviceDefinition.fromJson(new String(json, StandardCharsets.UTF_8));
        return definition.isLibraryPart() && definition.libraryNamespace.equals(path.getParent().getFileName().toString())
                ? definition : null;
    }

    private static String snapshotContext(Path path) {
        return "AeroIE part\n" + path.getParent().getFileName() + "/" + path.getFileName();
    }
    private static byte[] read(ZipFile zip, ZipEntry entry, int limit) throws IOException {
        try (var in = zip.getInputStream(entry)) {
            byte[] bytes = in.readNBytes(limit + 1);
            if (bytes.length > limit) throw new IOException("资源文件过大");
            return bytes;
        }
    }
}
