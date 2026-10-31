package com.kodu16.vsie.content.misc.enemy_core;

import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/** The first second of flight ignores only the launching structure and preserves other raycast exclusions. */
public final class EnemyProjectileLaunchPolicy {
    public static final int PROTECTION_TICKS = 20;
    private EnemyProjectileLaunchPolicy() { }

    public static boolean protectedAge(int age) { return age >= 0 && age < PROTECTION_TICKS; }

    public static <T> Predicate<T> ignoredShips(UUID source, int age, Function<T, UUID> identity, Predicate<T> existing) {
        return candidate -> (existing != null && existing.test(candidate))
                || (source != null && protectedAge(age) && source.equals(identity.apply(candidate)));
    }
}
