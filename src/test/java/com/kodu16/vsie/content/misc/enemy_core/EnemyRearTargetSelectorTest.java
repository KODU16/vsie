package com.kodu16.vsie.content.misc.enemy_core;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Random;
import java.util.HashSet;
import static org.junit.jupiter.api.Assertions.*;

/** Occupant priority and stable random choices must agree during approach and live firing checks. */
class EnemyRearTargetSelectorTest {
    @Test void seatedOccupantsOverrideAnUnseatedPreviousChoice() {
        assertEquals("pilot", EnemyRearTargetSelector.choose(List.of("passenger", "pilot"),
                "pilot"::equals, "passenger", new Random(1)));
    }

    @Test void anyUnseatedOccupantCanBeSelectedWhenNoPilotExists() {
        var choices = new HashSet<String>();
        var random = new Random(1);
        for (int i = 0; i < 100; i++)
            choices.add(EnemyRearTargetSelector.choose(List.of("a", "b"), value -> false, null, random));
        assertEquals(java.util.Set.of("a", "b"), choices);
    }

    @Test void anEligiblePreviousChoiceRemainsStable() {
        assertEquals("b", EnemyRearTargetSelector.choose(List.of("a", "b"), value -> true, "b", new Random(1)));
        assertEquals("b", EnemyRearTargetSelector.choose(List.of("a", "b"), value -> false, "b", new Random(1)));
    }

    @Test void aDepartedOccupantIsReplacedAndAnEmptyShipHasNoPlayerReference() {
        assertEquals("b", EnemyRearTargetSelector.choose(List.of("b"), value -> false, "a", new Random(1)));
        assertNull(EnemyRearTargetSelector.choose(List.<String>of(), value -> false, "a", new Random(1)));
    }
}
