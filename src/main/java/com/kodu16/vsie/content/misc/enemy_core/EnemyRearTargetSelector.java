package com.kodu16.vsie.content.misc.enemy_core;

import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;

/** Prefer seated occupants and retain the random choice until it leaves the preferred pool. */
public final class EnemyRearTargetSelector {
    private EnemyRearTargetSelector() { }

    public static <T> @Nullable T choose(List<T> occupants, Predicate<T> seated, @Nullable T previous, RandomGenerator random) {
        List<T> pilots = occupants.stream().filter(seated).toList();
        List<T> pool = pilots.isEmpty() ? occupants : pilots;
        // Retention prevents a different random player's camera from becoming the reference each tick.
        if (previous != null && pool.contains(previous)) return previous;
        return pool.isEmpty() ? null : pool.get(random.nextInt(pool.size()));
    }
}
