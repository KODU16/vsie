package com.kodu16.vsie.content.fluid;

import com.kodu16.vsie.vsie;
import java.util.concurrent.ConcurrentHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.model.DynamicFluidContainerModel;
import com.kodu16.vsie.registries.vsieFluids;

/** Sample baked item/block sprites once per ingredient per resource reload, never once per frame. */
@SuppressWarnings("removal")
@EventBusSubscriber(modid = vsie.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class IceCreamFlavorColors {
    // Chunk meshes can request colors concurrently; keep the resource-reload cache safe for workers.
    private static final Map<ResourceLocation, Integer> COLORS = new ConcurrentHashMap<>();
    private record SpriteTint(TextureAtlasSprite sprite, int tint) {}

    private IceCreamFlavorColors() {}

    @SubscribeEvent public static void modelsReloaded(ModelEvent.BakingCompleted event) { COLORS.clear(); }

    @SubscribeEvent public static void registerBucketColors(RegisterColorHandlersEvent.Item event) {
        event.register(new DynamicFluidContainerModel.Colors(),
                vsieFluids.ICE_CREAM_BASE.get().getBucket(), vsieFluids.ICE_CREAM.get().getBucket());
    }

    public static int get(ResourceLocation ingredient) { return COLORS.computeIfAbsent(ingredient, IceCreamFlavorColors::sample); }

    private static int sample(ResourceLocation ingredient) {
        var item = BuiltInRegistries.ITEM.getOptional(ingredient);
        if (item.isEmpty()) return 0xFFFFFFFF;
        var minecraft = Minecraft.getInstance();
        var stack = item.get().getDefaultInstance();
        var model = minecraft.getItemRenderer().getModel(stack, null, null, 0);
        Map<SpriteTint, Boolean> sprites = new LinkedHashMap<>();
        // Include all faces: a block's top, sides and bottom can use different textures and biome/item tints.
        for (int face = -1; face < Direction.values().length; face++) {
            for (var quad : model.getQuads(null, face < 0 ? null : Direction.values()[face], RandomSource.create(42))) {
                int tint = quad.isTinted() ? minecraft.getItemColors().getColor(stack, quad.getTintIndex()) : 0xFFFFFFFF;
                sprites.put(new SpriteTint(quad.getSprite(), tint), Boolean.TRUE);
            }
        }
        if (sprites.isEmpty()) sprites.put(new SpriteTint(model.getParticleIcon(), 0xFFFFFFFF), Boolean.TRUE);
        double red = 0, green = 0, blue = 0, total = 0;
        for (var entry : sprites.keySet()) {
            var sprite = entry.sprite();
            int width = sprite.contents().width(), height = sprite.contents().height();
            int stepX = Math.max(1, (width + 31) / 32), stepY = Math.max(1, (height + 31) / 32);
            double area = (double)stepX * stepY / (width * height);
            for (int y = 0; y < height; y += stepY) for (int x = 0; x < width; x += stepX) {
                int rgba = sprite.getPixelRGBA(0, x, y);
                int alpha = rgba >>> 24;
                if (alpha < 32) continue;
                double r = (rgba & 255) * ((entry.tint() >> 16) & 255) / 255.0;
                double g = ((rgba >> 8) & 255) * ((entry.tint() >> 8) & 255) / 255.0;
                double b = ((rgba >> 16) & 255) * (entry.tint() & 255) / 255.0;
                // Colored pixels carry more weight than neutral outlines without inventing a random color.
                double saturation = (Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b))) / 255.0;
                double weight = area * alpha * (0.25 + saturation);
                red += r * weight; green += g * weight; blue += b * weight; total += weight;
            }
        }
        return total == 0 ? 0xFFFFFFFF : 0xFF000000 | ((int)(red / total) << 16)
                | ((int)(green / total) << 8) | (int)(blue / total);
    }
}
