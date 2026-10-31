package com.kodu16.vsie.content.misc.enemy_core;

import java.util.ArrayList;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;

/** Server-owned energy, one-second probability decisions and non-overlapping skill execution. */
public final class EnemySkillRuntime {
    public static final int DECISION_INTERVAL_TICKS = 20;
    private double energy;
    private EnemySkill active;
    private int remainingTicks;
    private int decisionTicks;
    // Ordinary volleys may defer a roll, but never beyond ten seconds of idle skill time.
    public static final int MAX_DECISION_WAIT_TICKS = 200;
    private int idleDecisionTicks;
    private static final int MAX_FALLBACK_WAIT_TICKS = 200;
    private int ordinaryAttackPendingTicks;
    private boolean offensiveDecision;

    public EnemySkillRuntime(double initialEnergy) { energy = Math.max(0, initialEnergy); }
    public double energy() { return energy; }
    public EnemySkill active() { return active; }

    public void tick(EnemyAiSettings settings) {
        // Regen is in energy/tick, applies even during a skill, and never exceeds this enemy's capacity.
        energy = Math.min(settings.energyCapacity(), energy + settings.energyPerTick());
        if (decisionTicks > 0) decisionTicks--;
        // Running skills remain exclusive; the starvation deadline only advances while no skill is active.
        if (active != null) idleDecisionTicks = 0;
        else if (idleDecisionTicks < MAX_DECISION_WAIT_TICKS) idleDecisionTicks++;
        // A failed fallback may wait for a shot, but cannot disable skills indefinitely behind a long cooldown.
        if (ordinaryAttackPendingTicks > 0) ordinaryAttackPendingTicks--;
        // Escape must outlast the ordinary skill window and the target search radius.
        if (active != null && active != EnemySkill.ESCAPE && --remainingTicks <= 0) {
            // A failed rear approach must yield one ordinary pass, even at a configured 100% skill chance.
            boolean backstabTimedOut = active.isFlankAttack();
            finish();
            if (backstabTimedOut) ordinaryAttackPendingTicks = MAX_FALLBACK_WAIT_TICKS;
        }
    }

    public EnemySkill tryStart(EnemyAiSettings settings, Predicate<EnemySkill> eligible, RandomGenerator random) {
        if (active != null || decisionTicks > 0
                || ordinaryAttackPendingTicks > 0 && !isDecisionOverdue()) return null;
        decisionTicks = DECISION_INTERVAL_TICKS;
        idleDecisionTicks = 0;
        // One shared category roll drives both skill selection and the next ordinary-attack opportunity.
        offensiveDecision = settings.aggressionPercent() >= 100 || settings.aggressionPercent() > 0
                && random.nextDouble() * 100 < settings.aggressionPercent();
        var candidates = new ArrayList<EnemySkill>();
        for (var skill : EnemySkill.values()) {
            var config = settings.skill(skill);
            // Check affordability before drawing: an expensive unavailable skill cannot starve a cheaper one.
            if ((skill.category() == EnemySkill.Category.ATTACK) == offensiveDecision
                    && config.enabled() && eligible.test(skill) && config.frequencyPercent() > 0 && energy >= config.energyCost()
                    && random.nextDouble() * 100 < config.frequencyPercent()) candidates.add(skill);
        }
        if (candidates.isEmpty()) return null;
        active = candidates.get(random.nextInt(candidates.size()));
        energy -= settings.skill(active).energyCost();
        remainingTicks = active.durationTicks();
        return active;
    }

    /** A due roll may interrupt an ordinary volley, but cannot interrupt another skill. */
    public boolean isDecisionOverdue() { return active == null && idleDecisionTicks >= MAX_DECISION_WAIT_TICKS; }

    public boolean requiresOrdinaryAttack() { return ordinaryAttackPendingTicks > 0; }
    public boolean prefersOrdinaryAttack() { return offensiveDecision; }

    public void completeOrdinaryAttack() {
        // Re-enable probability decisions only after the fallback pass has finished its safe retreat.
        ordinaryAttackPendingTicks = 0;
    }

    public void allowExecutionTicks(int ticks) {
        // A maneuver arriving near its timeout still receives the full bounded execution window.
        if (active != null) remainingTicks = Math.max(remainingTicks, ticks);
    }

    /** Failed flanks yield to ordinary combat instead of immediately paying for the same failed route again. */
    public void cancelFailedFlankApproach() {
        finish();
        ordinaryAttackPendingTicks = MAX_FALLBACK_WAIT_TICKS;
    }

    public void finish() {
        // Cancel/timeout does not refund a spent activation or allow bypassing the decision interval.
        active = null;
        remainingTicks = 0;
    }

    public void restoreEnergy(double savedEnergy, EnemyAiSettings settings) {
        energy = Double.isFinite(savedEnergy) ? Math.max(0, Math.min(savedEnergy, settings.energyCapacity())) : 0;
        finish();
        ordinaryAttackPendingTicks = 0;
    }

    public void reconfigure(EnemyAiSettings settings) {
        // Editing settings must not refill the energy pool or reset the attempt rate limiter.
        energy = Math.min(energy, settings.energyCapacity());
        finish();
        ordinaryAttackPendingTicks = 0;
        offensiveDecision = false;
    }
}
