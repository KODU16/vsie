package com.kodu16.vsie.content.aeroie_custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Logical component identity survives ZIP names, source directories and private export namespaces. */
public final class CustomComponentIdentity {
    private CustomComponentIdentity() { }
    public static String legacy(CustomDeviceDefinition definition) {
        // Old definitions use a path-independent migration key; saving them persists it permanently.
        var seed = new StringBuilder(definition.deviceType).append(':').append(definition.id).append(':').append(definition.assetSource);
        definition.bones.stream().sorted(Comparator.comparing(bone -> bone.id)).forEach(bone -> seed.append('|')
                .append(bone.id).append('/').append(bone.parent).append(Arrays.toString(bone.position))
                .append(Arrays.toString(bone.pivot)).append(Arrays.toString(bone.rotation)).append(Arrays.toString(bone.scale)));
        return "aeroie_legacy:" + UUID.nameUUIDFromBytes(seed.toString().getBytes(StandardCharsets.UTF_8));
    }
    public static void normalize(CustomDeviceDefinition definition) {
        if (definition.componentId == null || definition.componentId.isBlank()) definition.componentId = legacy(definition);
        var key = net.minecraft.resources.ResourceLocation.tryParse(definition.componentId);
        if (key == null) throw new IllegalArgumentException("Invalid custom component identity");
        definition.componentId = key.toString();
    }
    public record Installed(Map<String, CustomDeviceDefinition> identities, Map<String, List<CustomDeviceDefinition>> names) {
        public CustomDeviceDefinition resolve(String type, String identity, CustomDeviceDefinition old) {
            var found = identities.get(type + "/" + identity);
            if (found != null) return found.copy();
            // Legacy blueprints may predate identity persistence. Ambiguous same-name packages are never guessed.
            if (old != null && identity.startsWith("aeroie_legacy:")) {
                var candidates = names.getOrDefault(type + "/" + old.id, List.of());
                if (candidates.size() == 1) return candidates.getFirst().copy();
            }
            return null;
        }
    }
    public static Installed installed() {
        var identities = new LinkedHashMap<String, CustomDeviceDefinition>();
        // Latest installed definition wins when copied/re-published libraries intentionally share one logical ID.
        for (String type : CustomDeviceDefinition.DEVICE_TYPES) {
            Path root = CustomDeviceStorage.rootForDeviceType(type);
            if (!Files.isDirectory(root)) continue;
            try (var files = Files.walk(root, 16)) {
                for (Path file : files.filter(Files::isRegularFile).filter(path -> !Files.isSymbolicLink(path))
                        .filter(path -> !CustomDeviceStorage.isLibraryPath(root.relativize(path)))
                        .filter(path -> path.toString().endsWith(CustomDeviceStorage.DEFINITION_EXTENSION))
                        .sorted(Comparator.comparingLong(CustomComponentIdentity::modified).reversed().thenComparing(Path::toString)).toList()) {
                    try {
                        if (Files.size(file) > CustomDeviceDefinition.MAX_JSON_LENGTH) continue;
                        var definition = CustomDeviceDefinition.fromJson(Files.readString(file, StandardCharsets.UTF_8));
                        if (!definition.isLibraryPart() && !definition.usesLibraryAssets()
                                && definition.deviceType.equals(type) && CustomDeviceResourceGuard.isLoadableDefinition(definition))
                            identities.putIfAbsent(type + "/" + definition.componentId, definition);
                    } catch (java.io.IOException | IllegalArgumentException ignored) { }
                }
            } catch (java.io.IOException ignored) { }
        }
        // Legacy blueprints can still bind an installed copy when the editable original is unavailable.
        for (var definition : CustomDeviceStorage.loadLibraryDefinitions())
            if (CustomDeviceResourceGuard.isLoadableDefinition(definition))
                identities.putIfAbsent(definition.deviceType + "/" + definition.componentId, definition);
        var names = new HashMap<String, List<CustomDeviceDefinition>>();
        identities.values().forEach(definition -> names.computeIfAbsent(definition.deviceType + "/" + definition.id,
                ignored -> new ArrayList<>()).add(definition));
        return new Installed(Map.copyOf(identities), Map.copyOf(names));
    }
    private static long modified(Path path) {
        try { return Files.getLastModifiedTime(path).toMillis(); } catch (java.io.IOException ignored) { return 0; }
    }
}
