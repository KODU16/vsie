package com.kodu16.vsie.content.aeroie_custom;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;

/** A visual-only snapshot; no device logic, references to editable definitions, or recursive projectiles. */
public final class CustomProjectileModel {
    // NBT represents JSON booleans as byte numbers; accept legacy numeric booleans recursively.
    private static final com.google.gson.JsonDeserializer<Boolean> NBT_BOOLEAN = (json,type,context) -> {
        if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isNumber()) {
            double value = json.getAsDouble();
            if (value == 0 || value == 1) return value == 1;
            throw new com.google.gson.JsonParseException("Invalid NBT boolean: " + value);
        }
        return json.getAsBoolean();
    };
    private static final Gson GSON = new com.google.gson.GsonBuilder()
            .registerTypeAdapter(boolean.class,NBT_BOOLEAN)
            .registerTypeAdapter(Boolean.class,NBT_BOOLEAN).create();
    public String source = "default";
    public String resourceType = "decoration";
    public String name = "";
    public String assetSource = "obj";
    public String geckoModel = "";
    public String geckoTexture = "";
    public List<CustomDeviceDefinition.Bone> bones = new ArrayList<>();
    public float[] offset = new float[]{0, 0, 0};
    public float[] rotation = new float[]{0, 0, 0};
    private transient CompoundTag cachedTag;
    private transient CustomDeviceDefinition renderDefinition;

    public boolean enabled() { return !"default".equals(source); }

    public static CustomProjectileModel fromDecoration(CustomDeviceDefinition definition, String source) {
        if (!"decoration".equals(definition.deviceType)) throw new IllegalArgumentException("Select a decoration definition");
        var copy = definition.copy();
        var model = new CustomProjectileModel();
        model.source = source;
        model.resourceType = copy.deviceType;
        model.name = copy.name;
        model.assetSource = copy.assetSource;
        model.geckoModel = copy.isGeckoAsset() ? copy.geckoModel : "";
        model.geckoTexture = copy.geckoTexture;
        model.bones = copy.bones;
        // A projectile carries geometry only; its attached Photon effect is configured independently.
        for (var bone : model.bones) bone.pointFx = new CustomFxConfig();
        model.normalizeAndValidate();
        return model;
    }

    public void normalizeAndValidate() {
        renderDefinition = null;
        source = source == null ? "default" : source.trim().toLowerCase(java.util.Locale.ROOT);
        resourceType = resourceType == null ? "decoration" : resourceType.trim().toLowerCase(java.util.Locale.ROOT);
        assetSource = assetSource == null ? "obj" : assetSource.trim().toLowerCase(java.util.Locale.ROOT);
        geckoModel = CustomDeviceStorage.normalizeRelativePath(geckoModel);
        geckoTexture = CustomDeviceStorage.normalizeRelativePath(geckoTexture);
        if (bones == null) bones = new ArrayList<>();
        if (!List.of("default", "obj", "decoration", "geckolib").contains(source))
            throw new IllegalArgumentException("Invalid projectile model source");
        if (!CustomDeviceDefinition.DEVICE_TYPES.contains(resourceType) && !"components".equals(resourceType))
            throw new IllegalArgumentException("Invalid projectile resource root");
        if (name == null || name.length() > 64) throw new IllegalArgumentException("Invalid projectile model name");
        for (float[] vector : new float[][]{offset, rotation}) {
            if (vector == null || vector.length != 3) throw new IllegalArgumentException("Invalid projectile transform");
            for (float value : vector) if (!Float.isFinite(value)) throw new IllegalArgumentException("Non-finite projectile transform");
        }
        if (enabled()) {
            if (!List.of("obj", "geckolib").contains(assetSource)) throw new IllegalArgumentException("Invalid projectile model asset source");
            if ("obj".equals(source) && !"obj".equals(assetSource)
                    || "geckolib".equals(source) && !"geckolib".equals(assetSource))
                throw new IllegalArgumentException("Projectile source does not match its geometry");
            visualDefinition(false).normalizeAndValidate();
        }
        cachedTag = null;
    }

    /** Render roots may be the weapon's isolated blueprint folder; semantic bones stay decoration bones. */
    public CustomDeviceDefinition visualDefinition(boolean forRendering) {
        if (forRendering && renderDefinition != null) return renderDefinition;
        CustomDeviceDefinition result = CustomDeviceDefinition.createNew("projectile_model", "decoration");
        result.name = name.isBlank() ? "Projectile" : name;
        result.assetSource = assetSource;
        result.geckoModel = geckoModel;
        result.geckoTexture = geckoTexture;
        result.bones = bones;
        if (forRendering) { result.deviceType = resourceType; renderDefinition = result; }
        return result;
    }

    public List<String> paths() {
        var paths = new ArrayList<String>();
        if (!enabled()) return paths;
        if (!geckoModel.isBlank()) paths.add(geckoModel);
        if (!geckoTexture.isBlank()) paths.add(geckoTexture);
        for (var bone : bones) {
            if (!bone.model.isBlank()) paths.add(bone.model);
            if (!bone.texture.isBlank()) paths.add(bone.texture);
        }
        return paths;
    }

    public void remap(UnaryOperator<String> map) {
        renderDefinition = null;
        geckoModel = geckoModel.isBlank() ? "" : map.apply(geckoModel);
        geckoTexture = geckoTexture.isBlank() ? "" : map.apply(geckoTexture);
        for (var bone : bones) {
            if (!bone.model.isBlank()) bone.model = map.apply(bone.model);
            if (!bone.texture.isBlank()) bone.texture = map.apply(bone.texture);
        }
        cachedTag = null;
    }

    /** Cache structured NBT once per authored configuration rather than JSON-encoding every shot. */
    public CompoundTag toTag() {
        if (cachedTag == null) cachedTag = (CompoundTag) JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, GSON.toJsonTree(this));
        return cachedTag;
    }

    public static CustomProjectileModel fromTag(CompoundTag tag) {
        if (tag.isEmpty()) return new CustomProjectileModel();
        var model = GSON.fromJson(NbtOps.INSTANCE.convertTo(JsonOps.INSTANCE, tag), CustomProjectileModel.class);
        model.normalizeAndValidate();
        return model;
    }
}
