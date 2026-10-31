package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceResourceGuard;
import com.kodu16.vsie.content.aeroie_custom.CustomDeviceDefinition;
import com.kodu16.vsie.content.aeroie_custom.CustomDeviceStorage;
import com.kodu16.vsie.foundation.client.CrispScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.function.Consumer;

/** Folder picker for loading one custom device definition from its own save directory. */
final class CustomDeviceDefinitionLoadScreen extends CrispScreen {
    private static final int FRAME = 0xFF2E3238;
    private static final int PANEL = 0xFF3A3D42;
    private static final int ACCENT = 0xFF87CEFA;
    private static final int TEXT = 0xFFE4FAF7;
    private static final int MUTED = 0xFF789B9D;
    private static final int ROW_HEIGHT = 18;
    private final Screen parent;
    private final Consumer<CustomDeviceDefinition> onLoad;
    private List<String> directories = List.of();
    private CustomDefinitionFolders catalog;
    private boolean showOther;
    private int selected;
    private int firstVisible;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private Component status = Component.empty();

    CustomDeviceDefinitionLoadScreen(Screen parent, Consumer<CustomDeviceDefinition> onLoad) {
        super(Component.translatable("screen.vsie.custom_turret_load"));
        this.parent = parent;
        this.onLoad = onLoad;
    }

    @Override
    protected void init() {
        catalog = CustomDefinitionFolders.scan();
        refreshDirectories();
        panelWidth = Math.min(440, width - 32);
        panelHeight = Math.min(300, height - 28);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        addRenderableWidget(Checkbox.builder(Component.translatable("screen.vsie.custom_definition_folder.show_other"), font)
                .pos(left + 10, top + 57).selected(showOther).onValueChange((box, checked) -> {
                    showOther = checked; refreshDirectories();
                }).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(0, 0, width, height, 0xA61C1E22);
        // The shared sprite supplies the outer border.
        // Opaque, resizable editor framing.
        CustomEditorTheme.panel(graphics, left, top, panelWidth, panelHeight);
        CustomEditorTheme.strip(graphics, left + 4, top + 4, left + panelWidth - 4, top + 38);
        CustomEditorTheme.strip(graphics, left + 4, top + panelHeight - 38, left + panelWidth - 4, top + panelHeight - 4);
        graphics.drawString(font, Component.translatable("screen.vsie.custom_turret_load.header"),
                left + 12, top + 14, ACCENT, false);
        graphics.drawString(font, Component.literal(CustomDeviceStorage.root().toString()),
                left + 10, top + 43, MUTED, false);
        drawDirectories(graphics, mouseX, mouseY);
        if (!status.getString().isBlank()) {
            graphics.drawCenteredString(font, status, left + panelWidth / 2, top + panelHeight / 2, 0xFFFF7C7C);
        }
        graphics.drawString(font, status, left + 10, top + panelHeight - 25, 0xFFFF7C7C, false);
        drawButton(graphics, left + panelWidth - 174, top + panelHeight - 27, 76,
                Component.translatable("screen.vsie.custom_turret_load.load"), true);
        drawButton(graphics, left + panelWidth - 90, top + panelHeight - 27, 76,
                Component.translatable("gui.cancel"), false);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void drawDirectories(GuiGraphics graphics, int mouseX, int mouseY) {
        int listTop = top + 83;
        int visible = visibleRows();
        if (directories.isEmpty()) graphics.drawWordWrap(font, Component.translatable("screen.vsie.custom_definition_folder.empty"),
                left + 14, listTop + 8, panelWidth - 28, MUTED);
        for (int row = 0; row < visible; row++) {
            int index = firstVisible + row;
            if (index >= directories.size()) {
                break;
            }
            int y = listTop + row * ROW_HEIGHT;
            boolean active = index == selected;
            boolean hovered = inside(mouseX, mouseY, left + 8, y, panelWidth - 16, ROW_HEIGHT - 1);
            graphics.fill(left + 8, y, left + panelWidth - 8, y + ROW_HEIGHT - 1,
                    active ? 0xCC62686E : hovered ? 0x99565B61 : 0x332E3238);
            String path = directories.get(index);
            graphics.drawString(font, CustomDefinitionFolders.clipped(font, catalog.label(path), panelWidth - 28), left + 14, y + 4,
                    active ? TEXT : 0xFFAAC3C1, false);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            int listTop = top + 83;
            int row = (int) ((mouseY - listTop) / ROW_HEIGHT);
            int index = firstVisible + row;
            if (inside(mouseX, mouseY, left + 8, listTop, panelWidth - 16, visibleRows() * ROW_HEIGHT)
                    && row >= 0 && index < directories.size()) {
                selected = index;
                return true;
            }
            if (inside(mouseX, mouseY, left + panelWidth - 174, top + panelHeight - 27, 76, 20)) {
                load();
                return true;
            }
            if (inside(mouseX, mouseY, left + panelWidth - 90, top + panelHeight - 27, 76, 20)) {
                onClose();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int visible = visibleRows();
        firstVisible = Math.max(0, Math.min(Math.max(0, directories.size() - visible),
                firstVisible + (scrollY < 0 ? 1 : -1)));
        return true;
    }

    private void load() {
        if (directories.isEmpty()) return;
        List<CustomDeviceStorage.DefinitionFile> files = catalog.files(directories.get(selected));
        if (files.isEmpty()) {
            status = Component.translatable("screen.vsie.custom_turret_load.empty_folder");
            return;
        }
        CustomDeviceDefinition definition = files.get(0).definition().copy();
        var missingObj = CustomDeviceResourceGuard.firstMissingObj(definition);
        if (missingObj.isPresent()) {
            status = Component.translatable("screen.vsie.custom_turret_load.missing_obj", missingObj.get());
            return;
        }
        onLoad.accept(definition);
        minecraft.setScreen(parent);
    }

    private int visibleRows() { return Math.max(1, (panelHeight - 129) / ROW_HEIGHT); }
    private void refreshDirectories() {
        String previous = directories.isEmpty() ? null : directories.get(selected);
        directories = catalog.paths(showOther);
        selected = Math.max(0, directories.indexOf(previous));
        firstVisible = 0; status = Component.empty();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    private static void drawButton(GuiGraphics graphics, int x, int y, int width, Component label, boolean accent) {
        // Texture, colour and label placement share the same physical press state.
        CustomEditorTheme.buttonWithLabel(graphics, net.minecraft.client.Minecraft.getInstance().font,
                label, x, y, width, 20, accent);
    }

    private static boolean inside(double x, double y, int left, int top, int width, int height) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }
}
