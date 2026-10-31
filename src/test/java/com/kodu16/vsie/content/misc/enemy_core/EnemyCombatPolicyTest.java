package com.kodu16.vsie.content.misc.enemy_core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Target-independent combat entry and skill decisions must not be starved by base aiming or weapon cooldowns. */
class EnemyCombatPolicyTest {
    @Test void aValidTargetWithLinkedWeaponsCanBeAimedAtWithoutAReadyRound() {
        assertTrue(EnemyCombatPolicy.canAim(true, false, false, false));
    }

    @Test void skillDecisionsDoNotRequireAReadyWeaponOrCompletionOfBaseAiming() {
        assertTrue(EnemyCombatPolicy.canTrySkill(true, false, false));
    }

    @Test void anExistingSkillOrAnActiveVolleyCannotOverlapAnotherSkill() {
        assertFalse(EnemyCombatPolicy.canTrySkill(true, true, false));
        assertFalse(EnemyCombatPolicy.canTrySkill(true, false, true));
        assertFalse(EnemyCombatPolicy.canTrySkill(false, false, false));
    }

    @Test void rearManeuversSuppressShootingUntilTheyReachTheAttackPosition() {
        assertFalse(EnemyCombatPolicy.canAim(true, false, true, true));
        assertTrue(EnemyCombatPolicy.canAim(true, false, true, false));
    }
}
