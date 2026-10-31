package com.kodu16.vsie.content.aeroie_custom;

import java.nio.ByteBuffer;
import java.util.*;

/** Portable PNG bytes and ingredient rows travel with the definition, never an absolute client path. */
public final class CustomCraftingSpec {
    public static final int MAX_ICON_BYTES = 65_536, MAX_ICON_EDGE = 512, MAX_ROWS = 32;
    public String iconPng = "";
    public String iconName = "";
    public List<Ingredient> ingredients = new ArrayList<>();

    public record Ingredient(String item, int count) { }

    public void normalizeAndValidate() {
        iconPng = iconPng == null ? "" : iconPng.trim();
        iconName = iconName == null ? "" : iconName.trim();
        if (iconName.length() > 128) throw new IllegalArgumentException("Icon filename is too long");
        if (!iconPng.isEmpty()) validatePng(iconPng);
        if (ingredients == null) ingredients = new ArrayList<>();
        if (ingredients.size() > MAX_ROWS) throw new IllegalArgumentException("At most 32 ingredient rows are allowed");
        var normalized = new ArrayList<Ingredient>();
        for (Ingredient row : ingredients) {
            if (row == null || row.item() == null) throw new IllegalArgumentException("Missing ingredient item ID");
            String id = row.item().trim();
            if (!id.matches("[a-z0-9_.-]+:[a-z0-9/._-]+") || row.count() < 1 || row.count() > 2304)
                throw new IllegalArgumentException("Invalid ingredient: " + id + " (count must be 1..2304)");
            normalized.add(new Ingredient(id, row.count()));
        }
        // Old definitions and an empty editor both retain a usable survival recipe.
        if (normalized.isEmpty()) normalized.add(new Ingredient("minecraft:iron_ingot", 1));
        ingredients = normalized;
    }

    public static byte[] validatePng(String encoded) {
        if (encoded.length() > ((MAX_ICON_BYTES + 2) / 3) * 4)
            throw new IllegalArgumentException("PNG must be at most 64 KiB");
        byte[] bytes;
        try { bytes = Base64.getDecoder().decode(encoded); }
        catch (IllegalArgumentException e) { throw new IllegalArgumentException("Invalid PNG data", e); }
        if (bytes.length < 33 || bytes.length > MAX_ICON_BYTES) throw new IllegalArgumentException("Invalid PNG size");
        ByteBuffer data = ByteBuffer.wrap(bytes);
        if (data.getLong(0) != 0x89504E470D0A1A0AL || data.getInt(8) != 13 || data.getInt(12) != 0x49484452)
            throw new IllegalArgumentException("Icon must be a PNG image");
        int width = data.getInt(16), height = data.getInt(20);
        if (width < 1 || height < 1 || width > MAX_ICON_EDGE || height > MAX_ICON_EDGE)
            throw new IllegalArgumentException("PNG dimensions must be within 512 x 512");
        return bytes;
    }
}
