package com.kodu16.vsie.content.worldobj;

import net.minecraft.nbt.CompoundTag;
import java.util.UUID;

/** Flat independent mesh bone: deliberately no parent field or semantic bone-group field. */
public record WorldObjBone(UUID id, UUID asset, String name, WorldObjTransform transform, float[] bounds) {
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag(); tag.putUUID("Id", id); tag.putUUID("Asset", asset); tag.putString("Name", name);
        float[] values = transform.values();
        for (int i = 0; i < 12; i++) tag.putFloat("T" + i, values[i]);
        for (int i = 0; i < 6; i++) tag.putFloat("B" + i, bounds[i]);
        return tag;
    }
    public static WorldObjBone load(CompoundTag tag) {
        if (!tag.hasUUID("Id") || !tag.hasUUID("Asset")) throw new IllegalArgumentException("Missing bone identity");
        float[] t = new float[12], b = new float[6];
        for (int i = 0; i < 12; i++) t[i] = tag.getFloat("T" + i);
        for (int i = 0; i < 6; i++) {
            b[i] = tag.getFloat("B" + i);
            if (!Float.isFinite(b[i]) || Math.abs(b[i]) > 128) throw new IllegalArgumentException("Invalid bounds");
        }
        String name = tag.getString("Name");
        if (name.length() > 64) throw new IllegalArgumentException("Bone name too long");
        return new WorldObjBone(tag.getUUID("Id"), tag.getUUID("Asset"), name, WorldObjTransform.from(t), b);
    }
    public WorldObjBone transformed(WorldObjTransform value) { return new WorldObjBone(id, asset, name, value, bounds); }
}
