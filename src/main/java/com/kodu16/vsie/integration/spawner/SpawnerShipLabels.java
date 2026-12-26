package com.kodu16.vsie.integration.spawner;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.server.ServerStartingEvent;

/** Captures blueprint identity through reflection and persists it in Sable's ship user data. */
public final class SpawnerShipLabels {
    private static final String TAG = "vsie:spawner_ship_label";
    private static Map<String, SpawnerShipLabel> definitions = Map.of();
    private static boolean reportedFailure;
    private static final ClassValue<PropertyAccess> ACCESS = new ClassValue<>() {
        @Override protected PropertyAccess computeValue(Class<?> type) {
            try {
                return new PropertyAccess(type.getMethod("getPackName"), type.getMethod("getSchematicName"));
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("Unsupported Spawner property metadata", exception);
            }
        }
    };

    private SpawnerShipLabels() {}

    /** Load definitions once per server session, outside scanning and rendering loops. */
    public static void onServerStarting(ServerStartingEvent event) {
        var path = FMLPaths.CONFIGDIR.get().resolve("vsie/spawner-ship-labels.json");
        definitions = Map.of();
        reportedFailure = false;
        try {
            Files.createDirectories(path.getParent());
            if (!Files.exists(path)) {
                try (var source = SpawnerShipLabels.class.getResourceAsStream("/assets/vsie/defaultconfig/spawner-ship-labels.json")) {
                    if (source == null) throw new IOException("Missing default ship label configuration");
                    Files.copy(source, path);
                }
            }
            try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                JsonObject ships = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("ships");
                Map<String, SpawnerShipLabel> parsed = new HashMap<>();
                if (ships != null) for (var entry : ships.entrySet()) {
                    JsonObject value = entry.getValue().getAsJsonObject();
                    parsed.put(entry.getKey(), new SpawnerShipLabel(field(value, "display_name"), field(value, "model")));
                }
                definitions = Map.copyOf(parsed);
            }
        } catch (IOException | RuntimeException exception) {
            LogUtils.getLogger().warn("Unable to load ship labels; blueprint names will be used without models", exception);
        }
    }

    /** Called after Spawner has assigned its random name; the raw IFF name is never changed. */
    public static void capture(ServerSubLevel ship, Object property) {
        if (ship == null || property == null) return;
        try {
            PropertyAccess access = ACCESS.get(property.getClass());
            String pack = SpawnerShipLabel.text(access.pack.invoke(property));
            String blueprint = SpawnerShipLabel.text(access.blueprint.invoke(property));
            var definition = definitions.getOrDefault(pack + ":" + blueprint, definitions.get(blueprint));
            String fallback = blueprint.replace('\\', '/');
            fallback = fallback.substring(fallback.lastIndexOf('/') + 1);
            int extension = fallback.lastIndexOf('.');
            if (extension > 0) fallback = fallback.substring(0, extension);
            String name = definition == null || definition.name().isBlank() ? fallback : definition.name();
            CompoundTag metadata = new CompoundTag();
            metadata.putString("Pack", pack);
            metadata.putString("Blueprint", blueprint);
            metadata.putString("Name", name.isBlank() ? "Ship" : name);
            metadata.putString("Model", definition == null || definition.model().isBlank()
                    ? stockModel(pack, blueprint) : definition.model());
            CompoundTag data = ship.getUserDataTag() == null ? new CompoundTag() : ship.getUserDataTag().copy();
            data.put(TAG, metadata);
            ship.setUserDataTag(data);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            if (!reportedFailure) {
                reportedFailure = true;
                LogUtils.getLogger().warn("Optional Spawner ship-label metadata could not be captured", exception);
            }
        }
    }

    /** Scanner sends structured presentation fields separately from the original name. */
    public static void copyToScan(ServerSubLevel ship, Map<String, Object> attributes) {
        var label = fromUserData(ship.getUserDataTag());
        if (label == null) return;
        attributes.put("spawnerShip", true);
        attributes.put("shipName", label.name());
        attributes.put("shipModel", label.model());
    }

    /** Read labels from live or archived ship metadata without loading its blocks. */
    public static SpawnerShipLabel fromUserData(CompoundTag data) {
        if (data == null || !data.contains(TAG, Tag.TAG_COMPOUND)) return null;
        var label = data.getCompound(TAG);
        String model = label.getString("Model");
        if (model.isBlank()) model = stockModel(label.getString("Pack"), label.getString("Blueprint"));
        return new SpawnerShipLabel(label.getString("Name"), model);
    }

    /** Recover stock XIR models and EAS classes for old saved labels without model fields. */
    private static String stockModel(String pack, String blueprint) {
        String file = blueprint.replace('\\', '/');
        file = file.substring(file.lastIndexOf('/') + 1);
        int classMarker = file.toLowerCase(java.util.Locale.ROOT).indexOf("_class_");
        if (classMarker > 0) {
            // EAS blueprint names encode the class before _class_; eas_ is only a file prefix.
            String type = file.substring(0, classMarker).replaceFirst("(?i)^eas_", "");
            return type.replace('_', ' ').toUpperCase(java.util.Locale.ROOT);
        }
        for (char model : "FMNTPH".toCharArray()) {
            String lower = String.valueOf(model).toLowerCase(java.util.Locale.ROOT);
            if (("ebl_xir_" + lower + "_deepspace").equalsIgnoreCase(pack)
                    || ("xir " + lower + ".nbt").equalsIgnoreCase(blueprint)) return String.valueOf(model);
        }
        return "";
    }

    private static String field(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull()
                ? SpawnerShipLabel.text(object.get(key).getAsString()) : "";
    }

    private record PropertyAccess(Method pack, Method blueprint) {}
}
