package com.kodu16.vsie.content.misc.enemy_core;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import java.util.function.Predicate;
import static org.junit.jupiter.api.Assertions.*;

/** A launch exclusion cannot suppress target ships or leak into another weapon's shots, and expires explicitly. */
class EnemyProjectileLaunchPolicyTest {
    private final UUID source = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private final UUID target = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private final UUID other = UUID.fromString("00000000-0000-0000-0000-000000000003");

    @Test void launchRayIgnoresItsSourceButStillHitsTargetAndOtherShips() {
        Predicate<UUID> filter = EnemyProjectileLaunchPolicy.ignoredShips(source, 1, id -> id, null);
        assertTrue(filter.test(source));
        assertFalse(filter.test(target));
        assertFalse(filter.test(other));
        Predicate<UUID> secondShot = EnemyProjectileLaunchPolicy.ignoredShips(target, 1, id -> id, null);
        assertTrue(secondShot.test(target));
        assertFalse(secondShot.test(source));
    }

    @Test void existingExclusionsRemainAfterTheLaunchProtectionExpires() {
        var early = EnemyProjectileLaunchPolicy.ignoredShips(source, 19, (UUID id) -> id, other::equals);
        var late = EnemyProjectileLaunchPolicy.ignoredShips(source, 20, (UUID id) -> id, other::equals);
        assertTrue(early.test(source));
        assertTrue(early.test(other));
        assertFalse(late.test(source));
        assertFalse(late.test(target));
        assertTrue(late.test(other));
    }

    @Test void ordinaryProjectilesWithoutALaunchSourceKeepTheirOriginalCollisionRules() {
        var filter = EnemyProjectileLaunchPolicy.ignoredShips(null, 0, (UUID id) -> id, other::equals);
        assertFalse(filter.test(source));
        assertFalse(filter.test(target));
        assertTrue(filter.test(other));
    }
}
