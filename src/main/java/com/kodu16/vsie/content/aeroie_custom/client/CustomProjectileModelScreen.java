package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.*;
import com.kodu16.vsie.foundation.client.CrispScreen;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Binds a visual snapshot without modifying the selected decoration or its original asset files. */
final class CustomProjectileModelScreen extends CrispScreen {
    private static final String KEY = "screen.vsie.custom_projectile_model.";
    private static final List<String> ROOTS = List.of("decoration", "turret", "weapon", "thruster", "components");
    private final Screen parent;
    private final Consumer<CustomProjectileModel> selected;
    private CustomProjectileModel working;
    private String resourceType;
    private final EditBox[] offset = new EditBox[3], rotation = new EditBox[3];
    private int left, top;
    private Component status = Component.empty();

    CustomProjectileModelScreen(Screen parent, String ownerType, CustomProjectileModel initial, Consumer<CustomProjectileModel> selected) {
        super(Component.translatable(KEY + "title"));
        this.parent = parent;
        this.selected = selected;
        this.working = CustomProjectileModel.fromTag(initial.toTag());
        this.resourceType = initial.enabled() ? initial.resourceType : ownerType;
    }

    @Override protected void init() {
        left = (width - 420) / 2; top = (height - 290) / 2;
        button("obj", 10, 36, 125, () -> {
            if (!readTransforms()) return;
            minecraft.setScreen(new CustomDeviceAssetPackageScreen(resourceType, asset -> {
                var definition = CustomDeviceDefinition.createNew("projectile_model", "decoration");
                definition.name = asset.name();
                definition.bones.get(0).model = asset.modelPath();
                definition.bones.get(0).texture = asset.texturePath();
                var model = CustomProjectileModel.fromDecoration(definition, "obj");
                model.resourceType = resourceType;
                bind(model);
            }, this));
        });
        button("decoration", 147, 36, 125, () -> {
            if (!readTransforms()) return;
            minecraft.setScreen(new DecorationPicker(this, definition -> bind(CustomProjectileModel.fromDecoration(definition, "decoration"))));
        });
        button("geckolib", 284, 36, 125, () -> {
            if (!readTransforms()) return;
            minecraft.setScreen(new CustomGeckoImportScreen(this,
                    definition -> bind(CustomProjectileModel.fromDecoration(definition, "geckolib"))));
        });
        addRenderableWidget(CustomEditorTheme.buttonBuilder(rootLabel(), b -> {
            resourceType = ROOTS.get((ROOTS.indexOf(resourceType) + 1) % ROOTS.size());
            b.setMessage(rootLabel());
        }).bounds(left + 10, top + 68, 399, 20).build());
        for (int axis = 0; axis < 3; axis++) {
            offset[axis] = field(145, axis, working.offset[axis]);
            rotation[axis] = field(177, axis, working.rotation[axis]);
        }
button("clear", 10, 252, 110, () -> { working = new CustomProjectileModel(); rebuildWidgets(); });
        button("apply", 184, 252, 110, () -> {
            if (!readTransforms()) return;
            try {
                working.normalizeAndValidate();
                if (working.enabled()) {
                    var missing = CustomDeviceResourceGuard.firstMissingObj(working.visualDefinition(true));
                    if (missing.isPresent()) throw new IllegalArgumentException("Missing model: " + missing.get());
                }
                selected.accept(working);
                minecraft.setScreen(parent);
            } catch (RuntimeException error) { status = Component.literal(error.getMessage()); }
        });
        button("cancel", 304, 252, 105, this::onClose);
    }

