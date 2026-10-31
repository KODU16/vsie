package com.kodu16.vsie.content.misc.enemy_core;

import java.util.EnumMap;
import net.minecraft.nbt.CompoundTag;

/** One named-field format for disk saves, menu opening data and C2S settings payloads. */
public final class EnemyAiData {
    private EnemyAiData() { }

    public static CompoundTag write(EnemyAiSettings settings) {
        var tag = new CompoundTag();
        tag.putDouble("EnergyCapacity", settings.energyCapacity());
        tag.putDouble("EnergyPerTick", settings.energyPerTick());
        // Use the existing named-field disk/menu/network format for the new bounded preference.
        tag.putDouble("AggressionPercent", settings.aggressionPercent());
        var skills = new CompoundTag();
        for (var skill : EnemySkill.values()) {
            var entry = new CompoundTag();
            entry.putDouble("FrequencyPercent", settings.skill(skill).frequencyPercent());
            entry.putDouble("EnergyCost", settings.skill(skill).energyCost());
            // Disabling preserves the configured probability and cost.
            entry.putBoolean("Enabled", settings.skill(skill).enabled());
            skills.put(skill.id(), entry);
        }
        tag.put("Skills", skills);
        return tag;
    }

    public static EnemyAiSettings read(CompoundTag tag) {
        if (tag == null) return EnemyAiSettings.DEFAULT;
        var entries = new EnumMap<EnemySkill, EnemyAiSettings.Skill>(EnemySkill.class);
        var skills = tag.getCompound("Skills");
        for (var skill : EnemySkill.values()) {
            var entry = skills.getCompound(skill.id());
            entries.put(skill, new EnemyAiSettings.Skill(entry.getDouble("FrequencyPercent"),
                    entry.contains("EnergyCost") ? entry.getDouble("EnergyCost") : skill.defaultCost(),
                    entry.contains("Enabled") ? entry.getBoolean("Enabled") : entry.getDouble("FrequencyPercent") > 0));
        }
        // Missing old-save fields default safely; settings constructors bound all network/NBT numeric values.
        return new EnemyAiSettings(tag.contains("EnergyCapacity") ? tag.getDouble("EnergyCapacity") : 100,
                tag.contains("EnergyPerTick") ? tag.getDouble("EnergyPerTick") : 0.1, entries,
                tag.contains("AggressionPercent") ? tag.getDouble("AggressionPercent") : 50);
    }
}
