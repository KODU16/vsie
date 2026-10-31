package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceDefinition;
import com.kodu16.vsie.content.aeroie_custom.CustomDeviceStorage;
import com.kodu16.vsie.content.aeroie_custom.CustomGeckoAsset;
import com.kodu16.vsie.foundation.client.CrispScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.List;

/** Parallel native-asset entry point; imported devices use the same parameter editor as OBJ devices. */
public final class CustomGeckoImportScreen extends CrispScreen {
    private final Screen parent;
    private java.util.function.Consumer<CustomDeviceDefinition> onImported;
    private int typeIndex;
    private int modelIndex;
    private EditBox id, model, texture;
    private Button typeButton;
    private Component status = Component.empty();
    private int left, top, panelHeight;

    public CustomGeckoImportScreen(Screen parent) {
        super(Component.translatable("screen.vsie.custom_gecko.import"));
        this.parent = parent;
    }

    // Standalone projectile geometry uses the decoration contract, with no turret or weapon attachment requirements.
    public CustomGeckoImportScreen(Screen parent, java.util.function.Consumer<CustomDeviceDefinition> onImported) {
        this(parent);
        this.onImported = onImported;
        this.typeIndex = CustomDeviceDefinition.DEVICE_TYPES.indexOf("decoration");
    }