    private void bind(CustomProjectileModel model) {
        model.offset = working.offset.clone(); model.rotation = working.rotation.clone();
        working = model; status = Component.empty();
    }
    private void button(String name, int x, int y, int width, Runnable action) {
        addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable(KEY + name), b -> action.run())
                .bounds(left + x, top + y, width, 20).build());
    }
    private EditBox field(int y, int axis, float value) {
        var field = new CustomEditorEditBox(font, left + 142 + axis * 90, top + y, 80, 20, Component.empty());
        field.setMaxLength(24); field.setValue(Float.toString(value)); return addRenderableWidget(field);
    }
    private Component rootLabel() { return Component.translatable(KEY + "root", resourceType); }
    private boolean readTransforms() {
        try {
            float[] nextOffset = new float[3], nextRotation = new float[3];
            for (int axis = 0; axis < 3; axis++) {
                nextOffset[axis] = Float.parseFloat(offset[axis].getValue());
                nextRotation[axis] = Float.parseFloat(rotation[axis].getValue());
                if (!Float.isFinite(nextOffset[axis]) || !Float.isFinite(nextRotation[axis])) throw new NumberFormatException();
            }
            working.offset = nextOffset; working.rotation = nextRotation; return true;
        } catch (NumberFormatException error) { status = Component.translatable(KEY + "invalid_transform"); return false; }
    }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        renderBackground(graphics, mouseX, mouseY, partial);
        CustomEditorTheme.panel(graphics, left, top, 420, 284);
        graphics.drawString(font, title, left + 10, top + 12, 0xFF87CEFA);
        String label = working.enabled() ? working.source + ": " + working.name : Component.translatable(KEY + "default").getString();
        graphics.drawString(font, font.plainSubstrByWidth(label, 398), left + 10, top + 105, -1);
        graphics.drawString(font, Component.translatable(KEY + "offset"), left + 10, top + 151, -1);
        graphics.drawString(font, Component.translatable(KEY + "rotation"), left + 10, top + 183, -1);
        graphics.drawString(font, Component.translatable(KEY + "axes"), left + 142, top + 130, 0xFFAAC3C1);
        graphics.drawString(font, Component.translatable(KEY + "forward"), left + 10, top + 211, 0xFFAAC3C1);
        graphics.drawString(font, font.plainSubstrByWidth(status.getString(), 398), left + 10, top + 232, 0xFFFF7C7C);
        super.render(graphics, mouseX, mouseY, partial);
    }

    /** Lists every saved decoration, including multiple native definitions in the same directory. */
    private static final class DecorationPicker extends CrispScreen {
        private final Screen parent;
        private final Consumer<CustomDeviceDefinition> selected;
        private final List<CustomDeviceDefinition> choices;
        private int first;
        private int left, top, rows;
        DecorationPicker(Screen parent, Consumer<CustomDeviceDefinition> selected) {
            super(Component.translatable(KEY + "decoration")); this.parent = parent; this.selected = selected;
            choices = CustomDeviceStorage.loadAllDefinitions().stream().filter(d -> "decoration".equals(d.deviceType)).toList();
        }
        @Override protected void init() {
            left = (width - 360) / 2; top = 20; rows = Math.max(1, (height - 100) / 24);
            for (int row = 0; row < rows && first + row < choices.size(); row++) {
                var definition = choices.get(first + row);
                addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.literal(definition.name + " [" + definition.id + "]"), b -> {
                    selected.accept(definition); minecraft.setScreen(parent);
                }).bounds(left + 10, top + 34 + row * 24, 340, 20).build());
            }
            addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable(KEY + "cancel"), b -> onClose())
                    .bounds(left + 230, height - 40, 120, 20).build());
        }
        @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
            first = Math.max(0, Math.min(Math.max(0, choices.size() - rows), first + (vertical < 0 ? 1 : -1)));
            rebuildWidgets(); return true;
        }
        @Override public void onClose() { minecraft.setScreen(parent); }
        @Override public void render(GuiGraphics graphics, int x, int y, float partial) {
            renderBackground(graphics, x, y, partial); CustomEditorTheme.panel(graphics, left, top, 360, height - 40);
            graphics.drawString(font, title, left + 10, top + 12, 0xFF87CEFA);
            if (choices.isEmpty()) graphics.drawString(font, Component.translatable(KEY + "empty"), left + 10, top + 40, -1);
            super.render(graphics, x, y, partial);
        }
    }
}
