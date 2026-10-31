package com.kodu16.vsie.integration.blueprint;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** Portable normal-device packages remain save-owned even if their materialized cache is removed. */
public final class BlueprintCustomSavedData extends SavedData {
    private static final Factory<BlueprintCustomSavedData> FACTORY = new Factory<>(BlueprintCustomSavedData::new, BlueprintCustomSavedData::load, null);
    private final Map<String, byte[]> packages = new HashMap<>();
    public static BlueprintCustomSavedData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, "aeroie_blueprint_custom");
    }
    public byte[] get(String hash) { return packages.get(hash); }
    public void put(String hash, byte[] bytes) { packages.put(hash, bytes); setDirty(); }
    private static BlueprintCustomSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new BlueprintCustomSavedData();
        for (Tag value : tag.getList("Packages", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value; String hash = entry.getString("Hash");
            byte[] bytes = entry.getByteArray("Bundle");
            if (hash.matches("[a-f0-9]{64}") && bytes.length > 0 && bytes.length <= BlueprintAssetBundle.MAX_BYTES
                    && BlueprintAssetBundle.hash(bytes).equals(hash)) data.packages.put(hash, bytes);
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        packages.forEach((hash, bytes) -> { CompoundTag entry = new CompoundTag(); entry.putString("Hash", hash); entry.putByteArray("Bundle", bytes); list.add(entry); });
        tag.put("Packages", list); return tag;
    }
}