    @Override protected void init() {
        left = (width - 420) / 2;
        panelHeight = Math.min(300, height - 20);
        top = (height - panelHeight) / 2;
        String retainedId = id == null ? "custom_gecko" : id.getValue();
        String retainedModel = model == null ? "" : model.getValue();
        String retainedTexture = texture == null ? "" : texture.getValue();
        id = field(54, retainedId);
        model = field(110, retainedModel);
        texture = field(146, retainedTexture);
        typeButton = addRenderableWidget(CustomEditorTheme.buttonBuilder(typeLabel(), button -> {
            typeIndex = (typeIndex + 1) % CustomDeviceDefinition.DEVICE_TYPES.size();
            button.setMessage(typeLabel());
            button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(requirements()));
            // Changing gameplay type must keep the chosen source model available for validation.
            status = Component.empty();
        }).bounds(left + 100, top + 80, 200, 20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable("screen.vsie.custom_gecko.next"), button -> {
            modelIndex++;
            selectModel();
        }).bounds(left + 310, top + 110, 100, 20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable("screen.vsie.custom_gecko.configure"), button -> importAsset())
                .bounds(left + 100, top + panelHeight - 28, 140, 20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable("gui.cancel"), button -> onClose())
                .bounds(left + 260, top + panelHeight - 28, 100, 20).build());
        typeButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(requirements()));
        if (onImported != null) typeButton.active = false;
        if (model.getValue().isBlank()) selectModel();
    }

    private EditBox field(int y, String initial) {
        EditBox field = new CustomEditorEditBox(font, left + 100, top + y, 200, 20, Component.empty());
        field.setMaxLength(200);
        field.setValue(initial);
        return addRenderableWidget(field);
    }

    private String deviceType() { return CustomDeviceDefinition.DEVICE_TYPES.get(typeIndex); }
    private Component typeLabel() { return Component.translatable("screen.vsie.custom_turret_editor.device_type." + deviceType()); }
    private Component requirements() { return Component.translatable("screen.vsie.custom_gecko.requirements." + deviceType()); }

    private void selectModel() {
        // List all native sources; the type button controls validation and the destination, not visibility.
        List<String> models = CustomDeviceStorage.scanResources(".geo.json").stream()
                .map(path -> path.contains(":") ? path : "turret:" + path)
                .filter(path -> path.substring(path.indexOf(':') + 1).startsWith("geckolib/"))
                .toList();
        if (models.isEmpty()) {
            model.setValue("");
            texture.setValue("");
            status = Component.translatable("screen.vsie.custom_gecko.empty", deviceType());
            return;
        }
        String selected = models.get(Math.floorMod(modelIndex, models.size()));
        model.setValue(selected);
        texture.setValue(selected.substring(0, selected.length() - ".geo.json".length()) + ".png");
        status = Component.empty();
    }

    private void importAsset() {
        try {
            CustomDeviceDefinition definition = CustomGeckoAsset.importModel(deviceType(),
                    CustomDeviceStorage.definitionId(id.getValue()), model.getValue(), texture.getValue());
            // Parse the actual GeckoLib cube/UV structures before accepting an otherwise valid skeleton.
            if (!com.kodu16.vsie.content.aeroie_custom.CustomDeviceGeoResources.ensureLoaded(
                    definition.deviceType, definition.geckoModel)) {
                throw new IllegalArgumentException("GeckoLib cannot parse this model's geometry or UV data");
            }
            try (var stream = java.nio.file.Files.newInputStream(CustomDeviceStorage.resolveResource(
                    definition.deviceType, definition.geckoTexture));
                 var image = com.mojang.blaze3d.platform.NativeImage.read(stream)) {
                // Decode the PNG now so damaged image bodies fail at import rather than placement.
            }
            if (onImported != null) { onImported.accept(definition); minecraft.setScreen(parent); }
            else if ("turret".equals(definition.deviceType) || "weapon".equals(definition.deviceType)) {
                minecraft.setScreen(new CustomGeckoFireSetupScreen(this, definition,
                        configured -> minecraft.setScreen(new CustomDeviceEditorScreen(configured))));
            } else minecraft.setScreen(new CustomDeviceEditorScreen(definition));
        } catch (CustomGeckoAsset.SkeletonValidationException exception) {
            status = Component.translatable("screen.vsie.custom_gecko.invalid_skeleton", typeLabel(), exception.getMessage());
        } catch (Exception exception) {
            status = Component.literal(exception.getMessage() == null ? "Invalid GeckoLib asset" : exception.getMessage());
        }
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float tick) {
        renderBackground(graphics, mouseX, mouseY, tick);
        // Imported-model setup uses the same Metalworks frame as OBJ setup.
        CustomEditorTheme.panel(graphics, left - 8, top - 8, 436, panelHeight + 16);
        graphics.drawString(font, title, left + 10, top + 8, 0xFF87CEFA);
        graphics.drawString(font, Component.translatable("screen.vsie.custom_gecko.id"), left + 10, top + 60, -1);
        graphics.drawString(font, Component.translatable("screen.vsie.custom_gecko.type"), left + 10, top + 86, -1);
        graphics.drawString(font, "GeckoLib", left + 10, top + 116, -1);
        graphics.drawString(font, Component.translatable("screen.vsie.custom_gecko.texture"), left + 10, top + 152, -1);
        graphics.drawWordWrap(font, Component.translatable("screen.vsie.custom_gecko.folder", deviceType()), left + 10, top + 26, 400, 0xFFAAC3C1);
        // Compact windows expose full requirements in the type tooltip instead of covering the actions.
        if (panelHeight >= 270) {
            graphics.drawWordWrap(font, requirements(), left + 10, top + 175, 400, 0xFFAAC3C1);
            graphics.enableScissor(left, top + 211, left + 420, top + panelHeight - 33);
            graphics.drawWordWrap(font, status, left + 10, top + 211, 400, 0xFFFFCC88);
            graphics.disableScissor();
        } else {
            Component compact = status.getString().isEmpty() ? requirements() : status;
            graphics.drawString(font, font.plainSubstrByWidth(compact.getString(), 400), left + 10, top + 175, 0xFFFFCC88);
        }
        // Screen.render draws renderBackground again in 1.21, darkening the already completed window.
        for (var widget : renderables) widget.render(graphics, mouseX, mouseY, tick);
        if (!status.getString().isEmpty() && mouseX >= left + 10 && mouseX < left + 410
                && mouseY >= top + 175 && mouseY < top + panelHeight - 33) {
            graphics.renderTooltip(font, status, mouseX, mouseY);
        }
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
