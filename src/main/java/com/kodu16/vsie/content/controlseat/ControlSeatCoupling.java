package com.kodu16.vsie.content.controlseat;

/** Server-tick coupling rules. Mode preferences persist; physical key holds never do. */
public final class ControlSeatCoupling {
    public static final int THROTTLE=1, TORQUE=2, FORCE=4;
    public static final int RELEASE_TICKS=20;
    private int modes;
    private boolean positive,negative,forceHeld,torqueHeld;
    private long lastInput=Long.MIN_VALUE,lastTick=Long.MIN_VALUE;

    public int modes() { return modes; }
    public void setModes(int modes) { this.modes=modes&7; }
    public boolean enabled(int mode) { return (modes&mode)!=0; }
    public void toggle(int mode) { setModes(modes^mode); }

    public void input(boolean positive,boolean negative,boolean forceHeld,boolean torqueHeld,long tick) {
        this.positive=positive; this.negative=negative; this.forceHeld=forceHeld; this.torqueHeld=torqueHeld;
        lastInput=tick;
    }

    public void clearInput() {
        positive=negative=forceHeld=torqueHeld=false;
        lastInput=lastTick=Long.MIN_VALUE;
    }

    public int pressedThrottle() { return positive==negative ? 0 : positive ? 100 : -100; }

    public int tickThrottle(int current,long tick) {
        expireInput(tick);
        if (!enabled(THROTTLE) || tick==lastTick) return current;
        lastTick=tick;
        int pressed=pressedThrottle();
        if (pressed!=0) return pressed;
        // A full-scale release reaches exactly zero after twenty server ticks, independent of packet/render rate.
        return current>0 ? Math.max(0,current-100/RELEASE_TICKS) : Math.min(0,current+100/RELEASE_TICKS);
    }

    public boolean forceAssist(boolean normal,boolean suppressed) {
        return !suppressed && (enabled(FORCE) ? !forceHeld : normal);
    }
    public boolean torqueAssist(boolean normal) { return enabled(TORQUE) ? !torqueHeld : normal; }

    private void expireInput(long tick) {
        // Lost focus, disconnects and cross-dimension clocks must not leave an indefinitely held override.
        if (lastInput==Long.MIN_VALUE || tick<lastInput || tick-lastInput>10) {
            positive=negative=forceHeld=torqueHeld=false;
        }
    }
}
