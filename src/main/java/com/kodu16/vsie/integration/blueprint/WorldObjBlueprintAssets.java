package com.kodu16.vsie.integration.blueprint;

import com.kodu16.vsie.content.worldobj.*;
import net.minecraft.nbt.*;
import java.io.IOException;
import java.util.*;
import java.util.function.*;

/** Remaps one placed anchor while keeping its bone names, bounds and authored transforms untouched. */
public final class WorldObjBlueprintAssets {
    private WorldObjBlueprintAssets() { }
    public static void restore(CompoundTag tag, Function<UUID, byte[]> source, BiConsumer<UUID, byte[]> store) throws IOException {
        Map<UUID, byte[]> sources = new LinkedHashMap<>();
        UUID old = tag.getUUID("Asset"); sources.put(old, source.apply(old));
        ListTag bones = tag.getList("Bones", Tag.TAG_COMPOUND);
        if (bones.size() > 32) throw new IOException("World OBJ bone limit");
        for (Tag value : bones) {
            CompoundTag bone = (CompoundTag) value;
            UUID id = bone.getUUID("Asset"); sources.put(id, source.apply(id)); WorldObjBone.load(bone);
        }
        // Validate every referenced mesh before any saved-data mutation.
        Map<UUID, UUID> mapping = BlueprintAssetIdentities.allocate(sources);
        sources.forEach((id, bytes) -> store.accept(mapping.get(id), bytes));
        tag.putUUID("Asset", mapping.get(old));
        for (Tag value : bones) {
            CompoundTag bone = (CompoundTag) value;
            bone.putUUID("Asset", mapping.get(bone.getUUID("Asset"))); bone.putUUID("Id", UUID.randomUUID());
        }
    }
}
