package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomToolModes;
import com.kodu16.vsie.content.aeroie_custom.CustomTerminalPermissions;
import com.kodu16.vsie.foundation.client.CrispScreen;
import com.kodu16.vsie.network.aeroie_custom.SwitchCustomToolC2SPacket;
import com.kodu16.vsie.registries.ModNetworking;
import com.kodu16.vsie.registries.vsieKeyMappings;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import com.kodu16.vsie.content.controlseat.client.HUD.HudAntialiasing;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.GameRenderer;

/** A smooth five-sector wheel: hover or scroll, then release the bound key to confirm. */
public final class CustomToolWheelScreen extends CrispScreen {
    // Direction sectors cover everything outside the small center, rather than just the item icons.
    private static final int CENTER_DEAD_ZONE = 12;
    // Item positions are cached; curved edges use a narrow physical-pixel coverage fringe.
    private final InteractionHand hand;
    private final int slot, source;
    private final ItemStack[] icons = new ItemStack[CustomToolModes.COUNT];
    private int inner;
    private final int[] iconX = new int[CustomToolModes.COUNT], iconY = new int[CustomToolModes.COUNT];
    private int cx, cy, outer, selected = -1, scrollSelection;
    private boolean scrollMode, resolved;
    public CustomToolWheelScreen(InteractionHand hand, int slot, int source) {
        super(Component.translatable("screen.vsie.custom_tool_wheel.title"));
        this.hand = hand; this.slot = slot; this.source = source; scrollSelection = source;
        for (int i = 0; i < icons.length; i++) icons[i] = CustomToolModes.preview(i);
    }
    private static int sector(double x, double y) {
        double angle = Math.atan2(y, x) + Math.PI / 2 + Math.PI / CustomToolModes.COUNT;
        angle = (angle + Math.PI * 2) % (Math.PI * 2);
        return Math.floorMod((int)(angle / (Math.PI * 2 / CustomToolModes.COUNT)), CustomToolModes.COUNT);
    }
    @Override protected void init() {
        cx = width / 2; cy = height / 2;
        int radius = Math.max(36, Math.min(62, Math.min(width / 2 - 36, height / 2 - 51)));
        outer = radius + 17;
        inner = radius - 18;
        for (int i = 0; i < icons.length; i++) {
            double angle = -Math.PI / 2 + i * Math.PI * 2 / icons.length;
            iconX[i] = cx + (int)Math.round(radius * Math.cos(angle));
            iconY[i] = cy + (int)Math.round(radius * Math.sin(angle));
        }
    }
    private int choice(double x, double y) {
        if (scrollMode) return scrollSelection;
        double dx = x - cx, dy = y - cy, distance = dx*dx + dy*dy;
        return distance >= CENTER_DEAD_ZONE * CENTER_DEAD_ZONE ? sector(dx, dy) : -1;
    }
    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, 0x880F1820);
        selected = pointerChoice();
        drawWheel(g);
        for (int i = 0; i < icons.length; i++) {
            int x = iconX[i], y = iconY[i];
            // Icons sit directly on the curved sectors, without square slot borders.
            g.renderItem(icons[i], x - 8, y - 8);
        }
        g.renderItem(icons[source], cx - 8, cy - 8);
        g.drawCenteredString(font, title, cx, cy - outer - 23, 0xFFE7F7FF);
        Component label = selected >= 0 ? icons[selected].getHoverName() : icons[source].getHoverName();
        // Keep all modes visible, but mark operator-only sectors before the player confirms.
        if (selected >= 0 && !CustomTerminalPermissions.allowsMode(minecraft.player, selected))
            label = Component.translatable("message.vsie.custom_terminal.operator_required");
        g.drawCenteredString(font, label, cx, cy + outer + 10, 0xFF9BE5F1);
        g.drawCenteredString(font, Component.translatable("screen.vsie.custom_tool_wheel.controls",
                vsieKeyMappings.KEY_AUTHORING_WHEEL.getTranslatedKeyMessage()), cx, cy + outer + 25, 0xFFB4C4CC);
        super.render(g, mx, my, partial);
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        int target = pointerChoice();
        if (button == 1) { onClose(); return true; }
        if (button == 0 && target >= 0) {
            confirm(target); return true;
        }
        return true;
    }
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (dy != 0) {
            if (!scrollMode) scrollSelection = choice(x, y) >= 0 ? choice(x, y) : source;
            scrollMode = true;
            scrollSelection = Math.floorMod(scrollSelection - (int)Math.signum(dy), icons.length);
        }
        return true;
    }
    @Override public void mouseMoved(double x, double y) {
        if ((x-cx)*(x-cx) + (y-cy)*(y-cy) > CENTER_DEAD_ZONE * CENTER_DEAD_ZONE) scrollMode = false;
        super.mouseMoved(x, y);
    }
    @Override public boolean keyReleased(int key, int scan, int modifiers) {
        if (vsieKeyMappings.KEY_AUTHORING_WHEEL.matches(key, scan)) {
            // Highlighting and release-confirmation always use the same GUI-space pointer conversion.
            confirm(pointerChoice()); return true;
        }
        return super.keyReleased(key, scan, modifiers);
    }
    @Override public void tick() {
        // Never apply a menu selection after the held tool/slot changes or the player leaves the world.
        if (minecraft.player == null || minecraft.player.getInventory().selected != slot
                || CustomToolModes.index(minecraft.player.getItemInHand(hand)) != source) onClose();
    }
    private int pointerChoice() {
        double x = minecraft.mouseHandler.xpos() * width / minecraft.getWindow().getScreenWidth();
        double y = minecraft.mouseHandler.ypos() * height / minecraft.getWindow().getScreenHeight();
        return choice(x, y);
    }
    private void confirm(int target) {
        if (resolved) return;
        resolved = true;
        // Save-local modes stay selectable; restricted modes also have a server-side gate.
        if (target >= 0 && !CustomTerminalPermissions.allowsMode(minecraft.player, target)) {
            CustomTerminalPermissions.check(minecraft.player);
            onClose();
            return;
        }
        if (target >= 0 && target != source && minecraft.player != null
                && minecraft.player.getInventory().selected == slot
                && CustomToolModes.index(minecraft.player.getItemInHand(hand)) == source)
            ModNetworking.sendToServer(new SwitchCustomToolC2SPacket(hand, slot, source, target));
        onClose();
    }
    private void drawWheel(GuiGraphics g) {
        // A single geometry submission supplies smooth arcs; no supersampled framebuffer or textures.
        g.flush();
        // GUI Y points down: the arc helper's winding is reversed relative to the usual HUD view.
        // Flush re-enables depth testing, so explicitly use an unculled, depth-free overlay pass.
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        try {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            var buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            var matrix = g.pose().last().pose();
            float feather = (float)(1.25 / minecraft.getWindow().getGuiScale());
            double step = Math.PI * 2 / icons.length, gap = Math.toRadians(0.9);
            for (int mode = 0; mode < icons.length; mode++) {
                double from = -Math.PI / 2 + mode * step - step / 2 + gap;
                double to = from + step - 2 * gap;
                HudAntialiasing.arc(buffer, matrix, cx, cy, outer, outer-inner, from, to, feather,
                        mode == selected ? 0xF05B9EB4 : 0xE3263D4A);
                if (mode == source)
                    HudAntialiasing.arc(buffer, matrix, cx, cy, inner + 2, 1.5f, from, to, feather, 0xFF9BDFEA);
            }
            BufferUploader.drawWithShader(buffer.buildOrThrow());
        } finally {
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
        }
    }
    @Override public boolean isPauseScreen() { return false; }
}
