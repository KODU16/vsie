package com.kodu16.vsie.content.aeroie_custom.crafting;

import com.kodu16.vsie.utility.NbtUtf8;

import com.kodu16.vsie.content.aeroie_custom.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** Only server files and operator-published snapshots define recipes; clients cannot choose their own costs. */
public final class CustomCraftingCatalog extends SavedData {
    public static final int MAX_ENTRIES = 256;
    private static final Factory<CustomCraftingCatalog> FACTORY = new Factory<>(CustomCraftingCatalog::new, CustomCraftingCatalog::load, null);
    private final Map<String, String> published = new LinkedHashMap<>();

    public static CustomCraftingCatalog get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, "aeroie_custom_crafting");
    }
    public static String key(CustomDeviceDefinition definition) {
        String key = definition.deviceType + ":" + definition.id;
        // An original and its published counterpart can share the same authored identifier.
        return definition.isLibraryPart() ? key + "/" + definition.libraryNamespace + "/" + definition.componentId : key;
    }
    public static void validateItems(CustomDeviceDefinition definition) {
        for (var row : definition.crafting.ingredients) {
            var id = ResourceLocation.tryParse(row.item());
            if (id == null || !BuiltInRegistries.ITEM.containsKey(id) || BuiltInRegistries.ITEM.get(id) == Items.AIR)
                throw new IllegalArgumentException("Unknown ingredient item: " + row.item());
        }
    }
    public void publish(CustomDeviceDefinition definition) {
        String json = definition.toJson();
        if (definition.isLibraryPart() || definition.usesLibraryAssets())
            throw new IllegalArgumentException("Published AeroIE parts are read-only");
        validateItems(definition);
        if (!published.containsKey(key(definition)) && published.size() >= MAX_ENTRIES)
            throw new IllegalArgumentException("Custom crafting catalog is full");
        published.put(key(definition), json); setDirty();
    }
    public List<CustomDeviceDefinition> entries() {
        var entries = new TreeMap<String, CustomDeviceDefinition>();
        // Existing server-side libraries remain available without requiring an editor resave.
        for (var definition : CustomDeviceStorage.loadAllDefinitions()) accept(entries, definition);
        for (var definition : CustomDeviceStorage.loadLibraryDefinitions()) accept(entries, definition);
        for (String json : published.values()) {
            try { accept(entries, CustomDeviceDefinition.fromJson(json)); }
            catch (IllegalArgumentException ignored) { }
        }
        return entries.values().stream().limit(MAX_ENTRIES).map(CustomDeviceDefinition::copy).toList();
    }
    private static void accept(Map<String, CustomDeviceDefinition> entries, CustomDeviceDefinition definition) {
        try {
            validateItems(definition);
            if (CustomDeviceResourceGuard.isLoadableDefinition(definition)) entries.put(key(definition), definition);
        } catch (IllegalArgumentException ignored) { }
    }
    private static CustomCraftingCatalog load(CompoundTag tag, HolderLookup.Provider registries) {
        var catalog = new CustomCraftingCatalog();
        // A list is homogeneous, so select the new byte-array format or the legacy string format.
        ListTag definitions = tag.getList("Definitions", Tag.TAG_BYTE_ARRAY);
        if (definitions.isEmpty()) definitions = tag.getList("Definitions", Tag.TAG_STRING);
        for (Tag value : definitions) {
            if (catalog.published.size() >= MAX_ENTRIES) break;
            try {
                var definition = CustomDeviceDefinition.fromJson(NbtUtf8.decode(value));
                if (!definition.isLibraryPart() && !definition.usesLibraryAssets())
                    catalog.published.put(key(definition), definition.toJson());
            } catch (IllegalArgumentException ignored) { }
        }
        return catalog;
    }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag(); published.values().forEach(json -> list.add(NbtUtf8.encode(json)));
        tag.put("Definitions", list); return tag;
    }
}
