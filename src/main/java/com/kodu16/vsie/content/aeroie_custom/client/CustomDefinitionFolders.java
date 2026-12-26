package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.*;
import net.minecraft.client.gui.Font;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import java.util.*;

/** Lightweight folder metadata shared by both definition loaders; rendering/filtering never rereads files. */
final class CustomDefinitionFolders {
    record Summary(String fileName, String name, String type) { }
    private record Folder(Set<String> usableNames, List<String> types, List<Summary> summaries) { }
    private final Map<String, Folder> folders = new LinkedHashMap<>();
    private final Map<String, List<CustomDeviceStorage.DefinitionFile>> packageFolders = new LinkedHashMap<>();
    private String loadedPath;
    private List<CustomDeviceStorage.DefinitionFile> loadedFiles = List.of();
    static CustomDefinitionFolders scan() {
        var result = new CustomDefinitionFolders();
        for (String path : CustomDeviceStorage.scanDirectories()) {
            Set<String> names = new LinkedHashSet<>(), types = new LinkedHashSet<>();
            List<Summary> summaries = new ArrayList<>();
            for (var file : CustomDeviceStorage.loadDefinitionFiles(path)) {
                if (!usable(file.definition())) continue;
                names.add(file.fileName()); types.add(file.definition().deviceType);
                summaries.add(new Summary(file.fileName(), file.definition().name, file.definition().deviceType));
            }
            // Retain only tiny metadata instead of keeping every full model definition in memory.
            result.folders.put(path, new Folder(Set.copyOf(names), CustomDeviceDefinition.DEVICE_TYPES.stream().filter(types::contains).toList(), List.copyOf(summaries)));
        }
        return result;
    }

    /** The placer may browse read-only packages alongside the editable definitions. */
    static CustomDefinitionFolders scanForPlacement() {
        var result = scan();
        for (var definition : CustomDeviceStorage.loadLibraryDefinitions()) {
            if (!usable(definition)) continue;
            String label = definition.libraryName == null || definition.libraryName.isBlank()
                    ? definition.libraryNamespace : definition.libraryName;
            String path = definition.libraryNamespace + ":" + label;
            var files = result.packageFolders.computeIfAbsent(path, ignored -> new ArrayList<>());
            files.add(new CustomDeviceStorage.DefinitionFile(Integer.toString(files.size()), definition));
        }
        result.packageFolders.forEach((path, files) -> {
            var summaries = files.stream().map(file -> new Summary(file.fileName(), file.definition().name,
                    file.definition().deviceType)).toList();
            var names = new LinkedHashSet<String>();
            summaries.forEach(summary -> names.add(summary.fileName()));
            result.folders.put(path, new Folder(names, summaries.stream().map(Summary::type).distinct().toList(), summaries));
        });
        return result;
    }
    List<String> paths(boolean showOther) {
        return folders.entrySet().stream().filter(e -> showOther || !e.getValue().usableNames.isEmpty()).map(Map.Entry::getKey).toList();
    }
    /** Filter folder types from cached metadata, without reopening resource files. */
    List<String> paths(boolean showOther, java.util.function.Predicate<String> enabled) {
        return folders.entrySet().stream().filter(e -> e.getValue().types.isEmpty()
                ? showOther : e.getValue().types.stream().anyMatch(enabled)).map(Map.Entry::getKey).toList();
    }
    List<CustomDeviceStorage.DefinitionFile> files(String path) {
        if (packageFolders.containsKey(path)) return packageFolders.get(path);
        Folder folder = folders.get(path);
        if (folder == null || folder.usableNames.isEmpty()) return List.of();
        // Keep one selected folder in memory; repeated filters do not reparse its definitions.
        if (!path.equals(loadedPath)) {
            loadedFiles = CustomDeviceStorage.loadDefinitionFiles(path).stream()
                    .filter(file -> folder.usableNames.contains(file.fileName()) && usable(file.definition())).toList();
            loadedPath = path;
        }
        return loadedFiles;
    }
    List<Summary> summaries(String path) {
        Folder folder = folders.get(path);
        return folder == null ? List.of() : folder.summaries;
    }
    static Component summaryLabel(Summary summary, String text) {
        return Component.empty().append(tag(summary.type)).append(text);
    }
    private static boolean usable(CustomDeviceDefinition definition) {
        return CustomDeviceResourceGuard.isLoadableDefinition(definition);
    }
    Component label(String path) {
        MutableComponent label = Component.empty();
        Folder folder = folders.get(path);
        if (folder != null) for (String type : folder.types) label.append(tag(type));
        // A valid folder's colored type prefix already distinguishes the original asset root.
        String display = path;
        if (folder != null && !folder.types.isEmpty() && path.contains(":")) display = path.substring(path.indexOf(':') + 1);
        return label.append(Component.literal(display.isEmpty() ? "/" : display));
    }
    static Component fileLabel(CustomDeviceStorage.DefinitionFile file) {
        return definitionLabel(file.definition(), file.fileName());
    }
    static Component definitionLabel(CustomDeviceDefinition definition, String label) {
        return Component.empty().append(tag(definition.deviceType)).append(label);
    }
    private static Component tag(String type) {
        int color = switch (type) {
            case "weapon" -> 0xFF5555;
            case "thruster" -> 0x5599FF;
            case "turret" -> 0x55FF55;
            default -> 0xFFFFFF;
        };
        return Component.translatable("screen.vsie.custom_definition_folder.tag." + type).withStyle(style -> style.withColor(color));
    }
    static FormattedCharSequence clipped(Font font, Component text, int width) {
        return Language.getInstance().getVisualOrder(font.substrByWidth(text, width));
    }
}
