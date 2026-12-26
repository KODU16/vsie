package com.kodu16.vsie.content.aeroie_custom;

import com.google.gson.*;
import com.kodu16.vsie.integration.blueprint.BlueprintAssetBundle;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.loading.FMLPaths;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Collects external Photon resources into a private resource-pack namespace, including nested FX. */
public final class LibraryFxAssets {
    @FunctionalInterface public interface ResourceReader { byte[] read(ResourceLocation location) throws IOException; }
    private final String namespace = "aeroie_library_" + UUID.randomUUID().toString().replace("-", "");
    private final Map<String, byte[]> assets = new TreeMap<>();
    private final Map<String, String> mapped = new HashMap<>();
    private final ResourceReader reader;
    private long total;
    public LibraryFxAssets(ResourceReader reader) { this.reader = reader; }
    public String namespace() { return namespace; }
    public Map<String, byte[]> assets() { return Collections.unmodifiableMap(assets); }
    public byte[] rewriteBundle(byte[] bytes) throws IOException {
        var bundle = BlueprintAssetBundle.decode(bytes);
        Map<String, byte[]> files = new TreeMap<>(bundle.files());
        for (var entry : files.entrySet()) if (entry.getKey().endsWith(".fx")) entry.setValue(rewriteFx(entry.getValue()));
        return new BlueprintAssetBundle(bundle.definition(), files).encode();
    }
    private byte[] rewriteFx(byte[] bytes) throws IOException {
        CompoundTag tag;
        try (var in = new ByteArrayInputStream(bytes)) { tag = NbtIo.readCompressed(in, NbtAccounter.create(32L * 1024 * 1024)); }
        rewriteTag(tag);
        var out = new ByteArrayOutputStream(); NbtIo.writeCompressed(tag, out); return out.toByteArray();
    }
    private void rewriteTag(Tag tag) throws IOException {
        if (tag instanceof CompoundTag compound) {
            for (String key : new ArrayList<>(compound.getAllKeys())) {
                Tag value = compound.get(key);
                if (value instanceof StringTag string) compound.putString(key, reference(string.getAsString()));
                else rewriteTag(value);
            }
        } else if (tag instanceof ListTag list) {
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i) instanceof StringTag string) list.set(i, StringTag.valueOf(reference(string.getAsString())));
                else rewriteTag(list.get(i));
            }
        }
    }
    private JsonElement rewriteJson(JsonElement value) throws IOException {
        if (value.isJsonObject()) {
            for (var entry : value.getAsJsonObject().entrySet()) entry.setValue(rewriteJson(entry.getValue()));
        } else if (value.isJsonArray()) {
            var array = value.getAsJsonArray(); for (int i = 0; i < array.size(); i++) array.set(i, rewriteJson(array.get(i)));
        } else if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) return new JsonPrimitive(reference(value.getAsString()));
        return value;
    }
    private String reference(String text) throws IOException {
        if (!text.contains(":")) return text;
        if (mapped.containsKey(text)) return mapped.get(text);
        ResourceLocation id = ResourceLocation.tryParse(text);
        if (id == null || id.getPath().contains("..")) return text;
        boolean customFx = id.getNamespace().equals("aeroie_custom");
        String path = customFx ? "fx/" + id.getPath() + ".fx" : id.getPath();
        ResourceLocation source = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), path);
        byte[] bytes = customFx ? readFile(CustomFxResources.resolve(id.getPath())) : external(source);
        boolean fxAsset = customFx;
        // Photon sub-FX identifiers omit both the fx/ prefix and .fx suffix.
        if (bytes == null && !customFx) {
            path = "fx/" + id.getPath() + ".fx";
            source = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), path);
            bytes = external(source); fxAsset = bytes != null;
        }
        // Built-in mod assets keep their identifiers and do not inflate exported archives.
        if (bytes == null) {
            if (customFx || id.getNamespace().startsWith("aeroie_library_"))
                throw new IOException("缺少被引用的共享特效资源: " + text);
            return text;
        }
        if (mapped.size() >= 1024 || bytes.length > 8 * 1024 * 1024 || (total += bytes.length) > 128L * 1024 * 1024)
            throw new IOException("Photon 外部资源过大或依赖过多");
        // Keep each source namespace when combining libraries whose relative texture names may match.
        String destination = fxAsset
                ? customFx ? "fx/_external/" + id.getPath() + ".fx" : "fx/" + id.getNamespace() + "/" + id.getPath() + ".fx"
                : id.getNamespace() + "/" + path;
        String result = namespace + ":" + (fxAsset ? destination.substring(3, destination.length() - 3) : destination);
        mapped.put(text, result); // Register before recursion so cyclic sub-FX references terminate.
        if (path.endsWith(".fx")) bytes = rewriteFx(bytes);
        else if (path.endsWith(".json")) {
            try { bytes = rewriteJson(JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8))).toString().getBytes(StandardCharsets.UTF_8); }
            catch (JsonParseException ex) { throw new IOException("Photon JSON 资源损坏: " + text, ex); }
        }
        assets.put("assets/" + namespace + "/" + destination, bytes);
        if (path.endsWith(".png")) {
            byte[] metadata = external(ResourceLocation.fromNamespaceAndPath(source.getNamespace(), path + ".mcmeta"));
            if (metadata != null) assets.put("assets/" + namespace + "/" + destination + ".mcmeta", metadata);
        }
        return result;
    }
    private byte[] external(ResourceLocation id) throws IOException {
        for (String folder : List.of("ldlib2/assets", "AeroIE/assets")) {
            Path root = FMLPaths.GAMEDIR.get().resolve(folder).toAbsolutePath().normalize();
            Path path = root.resolve(id.getNamespace()).resolve(id.getPath()).normalize();
            if (path.startsWith(root)) { byte[] bytes = readFile(path); if (bytes != null) return bytes; }
        }
        // The caller can also resolve assets supplied by enabled resource packs.
        return reader.read(id);
    }
    private static byte[] readFile(Path path) throws IOException {
        if (!Files.isRegularFile(path)) return null;
        if (Files.size(path) > 8 * 1024 * 1024) throw new IOException("Photon 资源过大: " + path);
        return Files.readAllBytes(path);
    }
}
