package com.kodu16.vsie.content.misc.enemy_thruster;

import com.kodu16.vsie.network.misc.EnemyThrusterSettingsC2SPacket;
import com.kodu16.vsie.registries.ModNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;

/** Edits the live flame length and the world wake's retention time. */
public class EnemyThrusterScreen extends AbstractContainerScreen<EnemyThrusterContainerMenu> {
    private EditBox lengthInput;
    private EditBox retentionInput;
    private boolean invalid;
    public EnemyThrusterScreen(EnemyThrusterContainerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 260;
        imageHeight = 140;
    }
    @Override protected void init() {
        super.init();
        lengthInput = addRenderableWidget(new EditBox(font, leftPos + 172, topPos + 32, 70, 18,
                Component.translatable("gui.vsie.enemy_thruster.length")));
        lengthInput.setMaxLength(Integer.MAX_VALUE);
        lengthInput.setValue(Double.toString(menu.getMaxTrailLength()));
        retentionInput = addRenderableWidget(new EditBox(font, leftPos + 172, topPos + 57, 70, 18,
                Component.translatable("gui.vsie.enemy_thruster.retention")));
        retentionInput.setValue(Double.toString(menu.getTrailRetentionSeconds()));
        addRenderableWidget(Button.builder(Component.translatable("gui.vsie.common.save"), b -> save())
                .bounds(leftPos + 45, topPos + 110, 70, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.vsie.common.cancel"), b -> minecraft.player.closeContainer())
                .bounds(leftPos + 145, topPos + 110, 70, 20).build());
    }
    private void save() {
        try {
            double length = Double.parseDouble(lengthInput.getValue());
            double retention = Double.parseDouble(retentionInput.getValue());
            if (!Double.isFinite(length) || length < 0 || length > EnemyThrusterBlockEntity.MAX_TRAIL_LENGTH)
                throw new NumberFormatException();
            if (!Double.isFinite(retention) || retention < 0) throw new NumberFormatException();
            ModNetworking.sendToServer(new EnemyThrusterSettingsC2SPacket(menu.getBlockPosition(), length, retention));
            minecraft.player.closeContainer();
        } catch (NumberFormatException ignored) { invalid = true; }
    }
    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFF333333);
        graphics.fill(leftPos + 2, topPos + 2, leftPos + imageWidth - 2, topPos + imageHeight - 2, 0xFFC6C6C6);
    }
    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, 10, 10, 0x303030, false);
        graphics.drawString(font, Component.translatable("gui.vsie.enemy_thruster.length"), 10, 37, 0x303030, false);
        graphics.drawString(font, Component.translatable("gui.vsie.enemy_thruster.retention"), 10, 62, 0x303030, false);
        graphics.drawString(font, Component.translatable(invalid ? "gui.vsie.enemy_thruster.invalid" : "gui.vsie.enemy_thruster.range"),
                10, 87, invalid ? 0xCC3333 : 0x555555, false);
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { save(); return true; }
        return super.keyPressed(key, scan, modifiers);
    }
}
