package com.kodu16.vsie.foundation.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Code-rendered screens own their background order; the base renders widgets without blur or extra dimming. */
public abstract class CrispScreen extends Screen {
    protected CrispScreen(Component title) {
        super(title);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Subclasses own background/panel order; vanilla Screen.render would cover completed content again.
        for (var renderable : renderables) renderable.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Function: retain a readable world overlay without invoking Screen.processBlurEffect on the main target.
        renderTransparentBackground(graphics);
    }
}
