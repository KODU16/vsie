package com.kodu16.vsie.content.misc.enemy_core;

/** Alignment starts one fixed firing deadline and a shorter, overlapping full-speed retreat. */
public final class EnemyCloseCounterattack {
    public static final int FIRE_TICKS = 100;
    public static final int RETREAT_TICKS = 60;
    private long startTick = -1;

    public static boolean canTrigger(double distance, double configuredOrbitRadius) {
        // Use the configured orbit distance, without inflating the trigger for nearby ship sizes.
        return distance >= 0 && configuredOrbitRadius > 0 && distance < configuredOrbitRadius * 0.5;
    }

    public boolean startWhenAligned(long gameTick, boolean aligned) {
        if (startTick >= 0 || !aligned) return false;
        startTick = gameTick;
        return true;
    }

    public boolean firing(long gameTick) {
        return startTick >= 0 && gameTick >= startTick && gameTick - startTick < FIRE_TICKS;
    }

    public boolean retreating(long gameTick) {
        return firing(gameTick) && gameTick - startTick < RETREAT_TICKS;
    }

    public boolean finished(long gameTick) {
        return startTick >= 0 && gameTick - startTick >= FIRE_TICKS;
    }
}
