package com.kodu16.vsie.content.misc.enemy_core;

import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Skill probability, affordability and energy conservation without a game or physics world. */
class EnemySkillRuntimeTest {
    private static EnemyAiSettings settings(double cap, double regen, double frequency, double cost) {
        return new EnemyAiSettings(cap, regen, Map.of(EnemySkill.BACKSTAB, new EnemyAiSettings.Skill(frequency, cost)), 100);
    }

    @Test void aggressionEndpointsSelectOnlyTheirOwnSkillCategory() {
        // Full chances isolate category selection from each skill's independent probability roll.
        var skills = new java.util.EnumMap<EnemySkill, EnemyAiSettings.Skill>(EnemySkill.class);
        for (var skill : EnemySkill.values()) skills.put(skill, new EnemyAiSettings.Skill(100, 1, true));
        for (int aggression : new int[] {0, 100}) {
            var config = new EnemyAiSettings(10000, 0, skills, aggression);
            var runtime = new EnemySkillRuntime(10000);
            var random = new Random(42);
            for (int attempt = 0; attempt < 100; attempt++) {
                var selected = runtime.tryStart(config, skill -> true, random);
                assertNotNull(selected);
                assertEquals(aggression == 100, selected.category() == EnemySkill.Category.ATTACK);
                assertEquals(aggression == 100, runtime.prefersOrdinaryAttack());
                runtime.finish();
                for (int tick = 0; tick < 20; tick++) runtime.tick(config);
            }
        }
    }

    @Test void ordinaryAttackPreferenceTracksConfiguredAggressionWhenSkillsAreDisabled() {
        // Empty skill lists still use the same category decision to choose ordinary attacks or orbit.
        var config = new EnemyAiSettings(100, 0, Map.of(), 25);
        var runtime = new EnemySkillRuntime(100);
        var random = new Random(20261017L);
        int offensive = 0;
        for (int attempt = 0; attempt < 10000; attempt++) {
            assertNull(runtime.tryStart(config, skill -> true, random));
            if (runtime.prefersOrdinaryAttack()) offensive++;
            for (int tick = 0; tick < 20; tick++) runtime.tick(config);
        }
        assertEquals(0.25, offensive / 10000.0, 0.015);
    }

    @Test void disabledSkillRetainsItsChanceButNeverActivatesOrSpendsEnergy() {
        var config = new EnemyAiSettings(100, 0, Map.of(EnemySkill.BACKSTAB,
                new EnemyAiSettings.Skill(100, 40, false)));
        var runtime = new EnemySkillRuntime(100);
        assertNull(runtime.tryStart(config, skill -> true, new Random(1)));
        assertEquals(100, config.skill(EnemySkill.BACKSTAB).frequencyPercent());
        assertEquals(100, runtime.energy());
    }

    @Test void bothNewSkillsChargeOnceExpireAndAllowOrdinaryBehaviorToResume() {
        for (var skill : new EnemySkill[] {EnemySkill.EVASIVE_STRAFE, EnemySkill.EMERGENCY_BRAKE}) {
            var config = new EnemyAiSettings(100, 0, Map.of(skill,
                    new EnemyAiSettings.Skill(100, skill.defaultCost(), true)), 0);
            var runtime = new EnemySkillRuntime(100);
            assertEquals(skill, runtime.tryStart(config, candidate -> true, new Random(1)));
            assertEquals(100 - skill.defaultCost(), runtime.energy());
            for (int tick = 0; tick < skill.durationTicks(); tick++) runtime.tick(config);
            assertNull(runtime.active());
            assertEquals(100 - skill.defaultCost(), runtime.energy());
        }
    }

    @Test void insufficientEnergyNeverActivatesOrCharges() {
        var runtime = new EnemySkillRuntime(39.9);
        assertNull(runtime.tryStart(settings(100, 0, 100, 40), skill -> true, new Random(1)));
        assertEquals(39.9, runtime.energy());
    }

    @Test void activationChargesExactlyOnceAndCannotOverlap() {
        var config = settings(100, 0, 100, 40);
        var runtime = new EnemySkillRuntime(100);
        assertEquals(EnemySkill.BACKSTAB, runtime.tryStart(config, skill -> true, new Random(1)));
        for (int tick = 0; tick < 100; tick++) {
            runtime.tick(config);
            assertNull(runtime.tryStart(config, skill -> true, new Random(1)));
        }
        assertEquals(60, runtime.energy());
    }

    @Test void finiteEnergyWithoutRegenCannotProduceUnlimitedSkills() {
        var config = settings(100, 0, 100, 40);
        var runtime = new EnemySkillRuntime(100);
        int starts = 0;
        for (int tick = 0; tick < 1000; tick++) {
            runtime.tick(config);
            if (runtime.tryStart(config, skill -> true, new Random(tick)) != null) {
                starts++;
                runtime.finish();
            }
        }
        assertEquals(2, starts);
        assertEquals(20, runtime.energy());
    }

    @Test void refillingEnergyDoesNotTurnOneSecondDecisionsIntoEveryTickActivations() {
        var config = settings(100, 1, 100, 1);
        var runtime = new EnemySkillRuntime(0);
        assertNull(runtime.tryStart(config, skill -> true, new Random(1)));
        for (int tick = 1; tick < 20; tick++) {
            runtime.tick(config);
            assertNull(runtime.tryStart(config, skill -> true, new Random(1)));
        }
        runtime.tick(config);
        assertEquals(EnemySkill.BACKSTAB, runtime.tryStart(config, skill -> true, new Random(1)));
        assertEquals(19, runtime.energy());
    }

