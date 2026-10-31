package com.kodu16.vsie.content.misc.enemy_core;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** Immutable per-enemy settings retain finite numeric values without gameplay-specific upper caps. */
public record EnemyAiSettings(double energyCapacity, double energyPerTick, Map<EnemySkill, Skill> skills, double aggressionPercent) {
    public static final double MAX_ENERGY = Double.MAX_VALUE;
    public static final double MAX_REGEN = Double.MAX_VALUE;
    public static final double MIN_SKILL_COST = 0.1D;
    public static final EnemyAiSettings DEFAULT = new EnemyAiSettings(100, 0.1, Map.of());

    public EnemyAiSettings(double capacity, double regen, Map<EnemySkill, Skill> skills) {
        // Old saves and callers receive a neutral balance between offense and maneuvering.
        this(capacity, regen, skills, 50);
    }

    public EnemyAiSettings {
        aggressionPercent = bounded(aggressionPercent, 0, Double.MAX_VALUE, 50);
        energyCapacity = bounded(energyCapacity, 0, MAX_ENERGY, 100);
        energyPerTick = bounded(energyPerTick, 0, MAX_REGEN, 0.1);
        var copy = new EnumMap<EnemySkill, Skill>(EnemySkill.class);
        // Missing skills stay disabled; old two-field configurations infer activation from their probability.
        for (var skill : EnemySkill.values()) {
            Skill entry = skills == null ? null : skills.get(skill);
            copy.put(skill, entry == null ? new Skill(0, skill.defaultCost()) : entry);
        }
        skills = Collections.unmodifiableMap(copy);
    }

    public Skill skill(EnemySkill skill) { return skills.get(skill); }

    public record Skill(double frequencyPercent, double energyCost, boolean enabled) {
        // Preserve old callers and migrate their zero-probability opt-out behavior.
        public Skill(double frequencyPercent, double energyCost) {
            this(frequencyPercent, energyCost, Double.isFinite(frequencyPercent) && frequencyPercent > 0);
        }

        public Skill {
            frequencyPercent = bounded(frequencyPercent, 0, Double.MAX_VALUE, 0);
            energyCost = bounded(energyCost, MIN_SKILL_COST, MAX_ENERGY, 40);
        }
    }

    private static double bounded(double value, double min, double max, double fallback) {
        return Double.isFinite(value) ? Math.max(min, Math.min(max, value)) : fallback;
    }
}
