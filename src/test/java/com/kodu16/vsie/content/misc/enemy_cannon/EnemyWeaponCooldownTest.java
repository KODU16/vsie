package com.kodu16.vsie.content.misc.enemy_cannon;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Replays N's archived 90337 deadline when it spawned into tick 17080. */
class EnemyWeaponCooldownTest {
    @Test void importedDeadlinesCannotBlockWeaponsLongerThanOneActualCooldown() {
        long normalized = EnemyWeaponCooldown.deadline(90337, 17080, 200);
        assertTrue(normalized <= 17280);
        assertEquals(normalized, EnemyWeaponCooldown.deadline(normalized, 17081, 200));
    }
    @Test void validRemainingCooldownAndAlreadyReadyWeaponsArePreserved() {
        assertEquals(17120, EnemyWeaponCooldown.deadline(17120, 17080, 200));
        assertEquals(17000, EnemyWeaponCooldown.deadline(17000, 17080, 200));
        assertEquals(0, EnemyWeaponCooldown.deadline(0, 17080, 200));
    }
}
