package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceStorage;
import com.mojang.logging.LogUtils;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;

/** Reloads external OBJ and PNG files when their modification timestamp changes. */
public final class CustomDeviceAssetCache {
    private static final Map<Path, MeshEntry> MESHES = new HashMap<>();
    private record PendingMesh(FileTime modified, java.util.concurrent.Future<CustomObjMesh> task) { }
    private static final Map<Path, PendingMesh> PENDING = new HashMap<>();
    // One bounded worker parses large meshes without blocking rendering or flooding memory with concurrent loads.
    private static final java.util.concurrent.ThreadPoolExecutor LOADER = new java.util.concurrent.ThreadPoolExecutor(
            1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS,
            new java.util.concurrent.ArrayBlockingQueue<>(64), task -> {
                Thread thread = new Thread(task, "AeroIE OBJ loader"); thread.setDaemon(true); return thread;
            });
    private static final Map<Path, TextureEntry> TEXTURES = new HashMap<>();
    private static final Map<String, String> MATERIAL_TEXTURES = new HashMap<>();
    private static final Map<String, Map<String, String>> MATERIAL_TEXTURE_MAPS = new HashMap<>();
    private static final Logger LOGGER = LogUtils.getLogger();
    private record FileStamp(long checked, FileTime modified) {}
    private static final Map<Path, FileStamp> FILE_STAMPS = new HashMap<>();

    // Many projectiles share these files; poll modification times at most four times per second per path.
    static FileTime modified(Path path) throws IOException {
        long now = System.currentTimeMillis();
        FileStamp stamp = FILE_STAMPS.get(path);
        if (stamp != null && now - stamp.checked() >= 0 && now - stamp.checked() < 250) return stamp.modified();
        FileTime time = Files.getLastModifiedTime(path);
        FILE_STAMPS.put(path, new FileStamp(now, time));
        return time;
    }

    private CustomDeviceAssetCache() {
    }

    public static void invalidateBlueprintMaterials() {
        // Missing-material lookups made before a blueprint download must not stay cached as empty.
        MATERIAL_TEXTURES.clear(); MATERIAL_TEXTURE_MAPS.clear();
    }

    static CustomObjMesh mesh(String relativePath) {
        return mesh("turret", relativePath);
    }

