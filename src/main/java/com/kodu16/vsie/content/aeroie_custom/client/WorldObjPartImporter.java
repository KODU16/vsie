package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceAssetPackage;
import com.kodu16.vsie.content.aeroie_custom.CustomDeviceStorage;
import com.kodu16.vsie.content.worldobj.*;
import com.kodu16.vsie.registries.ModNetworking;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;

/** Copies a reusable OBJ package into a padded PNG atlas and save-owned geometry, without writing files. */
final class WorldObjPartImporter {
    private WorldObjPartImporter() { }
    static void add(WorldObjBlockEntity block, String type, CustomDeviceAssetPackage part) throws IOException {
        CustomObjMesh mesh = CustomObjMesh.load(CustomDeviceStorage.resolveResource(type, part.modelPath()));
        Map<String, String> textures = CustomDeviceAssetCache.materialTextures(type, part.modelPath());
        Map<String, NativeImage> images = new LinkedHashMap<>();
        Map<String, String> materialPaths = new LinkedHashMap<>();
        try {
            int tile = 16;
            for (String material : mesh.materials()) {
                String path = textures.getOrDefault(material, part.texturePath());
                materialPaths.put(material, path);
                if (!images.containsKey(path)) {
                    var file = CustomDeviceStorage.resolveResource(type, path);
                    if (!Files.isRegularFile(file) || Files.size(file) > WorldObjAsset.MAX_BYTES) throw new IOException("Missing or oversized part texture");
                    try (var stream = Files.newInputStream(file)) {
                        byte[] header = stream.readNBytes(24);
                        if (header.length < 24) throw new IOException("Invalid part PNG");
                        var bytes = java.nio.ByteBuffer.wrap(header);
                        if (bytes.getInt(16) < 1 || bytes.getInt(20) < 1 || bytes.getInt(16) > 1024 || bytes.getInt(20) > 1024)
                            throw new IOException("Part texture exceeds 1024 pixels");
                    }
                    NativeImage image;
                    try (var stream = Files.newInputStream(file)) { image = NativeImage.read(stream); }
                    images.put(path, image); tile = Math.max(tile, Math.max(image.getWidth(), image.getHeight()) + 4);
                }
            }
            if (images.isEmpty() || images.size() > 64) throw new IOException("Empty or oversized material list");
            int columns = (int) Math.ceil(Math.sqrt(images.size())), size = 16;
            while (size < columns * tile) size *= 2;
            if (size > 2048) throw new IOException("Part texture atlas exceeds 2048 pixels");
            try (NativeImage atlas = new NativeImage(size, size, true)) {
                Map<String, float[]> rectsByPath = new HashMap<>(); int imageIndex = 0;
                for (var entry : images.entrySet()) {
                    NativeImage image = entry.getValue(); int x = (imageIndex % columns) * tile + 2, y = (imageIndex / columns) * tile + 2;
                    for (int dy = -2; dy < image.getHeight() + 2; dy++) for (int dx = -2; dx < image.getWidth() + 2; dx++)
                        atlas.setPixelRGBA(x + dx, y + dy, image.getPixelRGBA(Math.clamp(dx, 0, image.getWidth() - 1), Math.clamp(dy, 0, image.getHeight() - 1)));
                    rectsByPath.put(entry.getKey(), new float[]{x / (float) size, y / (float) size, image.getWidth() / (float) size, image.getHeight() / (float) size});
                    imageIndex++;
                }
                Map<String, float[]> rects = new HashMap<>(); materialPaths.forEach((material, path) -> rects.put(material, rectsByPath.get(path)));
                byte[] bundle = new WorldObjAsset(mesh.embeddedObj(rects), atlas.asByteArray()).encode();
                WorldObjAsset.decode(bundle); UUID upload = UUID.randomUUID();
                for (int offset = 0; offset < bundle.length; offset += WorldObjAsset.CHUNK_BYTES)
                    ModNetworking.sendToServer(new WorldObjPackets.Part(block.getBlockPos(), block.assetId(), upload, part.name(), offset, bundle.length,
                            Arrays.copyOfRange(bundle, offset, Math.min(bundle.length, offset + WorldObjAsset.CHUNK_BYTES))));
            }
        } finally { images.values().forEach(NativeImage::close); }
    }
}
