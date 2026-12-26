package com.kodu16.vsie.content.aeroie_custom.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

/** Shared Metalworks skin; native-size corners and tiled edges preserve every texture pixel. */
public final class CustomEditorTheme {
    private static final ResourceLocation FRAME = texture("frame");
    private static final ResourceLocation FIELD = texture("field");
    private static final ResourceLocation[] BUTTONS = {
            texture("button_idle"), texture("button_hover"), texture("button_pressed"), texture("button_disabled")};

    private CustomEditorTheme() {}

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath("vsie", "textures/gui/custom_editor/metalworks/" + name + ".png");
    }

    /** Flush lower-window glyphs before clearing their depth, never the other way around. */
    public static void beginLayer(GuiGraphics graphics, int z) {
        graphics.flush();
        RenderSystem.depthMask(true);
        RenderSystem.clear(256, Minecraft.ON_OSX);
        RenderSystem.disableDepthTest();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, z);
    }

    public static void endLayer(GuiGraphics graphics) {
        graphics.flush();
        graphics.pose().popPose();
        RenderSystem.disableDepthTest();
    }

    public static void panel(GuiGraphics graphics, int x, int y, int width, int height) {
        // Opaque underlay also closes the sprite's transparent corner pixels over other windows.
        graphics.fill(x, y, x + width, y + height, 0xFF3A3D42);
        // Recolour the texture itself, preserving its surface shading instead of covering it with a fill.
        nineSlice(graphics, FRAME, x, y, width, height, 64, 0xFF3A3D42);
    }

    public static void strip(GuiGraphics graphics, int left, int top, int right, int bottom) {
        // Title/footer surfaces keep the original darker palette using the same textured material.
        nineSlice(graphics, FRAME, left, top, right - left, bottom - top, 64, 0xFF2E3238);
    }

    public static CustomEditorButtonVisual button(GuiGraphics graphics, int x, int y, int width, int height,
                                                   boolean ignoredEmphasis) {
        // Action importance/selection must never masquerade as a physical press.
        Minecraft client = Minecraft.getInstance();
        double mouseX = client.mouseHandler.xpos() * graphics.guiWidth() / client.getWindow().getScreenWidth();
        double mouseY = client.mouseHandler.ypos() * graphics.guiHeight() / client.getWindow().getScreenHeight();
        boolean hovered = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        CustomEditorButtonVisual visual = CustomEditorButtonVisual.resolve(true, hovered, pointerDown());
        button(graphics, x, y, width, height, visual);
        return visual;
    }

    /** Persistent panel toggles stay physically depressed until their associated window closes. */
    public static CustomEditorButtonVisual toggleButton(GuiGraphics graphics, int x, int y, int width, int height,
                                                        boolean selected) {
        if (!selected) return button(graphics, x, y, width, height, false);
        CustomEditorButtonVisual visual = CustomEditorButtonVisual.resolve(true, true, true);
        button(graphics, x, y, width, height, visual);
        return visual;
    }

    private static boolean pointerDown() {
        // Query the window: Minecraft's gameplay mouse-button latch is not updated inside screens.
        return GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().getWindow(),
                GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }

    private static void button(GuiGraphics graphics, int x, int y, int width, int height, CustomEditorButtonVisual visual) {
        // Button bevels retain their original pixel dimensions, just like window corners.
        texturedSurface(graphics, BUTTONS[visual.textureIndex], x, y, width, height,
                64, 32, 8, 8, visual.color, visual.color, 0xFF384763);
    }

    public static void buttonWithLabel(GuiGraphics graphics, Font font, Component label, int x, int y,
                                       int width, int height, boolean emphasis) {
        CustomEditorButtonVisual visual = button(graphics, x, y, width, height, emphasis);
        buttonLabel(graphics, font, label, x, y, width, height, visual, 0xFFE4FAF7);
    }

    /** Category selection persists in blue independently of transient pointer presses. */
    public static void categoryTab(GuiGraphics graphics, Font font, Component label, int x, int y,
                                   int width, int height, boolean selected) {
        var visual = selected ? CustomEditorButtonVisual.PRESSED : CustomEditorButtonVisual.IDLE;
        button(graphics, x, y, width, height, visual);
        buttonLabel(graphics, font, label, x, y, width, height, visual, 0xFFE4FAF7);
    }

    /** Manual action buttons use the same disabled skin and text as native widgets. */
    public static void enabledButton(GuiGraphics graphics, Font font, Component label, int x, int y,
                                     int width, int height, boolean enabled) {
        if (enabled) { buttonWithLabel(graphics, font, label, x, y, width, height, false); return; }
        var visual = CustomEditorButtonVisual.DISABLED;
        button(graphics, x, y, width, height, visual);
        buttonLabel(graphics, font, label, x, y, width, height, visual, 0xFF789B9D);
    }

    private static void buttonLabel(GuiGraphics graphics, Font font, Component label, int x, int y,
                                    int width, int height, CustomEditorButtonVisual visual, int color) {
        // Scroll long labels inside the moving face rather than centering on the entire extruded sprite.
        int labelY = visual.labelY(y, height, font.lineHeight);
        AbstractWidget.renderScrollingString(graphics, font, label, x + 4, labelY - 1,
                x + width - 4, labelY + font.lineHeight - 1, color);
    }

    public static void field(GuiGraphics graphics, int x, int y, int width, int height, boolean focused) {
        // The focused edge is the actual rounded texture silhouette, not a rectangular overlay.
        texturedSurface(graphics, FIELD, x, y, width, height, 96, 32, 8, 8,
                focused ? 0xFF314351 : 0xFF272A2F, focused ? 0xFF314351 : 0xFF272A2F, 0xFFC0D5ED);
    }

    public static void renderFieldText(GuiGraphics graphics, EditBox field, int mouseX, int mouseY, float tick) {
        // Unbordered fields otherwise place text at their top edge instead of inside the surrounding texture.
        graphics.pose().pushPose();
        try {
            if (!field.isBordered()) graphics.pose().translate(0,
                    (field.getHeight() - Minecraft.getInstance().font.lineHeight) / 2.0F, 0);
            field.render(graphics, mouseX, mouseY, tick);
        } finally {
            graphics.pose().popPose();
        }
    }

    /** Submit batched text before immediate texture blits to retain painter ordering. */
    private static void nineSlice(GuiGraphics graphics, ResourceLocation texture, int x, int y,
                                  int width, int height, int textureHeight, int color) {
        texturedSurface(graphics, texture, x, y, width, height, 64, textureHeight, 8, 8,
                color, color, 0xFF384763);
    }

    private static void texturedSurface(GuiGraphics graphics, ResourceLocation texture, int x, int y,
                                         int width, int height, int textureWidth, int textureHeight,
                                         int sourceTop, int sourceBottom, int centerColor, int edgeColor, int sourceColor) {
        if (width <= 0 || height <= 0) return;
        graphics.flush();
        // Preserve source-sized borders; unusually small widgets crop instead of scaling their corners.
        // Corner highlights extend beyond the four-pixel straight bevel; keep the full eight-pixel artwork out of tiles.
        int left = Math.min(8, width), right = Math.min(8, width - left);
        int top = Math.min(sourceTop, height), bottom = Math.min(sourceBottom, height - top);
        int[] dx = {x, x + left, x + width - right, x + width};
        int[] dy = {y, y + top, y + height - bottom, y + height};
        int[] u = {0, left, textureWidth - right, textureWidth};
        int[] v = {0, top, textureHeight - bottom, textureHeight};
        int lastTint = 0;
        try {
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 3; col++) {
                    int tint = row == 1 && col == 1 ? centerColor : edgeColor;
                    if (tint != lastTint) {
                        graphics.setColor((tint >> 16 & 255) / (float) (sourceColor >> 16 & 255),
                                (tint >> 8 & 255) / (float) (sourceColor >> 8 & 255),
                                (tint & 255) / (float) (sourceColor & 255), 1.0F);
                        lastTint = tint;
                    }
                    tileRegion(graphics, texture, dx[col], dy[row], dx[col + 1] - dx[col], dy[row + 1] - dy[row],
                            u[col], v[row], u[col + 1] - u[col], v[row + 1] - v[row], textureWidth, textureHeight);
                }
            }
        } finally {
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    /** Every blit maps one source texel to one GUI pixel; final tiles use cropped source rectangles. */
    private static void tileRegion(GuiGraphics graphics, ResourceLocation texture, int x, int y,
                                   int width, int height, int sourceX, int sourceY, int sourceWidth,
                                   int sourceHeight, int textureWidth, int textureHeight) {
        if (width <= 0 || height <= 0 || sourceWidth <= 0 || sourceHeight <= 0) return;
        for (int offsetY = 0; offsetY < height; offsetY += sourceHeight) {
            int tileHeight = Math.min(sourceHeight, height - offsetY);
            for (int offsetX = 0; offsetX < width; offsetX += sourceWidth) {
                int tileWidth = Math.min(sourceWidth, width - offsetX);
                graphics.blit(texture, x + offsetX, y + offsetY, tileWidth, tileHeight,
                        (float) sourceX, (float) sourceY, tileWidth, tileHeight, textureWidth, textureHeight);
            }
        }
    }

    /** Keep normal button narration/click handling while replacing only its rendering. */
    public static Button.Builder buttonBuilder(Component label, Button.OnPress action) {
        return new Button.Builder(label, action) {
            @Override public Button build() { return new SkinnedButton(this); }
        };
    }

    private static final class SkinnedButton extends Button {
        private SkinnedButton(Button.Builder builder) { super(builder); }

        @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float tick) {
            CustomEditorButtonVisual visual = CustomEditorButtonVisual.resolve(active, isHovered(), pointerDown());
            button(graphics, getX(), getY(), getWidth(), getHeight(), visual);
            buttonLabel(graphics, Minecraft.getInstance().font, getMessage(), getX(), getY(), getWidth(), getHeight(),
                    visual, active ? 0xFFE4FAF7 : 0xFF789B9D);
        }
    }
}
