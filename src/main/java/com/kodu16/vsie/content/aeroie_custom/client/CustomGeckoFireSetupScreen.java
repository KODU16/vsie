package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.*;
import com.kodu16.vsie.foundation.client.CrispScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Import-time firing options apply one selected FX to all automatically recognized native firepoints. */
final class CustomGeckoFireSetupScreen extends CrispScreen {
    private final Screen parent;
    private final CustomDeviceDefinition definition;
    private final java.util.function.Consumer<CustomDeviceDefinition> configured;
    private EditBox clip;
    private String pointFx = "";
    private Component status = Component.empty();
    private int left, top, panelHeight;
    CustomGeckoFireSetupScreen(Screen parent, CustomDeviceDefinition definition,
            java.util.function.Consumer<CustomDeviceDefinition> configured) {
        super(Component.translatable("screen.vsie.custom_gecko.fire_setup"));
        this.parent = parent; this.definition = definition; this.configured = configured;
    }
    @Override protected void init() {
        left = (width - 380) / 2; panelHeight = Math.min(270, height - 20); top = (height - panelHeight) / 2;
        String retainedClip = clip == null ? definition.fireAnimationName : clip.getValue();
        clip = addRenderableWidget(new CustomEditorEditBox(font, left + 100, top + 76, 268, 20, Component.empty()));
        clip.setMaxLength(128); clip.setValue(retainedClip);
        addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable("screen.vsie.custom_gecko.animation_file", definition.fireAnimation), b -> {
            definition.fireAnimationName = clip.getValue();
            minecraft.setScreen(new CustomTurretAnimationSelectScreen(definition.deviceType, path -> {
                definition.fireAnimation = path;
                definition.fireAnimationName = path.isBlank() ? "" : CustomTurretAnimationResources.defaultAnimationName(definition.deviceType, path);
                clip = null; minecraft.setScreen(this);
            }, () -> minecraft.setScreen(this)));
        }).bounds(left + 12, top + 42, 356, 24).build());
        var fxButton = addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable("screen.vsie.custom_gecko.fire_fx", pointFx), b -> {
            minecraft.setScreen(new CustomFxSelectScreen(fx -> { pointFx = fx; minecraft.setScreen(this); }, () -> minecraft.setScreen(this)));
        }).bounds(left + 12, top + 110, 356, 24).build());
        fxButton.active = definition.firepointCount > 0;
        addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable("screen.vsie.custom_gecko.configure"), b -> apply())
                .bounds(left + 12, top + panelHeight - 32, 224, 22).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(left + 248, top + panelHeight - 32, 120, 22).build());
    }
    private void apply() {
        try {
            definition.fireAnimationName = clip.getValue().trim();
            definition.normalizeAndValidate();
            if (!definition.fireAnimation.isBlank()) {
                CustomTurretAnimationResources.validate(definition.deviceType, definition.fireAnimation);
                if (!CustomTurretAnimationResources.animationNames(definition.deviceType, definition.fireAnimation).contains(definition.fireAnimationName))
                    throw new IllegalArgumentException("Unknown animation: " + definition.fireAnimationName);
            }
            // Existing individual FX are retained unless the player explicitly chooses a batch override.
            if (!pointFx.isBlank()) for (var bone : definition.bones) {
                if (CustomDeviceDefinition.isFirepointBoneGroup(bone.id)) bone.pointFx.fx = pointFx;
            }
            definition.normalizeAndValidate();
            configured.accept(definition);
        } catch (Exception error) { status = Component.literal(error.getMessage() == null ? "Invalid animation" : error.getMessage()); }
    }
    @Override public void render(GuiGraphics g, int mx, int my, float tick) {
        renderBackground(g, mx, my, tick);
        CustomEditorTheme.panel(g, left, top, 380, panelHeight);
        g.drawString(font, title, left + 12, top + 14, 0xFF87CEFA, false);
        g.drawString(font, Component.translatable("screen.vsie.custom_turret_editor.fire_animation_name"), left + 12, top + 82, 0xFFE4FAF7, false);
        g.enableScissor(left + 10, top + 140, left + 370, top + panelHeight - 40);
        g.drawWordWrap(font, Component.translatable("screen.vsie.custom_gecko.recognized_points", definition.firepointCount), left + 12, top + 146, 356, 0xFFAAC3C1);
        g.drawWordWrap(font, status, left + 12, top + 180, 356, 0xFFFFCC88);
        g.disableScissor();
        for (var widget : renderables) widget.render(g, mx, my, tick);
    }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
