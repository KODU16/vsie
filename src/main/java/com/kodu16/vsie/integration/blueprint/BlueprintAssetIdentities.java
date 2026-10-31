package com.kodu16.vsie.integration.blueprint;

import com.kodu16.vsie.content.worldobj.WorldObjAsset;
import java.io.IOException;
import java.util.*;

/** Validates every mesh before allocating copy-owned IDs, independently of Minecraft NBT. */
public final class BlueprintAssetIdentities {
    private BlueprintAssetIdentities() { }
    public static Map<UUID, UUID> allocate(Map<UUID, byte[]> sources) throws IOException {
        if (sources.isEmpty() || sources.size() > 33) throw new IOException("World OBJ asset limit");
        for (byte[] bytes : sources.values()) {
            if (bytes == null) throw new IOException("Missing blueprint OBJ");
            WorldObjAsset.decode(bytes);
        }
        Map<UUID, UUID> mapping = new LinkedHashMap<>();
        sources.keySet().forEach(id -> mapping.put(id, UUID.randomUUID()));
        return mapping;
    }
}
