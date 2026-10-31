package com.kodu16.vsie.content.aeroie_custom.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** Metalworks field with the same text inset and input behaviour as a vanilla bordered field. */
public final class CustomEditorEditBox extends EditBox {
    private boolean skinInset;
    public CustomEditorEditBox(Font font, int x, int y, int width, int height, Component label) {
        super(font, x, y, width, height, label);
    }

    @Override public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float tick) {
        // Retain the vanilla inset without painting its monochrome border over the texture.
        CustomEditorTheme.field(graphics, getX(), getY(), getWidth(), getHeight(), isFocused());
        boolean bordered = isBordered();
        skinInset = bordered;
        setBordered(false);
        graphics.pose().pushPose();
        graphics.enableScissor(getX() + (bordered ? 4 : 0), getY(),
                getX() + getWidth() - (bordered ? 4 : 0), getY() + getHeight());
        try {
            if (bordered) graphics.pose().translate(4, (getHeight() - 8) / 2.0F, 0);
            super.renderWidget(graphics, mouseX, mouseY, tick);
        } finally {
            graphics.disableScissor();
            graphics.pose().popPose();
            setBordered(bordered);
            skinInset = false;
        }
    }

    // Preserve vanilla horizontal scrolling while temporarily suppressing its border renderer.
    @Override public int getInnerWidth() { return super.getInnerWidth() - (skinInset ? 8 : 0); }
}
