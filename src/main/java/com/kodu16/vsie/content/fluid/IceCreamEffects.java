package com.kodu16.vsie.content.fluid;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.saveddata.SavedData;

/** Freeze each ingredient's first roll in world data, surviving reloads and changes to installed effect mods. */
public final class IceCreamEffects extends SavedData {
    private static final Factory<IceCreamEffects> FACTORY = new Factory<>(IceCreamEffects::new, IceCreamEffects::load);
    private final Map<ResourceLocation, List<Effect>> profiles = new HashMap<>();
    private record Effect(ResourceLocation id, int duration, int amplifier) {}

    public static void apply(ResourceLocation ingredient, LivingEntity consumer) {
        if (!(consumer.level() instanceof ServerLevel level)) return;
        var data = level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, "aeroie_ice_cream_effects");
        var profile = data.profiles.get(ingredient);
        if (profile == null) {
            profile = roll(ingredient);
            data.profiles.put(ingredient, profile);
            data.setDirty();
        }
        for (Effect effect : profile) {
            // Removed mods leave their saved selection intact; their effects resume if the mod is restored.
            BuiltInRegistries.MOB_EFFECT.getHolder(effect.id()).ifPresent(holder -> {
                if (holder.value().isInstantenous())
                    holder.value().applyInstantenousEffect(consumer, consumer, consumer, effect.amplifier(), 1.0D);
                else consumer.addEffect(new MobEffectInstance(holder, effect.duration(), effect.amplifier()));
            });
        }
    }

    private static List<Effect> roll(ResourceLocation ingredient) {
        var item = BuiltInRegistries.ITEM.getOptional(ingredient);
        var food = item.map(value -> value.getDefaultInstance().getFoodProperties(null)).orElse(null);
        boolean safe = food != null && food.nutrition() >= 0 && food.saturation() >= 0;
        var available = new ArrayList<>(BuiltInRegistries.MOB_EFFECT.keySet().stream()
                .filter(id -> !safe || BuiltInRegistries.MOB_EFFECT.get(id).getCategory() != MobEffectCategory.HARMFUL)
                .sorted(Comparator.comparing(ResourceLocation::toString)).toList());
        // FNV-1a over the registry ID avoids process-local hash seeds and world-specific randomness.
        long seed = 0xcbf29ce484222325L;
        for (byte value : ingredient.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
            seed ^= value & 255;
            seed *= 0x100000001b3L;
        }
        Random random = new Random(seed);
        int count = available.isEmpty() ? 0 : 1 + random.nextInt(Math.min(6, available.size()));
        var result = new ArrayList<Effect>(count);
        for (int i = 0; i < count; i++) {
            ResourceLocation effect = available.remove(random.nextInt(available.size()));
            result.add(new Effect(effect, (10 + random.nextInt(291)) * 20, random.nextInt(5)));
        }
        return List.copyOf(result);
    }

    private static IceCreamEffects load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new IceCreamEffects();
        CompoundTag flavors = tag.getCompound("flavors");
        for (String key : flavors.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(key);
            if (id == null) continue;
            ListTag entries = flavors.getList(key, Tag.TAG_COMPOUND);
            var effects = new ArrayList<Effect>();
            for (int i = 0; i < entries.size(); i++) {
                CompoundTag entry = entries.getCompound(i);
                ResourceLocation effect = ResourceLocation.tryParse(entry.getString("id"));
                if (effect != null) effects.add(new Effect(effect, entry.getInt("duration"), entry.getInt("amplifier")));
            }
            data.profiles.put(id, List.copyOf(effects));
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag flavors = new CompoundTag();
        profiles.forEach((id, effects) -> {
            ListTag entries = new ListTag();
            for (Effect effect : effects) {
                CompoundTag entry = new CompoundTag();
                entry.putString("id", effect.id().toString());
                entry.putInt("duration", effect.duration());
                entry.putInt("amplifier", effect.amplifier());
                entries.add(entry);
            }
            flavors.put(id.toString(), entries);
        });
        tag.put("flavors", flavors);
        return tag;
    }
}
