package com.kodu16.vsie.content.worldobj;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Immutable meshes live only in the save's shared data/aeroie_world_obj.dat; no source backup is retained. */
public final class WorldObjSavedData extends SavedData {
    private static final Factory<WorldObjSavedData> FACTORY = new Factory<>(WorldObjSavedData::new, WorldObjSavedData::load, null);
    private final Map<UUID, Entry> entries = new HashMap<>();

    public record Entry(byte[] bundle) { }

    public static WorldObjSavedData get(ServerLevel level) {
        // One save-wide store keeps references valid if Sable moves a ship between dimensions.
        return level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, "aeroie_world_obj");
    }

    public Entry entry(UUID id) { return entries.get(id); }
    public void put(UUID id, Entry entry) { entries.put(id, entry); setDirty(); }
    public void remove(UUID id) { entries.remove(id); setDirty(); }

    private static WorldObjSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        WorldObjSavedData data = new WorldObjSavedData();
        for (Tag value : tag.getList("Assets", Tag.TAG_COMPOUND)) {
            CompoundTag asset = (CompoundTag) value;
            if (!asset.hasUUID("Id")) continue;
            byte[] bundle = asset.getByteArray("Bundle");
            if (bundle.length == 0 || bundle.length > WorldObjAsset.MAX_BYTES) continue;
            data.entries.put(asset.getUUID("Id"), new Entry(bundle));
            // Rewrite legacy entries without the removed restoration metadata on the next save.
            if (asset.contains("Original") || asset.contains("Width")) data.setDirty();
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag assets = new ListTag();
        entries.forEach((id, entry) -> {
            CompoundTag asset = new CompoundTag();
            asset.putUUID("Id", id);
            asset.putByteArray("Bundle", entry.bundle);
            assets.add(asset);
        });
        tag.put("Assets", assets);
        return tag;
    }
}
