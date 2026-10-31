package com.kodu16.vsie.content.controlseat.client.HUD;

/** Pixel geometry keeps overlaid coupling badges outside the green button labels and throttle percentage. */
public final class CouplingHudLayout {
    public static final int MIN_BUTTON_WIDTH=44, BADGE_SIZE=10, LABEL_INSET=12;
    private CouplingHudLayout() {}
    // Even widths let the integer-centered square share the green rectangle's exact left edge.
    public static int buttonWidth(int scaledTextWidth) { return (Math.max(MIN_BUTTON_WIDTH,scaledTextWidth+16)+1)&~1; }
    public static int labelLeft(int center,int width,int scaledTextWidth) {
        return center-width/2+LABEL_INSET+(width-LABEL_INSET-scaledTextWidth)/2;
    }
    public static int badgeX(int center,int width) { return center-width/2+BADGE_SIZE/2; }
    public static int throttleBadgeX(int textRight,int textWidth) { return textRight-textWidth-4-BADGE_SIZE/2; }
}
