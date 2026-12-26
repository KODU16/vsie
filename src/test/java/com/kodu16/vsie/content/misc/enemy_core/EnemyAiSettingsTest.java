package com.kodu16.vsie.content.misc.enemy_core;

import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Per-enemy configuration must not share mutable skill data or allow invalid energy/probability values. */
class EnemyAiSettingsTest {
    @Test void aggressionHasANeutralMigrationDefaultAndPreservesFiniteValuesAboveOneHundred() {
        // Stored values may exceed 100; the skill runtime treats them as certain aggression.
        assertEquals(50, new EnemyAiSettings(100, 0, Map.of()).aggressionPercent());
        assertEquals(0, new EnemyAiSettings(100, 0, Map.of(), -1).aggressionPercent());
        assertEquals(101, new EnemyAiSettings(100, 0, Map.of(), 101).aggressionPercent());
        assertEquals(50, new EnemyAiSettings(100, 0, Map.of(), Double.NaN).aggressionPercent());
    }

    @Test void enemiesOwnImmutableCopiesOfTheirSkillConfiguration() {
        var source = new EnumMap<EnemySkill, EnemyAiSettings.Skill>(EnemySkill.class);
        source.put(EnemySkill.BACKSTAB, new EnemyAiSettings.Skill(20, 40));
        var first = new EnemyAiSettings(100, 0.1, source);
        source.put(EnemySkill.BACKSTAB, new EnemyAiSettings.Skill(100, 1));
        var second = new EnemyAiSettings(200, 0.5, source);
        assertEquals(20, first.skill(EnemySkill.BACKSTAB).frequencyPercent());
        assertEquals(100, second.skill(EnemySkill.BACKSTAB).frequencyPercent());
        assertThrows(UnsupportedOperationException.class,
                () -> first.skills().put(EnemySkill.BACKSTAB, new EnemyAiSettings.Skill(0, 40)));
    }

    @Test void invalidSaveOrNetworkNumbersCannotCreateNegativeCostsOrNonFiniteEnergy() {
        var config = new EnemyAiSettings(Double.NaN, Double.POSITIVE_INFINITY,
                Map.of(EnemySkill.BACKSTAB, new EnemyAiSettings.Skill(Double.NaN, -100)));
        assertEquals(100, config.energyCapacity());
        assertEquals(0.1, config.energyPerTick());
        assertEquals(0, config.skill(EnemySkill.BACKSTAB).frequencyPercent());
        assertEquals(EnemyAiSettings.MIN_SKILL_COST, config.skill(EnemySkill.BACKSTAB).energyCost());
        assertEquals(0, new EnemyAiSettings(-1, -1, Map.of()).energyCapacity());
        assertEquals(0, new EnemyAiSettings(-1, -1, Map.of()).energyPerTick());
    }
}
