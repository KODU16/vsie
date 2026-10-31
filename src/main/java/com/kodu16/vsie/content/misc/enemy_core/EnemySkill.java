package com.kodu16.vsie.content.misc.enemy_core;

/** Stable skill IDs share one core item; new skills extend this catalog instead of adding items. */
public enum EnemySkill {
    BACKSTAB("backstab", 40.0D, 400, Category.ATTACK),
    EVASIVE_STRAFE("evasive_strafe", 25.0D, 60, Category.MANEUVER),
    EMERGENCY_BRAKE("emergency_brake", 15.0D, 60, Category.MANEUVER),
    // Append stable IDs so old per-skill saves keep their existing meaning.
    SUSTAINED_ATTACK("sustained_attack", 40.0D, 140, Category.ATTACK),
    FRONTAL_ATTACK("frontal_attack", 40.0D, 400, Category.ATTACK),
    // Escape commits until Spawner removes the ship; it has no execution timeout.
    ESCAPE("escape", 25.0D, 0, Category.MANEUVER),
    // Append the conditional attack so existing menu ordering and saved skill IDs remain stable.
    CLOSE_COUNTERATTACK("close_counterattack", 40.0D, 400, Category.ATTACK);

    private final String id;
    private final double defaultCost;
    private final int durationTicks;
    private final Category category;
    public enum Category { ATTACK, MANEUVER }

    EnemySkill(String id, double defaultCost, int durationTicks, Category category) {
        this.id = id;
        this.defaultCost = defaultCost;
        this.durationTicks = durationTicks;
        // Behavior classification is fixed by what the skill does, independent of per-enemy probability.
        this.category = category;
    }

    public boolean isFlankAttack() { return this == BACKSTAB || this == FRONTAL_ATTACK; }
    public Category category() { return category; }
    public String categoryTranslationKey() { return "gui.vsie.enemy_core.category." + category.name().toLowerCase(java.util.Locale.ROOT); }

    public String id() { return id; }
    public String translationKey() { return "gui.vsie.enemy_core.skill." + id; }
    public double defaultCost() { return defaultCost; }
    public int durationTicks() { return durationTicks; }
}
