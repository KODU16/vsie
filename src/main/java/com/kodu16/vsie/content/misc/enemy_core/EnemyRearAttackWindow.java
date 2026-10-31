package com.kodu16.vsie.content.misc.enemy_core;

/** A fixed attack window; losing aim pauses fire without resetting the rear/front deadline. */
public final class EnemyRearAttackWindow {
    public static final int DURATION_TICKS = 60;
    public enum State { WAITING, FIRING, PAUSED, FINISHED }
    private long startTick = -1;
    private boolean finished;
    private final int durationTicks;
    private final boolean endWhenLeavingSide;
    private final boolean waitForAlignment;

    public EnemyRearAttackWindow() { this(DURATION_TICKS, true, true); }
    public EnemyRearAttackWindow(int durationTicks, boolean endWhenLeavingSide, boolean waitForAlignment) {
        // Front attack keeps a fixed seven-second deadline after arriving and aligning; each shot rechecks aim.
        this.durationTicks = durationTicks;
        this.endWhenLeavingSide = endWhenLeavingSide;
        this.waitForAlignment = waitForAlignment;
    }
    public int durationTicks() { return durationTicks; }

    public State update(long gameTick, boolean behind, boolean aligned) {
        if (finished) return State.FINISHED;
        if (startTick < 0) {
            if (!behind || waitForAlignment && !aligned) return State.WAITING;
            startTick = gameTick;
        }
        if (endWhenLeavingSide && !behind || gameTick - startTick >= durationTicks) {
            finished = true;
            return State.FINISHED;
        }
        return aligned ? State.FIRING : State.PAUSED;
    }

    public boolean started() { return startTick >= 0; }
    public boolean contains(long gameTick) {
        return started() && !finished && gameTick >= startTick && gameTick - startTick < durationTicks;
    }
}