    static CustomObjMesh mesh(String deviceType, String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            return CustomObjMesh.EMPTY;
        }
        try {
            Path path = CustomDeviceStorage.resolveResource(deviceType, relativePath);
            FileTime modified = modified(path);
            MeshEntry cached = MESHES.get(path);
            if (cached == null || !cached.modified.equals(modified)) {
                // Routine reloads stay silent; actual load failures are still reported below.
                CustomObjMesh replacement = CustomObjMesh.load(path);
                PendingMesh pending = PENDING.remove(path);
                if (pending != null) { pending.task.cancel(true); LOADER.purge(); }
                if (cached != null) cached.mesh.closeGpu();
                cached = new MeshEntry(modified, replacement);
                MESHES.put(path, cached);
            }
            return cached.mesh;
        } catch (IOException | IllegalArgumentException exception) {
            LOGGER.warn("Cannot load AeroIE OBJ: deviceType={} relativePath={} error={}",
                    deviceType, relativePath, exception.toString());
            return CustomObjMesh.EMPTY;
        }
    }

    /** Rendering never waits for disk parsing; edited meshes retain their previous visual until ready. */
    static CustomObjMesh meshForRender(String deviceType, String relativePath) {
        if (relativePath == null || relativePath.isBlank()) return CustomObjMesh.EMPTY;
        try {
            Path path = CustomDeviceStorage.resolveResource(deviceType, relativePath);
            FileTime modified = modified(path);
            MeshEntry cached = MESHES.get(path);
            if (cached != null && cached.modified.equals(modified)) return cached.mesh;
            PendingMesh pending = PENDING.get(path);
            if (pending != null && !pending.modified.equals(modified)) {
                pending.task.cancel(true); PENDING.remove(path); LOADER.purge(); pending = null;
            }
            if (pending == null && PENDING.size() < 64 && LOADER.getQueue().remainingCapacity() > 0) {
                pending = new PendingMesh(modified, LOADER.submit(() -> {
                    try { return CustomObjMesh.load(path); }
                    catch (IOException | IllegalArgumentException exception) {
                        if (!Thread.currentThread().isInterrupted())
                            LOGGER.warn("Cannot load AeroIE OBJ: path={} error={}", path, exception.toString());
                        return CustomObjMesh.EMPTY;
                    }
                }));
                PENDING.put(path, pending);
            }
            if (pending != null && pending.task.isDone()) {
                CustomObjMesh replacement = pending.task.get();
                PENDING.remove(path);
                if (cached != null) cached.mesh.closeGpu();
                MESHES.put(path, new MeshEntry(modified, replacement));
                return replacement;
            }
            return cached == null ? CustomObjMesh.EMPTY : cached.mesh;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt(); return CustomObjMesh.EMPTY;
        } catch (IOException | IllegalArgumentException | java.util.concurrent.ExecutionException exception) {
            return CustomObjMesh.EMPTY;
        }
    }

    /** Resolves a fresh copy of the cached OBJ-local bounds center. */
    static Vector3f modelCenter(String relativePath) {
        return modelCenter("turret", relativePath);
    }

    static Vector3f modelCenter(String deviceType, String relativePath) {
        return mesh(deviceType, relativePath).center();
    }

    static ResourceLocation texture(String relativePath, ResourceLocation fallback) {
        return texture("turret", relativePath, fallback);
    }

    public static ResourceLocation texture(String deviceType, String relativePath, ResourceLocation fallback) {
        if (relativePath == null || relativePath.isBlank()) {
            return fallback;
        }
        try {
            Path path = CustomDeviceStorage.resolveResource(deviceType, relativePath);
            FileTime modified = modified(path);
            TextureEntry cached = TEXTURES.get(path);
            if (cached == null || !cached.modified.equals(modified)) {
                if (cached != null) {
                    Minecraft.getInstance().getTextureManager().release(cached.location);
                }
                try (InputStream stream = Files.newInputStream(path)) {
                    DynamicTexture texture = new DynamicTexture(NativeImage.read(stream));
                    ResourceLocation location = Minecraft.getInstance().getTextureManager()
                            .register("vsie_custom_turret", texture);
                    cached = new TextureEntry(modified, location);
                    TEXTURES.put(path, cached);
                }
            }
            return cached.location;
        } catch (IOException | IllegalArgumentException exception) {
            return fallback;
        }
    }

    /** Uses the OBJ material only when the definition has no explicit texture override. */
    static String texturePath(String modelPath, String explicitTexturePath) {
        return texturePath("turret", modelPath, explicitTexturePath);
    }

    static String texturePath(String deviceType, String modelPath, String explicitTexturePath) {
        if (explicitTexturePath != null && !explicitTexturePath.isBlank()) {
            return explicitTexturePath;
        }
        if (modelPath == null || modelPath.isBlank()) {
            return "";
        }
        return MATERIAL_TEXTURES.computeIfAbsent(deviceType + ":" + modelPath,
                ignored -> CustomObjMaterialResolver.resolveTexture(deviceType, modelPath));
    }

    /** Resolves each OBJ material's diffuse texture for multi-material rendering, cached per model. */
    static Map<String, String> materialTextures(String deviceType, String modelPath) {
        if (modelPath == null || modelPath.isBlank()) {
            return Map.of();
        }
        return MATERIAL_TEXTURE_MAPS.computeIfAbsent(deviceType + ":" + modelPath,
                ignored -> CustomObjMaterialResolver.resolveTextures(deviceType, modelPath));
    }

    /** Drops file-backed render entries when the active library root changes. */
    public static void invalidateMeshes() {
        // An explicit editor refresh bypasses the routine timestamp polling interval.
        FILE_STAMPS.clear();
        PENDING.values().forEach(pending -> pending.task.cancel(true)); PENDING.clear(); LOADER.purge();
        MESHES.values().forEach(entry -> entry.mesh.closeGpu());
        MESHES.clear();
        MATERIAL_TEXTURES.clear();
        MATERIAL_TEXTURE_MAPS.clear();
    }

    private record MeshEntry(FileTime modified, CustomObjMesh mesh) {
    }

    private record TextureEntry(FileTime modified, ResourceLocation location) {
    }
}
