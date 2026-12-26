package com.kodu16.vsie.content.aeroie_custom;

import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.json.typeadapter.KeyFramesAdapter;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.nio.file.attribute.FileTime;
import com.google.gson.JsonObject;
import com.google.gson.JsonArray;

/** Loads saved custom-device GeckoLib geo files from AeroIE device folders into GeckoLib's model cache. */
public final class CustomDeviceGeoResources {
    public static final String NAMESPACE = "aeroie_custom";
    private static final String RESOURCE_PREFIX = "geo/custom_device/";
    private static final long MAX_GEO_BYTES = 2L * 1024L * 1024L;
    private static final Map<ResourceLocation, FileTime> MODIFIED = new HashMap<>();

    private CustomDeviceGeoResources() {
    }

    public static ResourceLocation toResourceLocation(String deviceType, String relativeGeoPath) {
        String normalized = CustomDeviceStorage.normalizeRelativePath(relativeGeoPath);
        if (normalized.isBlank()) {
            throw new IllegalArgumentException("Custom GeckoLib model path is empty");
        }
        return ResourceLocation.fromNamespaceAndPath(NAMESPACE, RESOURCE_PREFIX + deviceType + "/" + normalized);
    }

    public static boolean ensureLoaded(String deviceType, String relativeGeoPath) {
        String normalized = CustomDeviceStorage.normalizeRelativePath(relativeGeoPath);
        if (normalized.isBlank()) {
            return false;
        }
        ResourceLocation location = toResourceLocation(deviceType, normalized);
        try {
            Path path = CustomDeviceStorage.resolveResource(deviceType, normalized);
            FileTime modified = Files.getLastModifiedTime(path);
            if (modified.equals(MODIFIED.get(location)) && GeckoLibCache.getBakedModels().containsKey(location)) return true;
            BakedGeoModel model = readModel(path, normalized.startsWith("geckolib/"), deviceType);
            cacheModel(location, model);
            MODIFIED.put(location, modified);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    /** A separate cache key keeps per-project pivot overrides out of other devices sharing the same geometry. */
    public static ResourceLocation toResourceLocation(CustomDeviceDefinition definition) {
        String key=CustomNativePivotGeometry.signature(definition);
        return toResourceLocation(definition.deviceType,definition.geckoModel+(key.isEmpty()?"":"_pivots_"+key));
    }
    public static boolean ensureLoaded(CustomDeviceDefinition definition) {
        if(CustomNativePivotGeometry.signature(definition).isEmpty())return ensureLoaded(definition.deviceType,definition.geckoModel);
        try {
            Path path=CustomDeviceStorage.resolveResource(definition.deviceType,definition.geckoModel);
            var location=toResourceLocation(definition);var modified=Files.getLastModifiedTime(path);
            if(modified.equals(MODIFIED.get(location)) && GeckoLibCache.getBakedModels().containsKey(location))return true;
            var document=new JsonObject();document.addProperty("format_version","1.12.0");
            var geometries=new JsonArray();geometries.add(CustomNativePivotGeometry.geometry(path,definition));
            document.add("minecraft:geometry",geometries);
            var model=KeyFramesAdapter.GEO_GSON.fromJson(document,Model.class);
            cacheModel(location,BakedModelFactory.getForNamespace(NAMESPACE).constructGeoModel(GeometryTree.fromModel(model)));
            MODIFIED.put(location,modified);return true;
        } catch(Exception ignored){return false;}
    }

    private static BakedGeoModel readModel(Path path, boolean nativeAsset, String deviceType) throws IOException {
        if (!Files.isRegularFile(path) || Files.size(path) > MAX_GEO_BYTES) {
            throw new IOException("Missing or oversized custom GeckoLib model file");
        }
        // Apply the same attachment aliases and synthetic root used by the import contract.
        Model model;
        if (nativeAsset) {
            JsonObject document = new JsonObject();
            document.addProperty("format_version", "1.12.0");
            JsonArray geometries = new JsonArray();
            geometries.add(CustomGeckoAsset.readGeometry(path, !"decoration".equals(deviceType)));
            document.add("minecraft:geometry", geometries);
            model = KeyFramesAdapter.GEO_GSON.fromJson(document, Model.class);
        } else {
            model = KeyFramesAdapter.GEO_GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), Model.class);
        }
        return BakedModelFactory.getForNamespace(NAMESPACE).constructGeoModel(GeometryTree.fromModel(model));
    }

    private static void cacheModel(ResourceLocation location, BakedGeoModel model) throws Exception {
        try {
            GeckoLibCache.getBakedModels().put(location, model);
        } catch (UnsupportedOperationException unsupported) {
            Field field = GeckoLibCache.class.getDeclaredField("MODELS");
            field.setAccessible(true);
            Map<ResourceLocation, BakedGeoModel> mutable = new HashMap<>(GeckoLibCache.getBakedModels());
            mutable.put(location, model);
            field.set(null, mutable);
        }
    }
}
