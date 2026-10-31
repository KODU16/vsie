package com.kodu16.vsie.content.misc.enemy_core;

/** Combat availability depends on valid target context, not whether its identity is a player or a ship. */
public final class EnemyCombatPolicy {
    private EnemyCombatPolicy() { }

    public static boolean canAim(boolean hasLinkedWeapons, boolean activeBurst, boolean activeSkill, boolean maneuvering) {
        // Cooldowns govern individual shots; they must not force a hostile target back into permanent orbit.
        return (hasLinkedWeapons || activeBurst || activeSkill) && !maneuvering;
    }

    public static boolean canTrySkill(boolean hasTargetView, boolean activeSkill, boolean volleyInProgress) {
        // A base aiming phase or cooling weapon may not starve the independent, rate-limited skill decision.
        return hasTargetView && !activeSkill && !volleyInProgress;
    }
}
