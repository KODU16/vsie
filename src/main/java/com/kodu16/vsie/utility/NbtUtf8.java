package com.kodu16.vsie.utility;

import java.nio.charset.StandardCharsets;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/** Stores long text without NBT strings' modified UTF-8 size limit. */
public final class NbtUtf8 {
    private NbtUtf8() { }

    public static ByteArrayTag encode(String text) {
        return new ByteArrayTag(text.getBytes(StandardCharsets.UTF_8));
    }

    public static String decode(Tag value) {
        if (value instanceof ByteArrayTag bytes) {
            return new String(bytes.getAsByteArray(), StandardCharsets.UTF_8);
        }
        // Existing item, block and blueprint snapshots used string tags.
        return value instanceof StringTag text ? text.getAsString() : "";
    }

    public static void put(CompoundTag tag, String key, String text) {
        tag.put(key, encode(text));
    }

    public static String get(CompoundTag tag, String key) {
        return decode(tag.get(key));
    }
}
