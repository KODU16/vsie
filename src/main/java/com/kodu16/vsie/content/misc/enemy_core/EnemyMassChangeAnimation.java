package com.kodu16.vsie.content.misc.enemy_core;

/** Screen-space motion measured in text heights, independent of FPS, FOV and ship size. */
public final class EnemyMassChangeAnimation {
    public static final double RISE_SECONDS = 1.0;
    public static final double FADE_SECONDS = 0.35;
    private EnemyMassChangeAnimation() { }
    public record State(float riseHeights, float alpha, boolean finished) { }
    public static State sample(double seconds) {
        double elapsed = Math.max(0, seconds);
        float rise = (float) (1.5 * Math.min(1, elapsed / RISE_SECONDS));
        float alpha = (float) Math.max(0, 1 - Math.max(0, elapsed - RISE_SECONDS) / FADE_SECONDS);
        return new State(rise, alpha, elapsed >= RISE_SECONDS + FADE_SECONDS);
    }
}
