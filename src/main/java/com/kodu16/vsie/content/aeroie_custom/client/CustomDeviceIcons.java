package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.utility.NbtUtf8;

import com.kodu16.vsie.content.aeroie_custom.*;
import com.kodu16.vsie.utility.ItemStackNbt;
import com.kodu16.vsie.vsie;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import java.io.*;
import java.util.*;

/** Bounded, lazy icon cache; embedded PNGs also work after transfer to another player's inventory. */
public final class CustomDeviceIcons {
    public record Icon(ResourceLocation texture, int width, int height) { }
    private static final Map<String, Icon> CACHE = new LinkedHashMap<>(16, .75F, true);
    private CustomDeviceIcons() { }
    public static Icon icon(CustomDeviceDefinition definition) { return icon(definition.deviceType, definition.crafting.iconPng); }
    public static Icon icon(ItemStack stack) {
        var tag = ItemStackNbt.get(stack);
        return icon(tag == null ? "turret" : tag.getString("DeviceType"), tag == null ? "" : NbtUtf8.get(tag, "IconPng"));
    }
    public static Icon icon(String type, String encoded) {
        String safeType = CustomDeviceDefinition.DEVICE_TYPES.contains(type) ? type : "turret";
        Icon fallback = new Icon(ResourceLocation.fromNamespaceAndPath(vsie.ID, "textures/item/custom_" + safeType + ".png"), 16, 16);
        if (encoded == null || encoded.isBlank()) return fallback;
        Icon cached = CACHE.get(encoded); if (cached != null) return cached;
        try {
            var image = NativeImage.read(new ByteArrayInputStream(CustomCraftingSpec.validatePng(encoded)));
            int w = image.getWidth(), h = image.getHeight();
            var location = Minecraft.getInstance().getTextureManager().register("vsie_custom_component_icon", new DynamicTexture(image));
            cached = new Icon(location, w, h); CACHE.put(encoded, cached);
            if (CACHE.size() > 128) {
                var iterator = CACHE.entrySet().iterator(); var oldest = iterator.next();
                Minecraft.getInstance().getTextureManager().release(oldest.getValue().texture()); iterator.remove();
            }
            return cached;
        } catch (IOException | IllegalArgumentException exception) { return fallback; }
    }
    public static void draw(GuiGraphics graphics, CustomDeviceDefinition definition, int x, int y, int size) {
        Icon icon = icon(definition);
        int w = Math.max(1, size * icon.width() / Math.max(icon.width(), icon.height()));
        int h = Math.max(1, size * icon.height() / Math.max(icon.width(), icon.height()));
        // Immediate texture drawing must follow queued panel fills and preserve PNG transparency.
        graphics.flush(); RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
        try { graphics.blit(icon.texture(), x + (size-w)/2, y + (size-h)/2, 0, 0, w, h, w, h); }
        finally { RenderSystem.disableBlend(); }
    }
    public static void clear() {
        CACHE.values().forEach(icon -> Minecraft.getInstance().getTextureManager().release(icon.texture())); CACHE.clear();
    }
}