    @Test void regenerationIsPerTickAndCappedIncludingDuringExecution() {
        var config = settings(100, 0.5, 100, 40);
        var runtime = new EnemySkillRuntime(100);
        runtime.tryStart(config, skill -> true, new Random(1));
        for (int tick = 0; tick < 20; tick++) runtime.tick(config);
        assertEquals(70, runtime.energy());
        for (int tick = 0; tick < 200; tick++) runtime.tick(config);
        assertEquals(100, runtime.energy());
    }

    @Test void zeroChanceAndMissingEligibilityDisableTheSkill() {
        var runtime = new EnemySkillRuntime(100);
        assertNull(runtime.tryStart(settings(100, 0, 0, 40), skill -> true, new Random(1)));
        for (int tick = 0; tick < 20; tick++) runtime.tick(settings(100, 0, 0, 40));
        assertNull(runtime.tryStart(settings(100, 0, 100, 40), skill -> false, new Random(1)));
        assertEquals(100, runtime.energy());
    }

    @Test void chancesAreProbabilitiesRatherThanRelativeWeights() {
        var config = settings(1000000, 0, 25, 1);
        var runtime = new EnemySkillRuntime(1000000);
        var random = new Random(20261016L);
        int starts = 0;
        for (int attempt = 0; attempt < 10000; attempt++) {
            if (runtime.tryStart(config, skill -> true, random) != null) { starts++; runtime.finish(); }
            for (int tick = 0; tick < 20; tick++) runtime.tick(config);
        }
        assertEquals(0.25, starts / 10000.0, 0.015);
    }

    @Test void cancellationAndSettingsEditsDoNotRefundOrRefillEnergy() {
        var runtime = new EnemySkillRuntime(100);
        runtime.tryStart(settings(100, 0, 100, 40), skill -> true, new Random(1));
        runtime.finish();
        runtime.reconfigure(settings(1000, 0, 100, 40));
        assertEquals(60, runtime.energy());
        assertNull(runtime.tryStart(settings(1000, 0, 100, 40), skill -> true, new Random(1)));
        runtime.reconfigure(settings(10, 0, 100, 40));
        assertEquals(10, runtime.energy());
    }

    @Test void saveRestorePreservesSpentEnergyAndAbortsAnInFlightSkill() {
        var config = settings(100, 0, 100, 40);
        var original = new EnemySkillRuntime(100);
        original.tryStart(config, skill -> true, new Random(1));
        var loaded = new EnemySkillRuntime(100);
        loaded.restoreEnergy(original.energy(), config);
        assertEquals(60, loaded.energy());
        assertNull(loaded.active());
        loaded.restoreEnergy(Double.NaN, config);
        assertEquals(0, loaded.energy());
    }

    @Test void lateArrivalStillAllowsTheFullThreeSecondExecutionWithoutChargingAgain() {
        var config = settings(100, 0, 100, 40);
        var runtime = new EnemySkillRuntime(100);
        runtime.tryStart(config, skill -> true, new Random(1));
        for (int tick = 0; tick < 390; tick++) runtime.tick(config);
        runtime.allowExecutionTicks(EnemyRearAttackWindow.DURATION_TICKS);
        for (int tick = 0; tick < 59; tick++) runtime.tick(config);
        assertEquals(EnemySkill.BACKSTAB, runtime.active());
        runtime.tick(config);
        assertNull(runtime.active());
        assertEquals(60, runtime.energy());
    }

    @Test void timedOutBackstabCannotImmediatelyPreemptTheFallbackAttack() {
        // Replay a 100% skill chance: timeout must yield to one ordinary pass instead of charging again.
        var config = settings(100, 1, 100, 40);
        var runtime = new EnemySkillRuntime(100);
        runtime.tryStart(config, skill -> true, new Random(1));
        for (int tick = 0; tick < EnemySkill.BACKSTAB.durationTicks(); tick++) runtime.tick(config);
        for (int tick = 0; tick < 80; tick++) {
            assertNull(runtime.tryStart(config, skill -> true, new Random(1)), "Fallback attack was preempted");
            runtime.tick(config);
        }
        assertEquals(100, runtime.energy(), "Timeout must not repeatedly charge the same stalled maneuver");
        runtime.completeOrdinaryAttack();
        assertEquals(EnemySkill.BACKSTAB, runtime.tryStart(config, skill -> true, new Random(1)));
        assertEquals(60, runtime.energy());
    }

    @Test void anUnavailableFallbackAttackCannotDisableSkillsIndefinitely() {
        // A blocked retreat or a very long weapon cooldown must not retain the ordinary-pass lock forever.
        var config = settings(100, 1, 100, 40);
        var runtime = new EnemySkillRuntime(100);
        runtime.tryStart(config, skill -> true, new Random(1));
        for (int tick = 0; tick < EnemySkill.BACKSTAB.durationTicks(); tick++) runtime.tick(config);
        for (int tick = 0; tick < 200; tick++) runtime.tick(config);
        assertFalse(runtime.requiresOrdinaryAttack(), "Fallback lock did not expire while the base pass was unavailable");
        assertEquals(EnemySkill.BACKSTAB, runtime.tryStart(config, skill -> true, new Random(1)));
    }

    @Test void aTimedOutSkillDoesNotHoldTheAiForever() {
        var config = settings(100, 0, 100, 40);
        var runtime = new EnemySkillRuntime(100);
        runtime.tryStart(config, skill -> true, new Random(1));
        for (int tick = 0; tick < EnemySkill.BACKSTAB.durationTicks(); tick++) runtime.tick(config);
        assertNull(runtime.active());
        assertEquals(60, runtime.energy());
    }
}
