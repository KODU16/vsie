package com.kodu16.vsie.content.misc.enemy_cannon;

/** Match the CBC tracer texture and keep the Photon ribbon short across charge speeds. */
public final class EnemyCannonTrailPolicy {
    public static final String FX_PATH = "enemy_cannon_tracer";
    public static final int CORE_COLOR = 0xFFFFFFB5;
    public static final int OUTER_COLOR = 0xFFFFE000;
    public static final double TARGET_LENGTH = 24;
    private EnemyCannonTrailPolicy() { }

    public static float lifetimeSeconds(double blocksPerTick) {
        // AraTrail needs multiple simulation samples before old points expire, including at 800+ blocks/second.
        if (!Double.isFinite(blocksPerTick) || blocksPerTick <= 0) return 0.15F;
        return (float) Math.clamp(TARGET_LENGTH / (blocksPerTick * 20), 0.15, 0.20);
    }
}
