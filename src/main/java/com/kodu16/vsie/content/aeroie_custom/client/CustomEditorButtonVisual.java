package com.kodu16.vsie.content.aeroie_custom.client;

/** Physical button states, independent of action importance, selection and keyboard focus. */
public enum CustomEditorButtonVisual {
    IDLE(0, 0, 0xFF565B61),
    HOVER(1, 1, 0xFF565B61),
    PRESSED(2, 3, 0xFF538CA5),
    DISABLED(3, 0, 0xFF42474D);

    public final int textureIndex;
    public final int travel;
    public final int color;

    CustomEditorButtonVisual(int textureIndex, int travel, int color) {
        this.textureIndex = textureIndex;
        this.travel = travel;
        this.color = color;
    }

    public static CustomEditorButtonVisual resolve(boolean enabled, boolean hovered, boolean down) {
        return !enabled ? DISABLED : hovered && down ? PRESSED : hovered ? HOVER : IDLE;
    }

    /** Map the original bevel onto a thinner three-pixel edge without losing the source sprite's press travel. */
    public float surfaceTop() { return (3 + travel) * 3.0F / 6.0F; }

    public float surfaceBottom(int height) { return height - 3 + (1 + travel) * 3.0F / 8.0F; }

    /** Centre inside the enlarged face, leaving room above and below the font rather than the extrusion. */
    public int labelY(int y, int height, int fontHeight) {
        return y + Math.round((surfaceTop() + surfaceBottom(height) - fontHeight) / 2.0F);
    }
}
