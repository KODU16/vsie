package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceStorage;
import com.kodu16.vsie.foundation.client.CrispScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.util.List;
import java.util.function.BiConsumer;

/** Optional editable destination shared by definition saving and embedded-texture Blockbench export. */
final class CustomDeviceDefinitionSaveScreen extends CrispScreen {
    private static final int ROW_HEIGHT = 20;
    private final Screen parent;
    private final String deviceType, initialName;
    private final boolean blockbench;
    private final BiConsumer<String, String> onSave;
    private List<String> directories = List.of("");
    private int firstVisible, left, top, panelWidth, panelHeight;
    private EditBox nameField, folderField;
    private Component status = Component.empty();
    private java.util.concurrent.CompletableFuture<Void> saving;
    private long started;

    CustomDeviceDefinitionSaveScreen(Screen parent, String deviceType, String initialName, boolean blockbench,
                                     BiConsumer<String, String> onSave) {
        super(Component.translatable(blockbench ? "screen.vsie.custom_bbmodel.export" : "screen.vsie.custom_turret_save"));
        this.parent = parent; this.deviceType = deviceType; this.initialName = initialName;
        this.blockbench = blockbench; this.onSave = onSave;
    }

    @Override protected void init() {
        var folders = new java.util.ArrayList<String>(); folders.add("");
        String prefix = "turret".equals(deviceType) ? "" : deviceType + ":";
        for (String path : CustomDeviceStorage.scanDirectories()) {
            if ((!prefix.isEmpty() && path.startsWith(prefix)) || (prefix.isEmpty() && !path.contains(":"))) {
                String relative = path.substring(prefix.length());
                if (!relative.isEmpty()) folders.add(relative);
            }
        }
        directories = List.copyOf(folders);
        firstVisible = Math.clamp(firstVisible, 0, directories.size() - 1);
        panelWidth = Math.min(520, width - 24); panelHeight = Math.min(340, height - 24);
        left = (width - panelWidth) / 2; top = (height - panelHeight) / 2;
        String folder = folderField == null ? "" : folderField.getValue();
        String name = nameField == null ? initialName : nameField.getValue();
        folderField = field(panelHeight - 87, folder, 200);
        nameField = field(panelHeight - 57, name, 64);
        folderField.setEditable(saving == null); nameField.setEditable(saving == null);
        folderField.setHint(Component.translatable("screen.vsie.custom_turret_save.folder_hint"));
        setInitialFocus(nameField);
    }

    private EditBox field(int y, String value, int maximum) {
        var field = new com.kodu16.vsie.content.aeroie_custom.client.CustomEditorEditBox(font, left + 88, top + y, panelWidth - 106, 18, Component.empty());
        field.setMaxLength(maximum); field.setValue(value); field.setTextColor(0xFFE4FAF7); field.setBordered(true);
        return addRenderableWidget(field);
    }
    private int listTop() { return top + (blockbench ? 83 : 60); }
    private int visibleRows() { return Math.max(0, (top + panelHeight - 104 - listTop()) / ROW_HEIGHT); }

    @Override public void render(GuiGraphics g, int mx, int my, float tick) {
        // Completion is polled from visible frames, independent of screen tick suppression.
        if (saving != null && saving.isDone()) {
            try {
                saving.join();
                if (parent instanceof CustomDeviceEditorScreen editor) editor.blockbenchExported(nameField.getValue());
                minecraft.setScreen(parent); return;
            }
            catch (RuntimeException exception) {
                Throwable cause = exception; while (cause.getCause() != null) cause = cause.getCause();
                status = Component.literal(cause.getMessage() == null ? cause.toString() : cause.getMessage());
                com.mojang.logging.LogUtils.getLogger().error("[AeroIE BBMODEL] Export failed", exception);
                saving = null; folderField.setEditable(true); nameField.setEditable(true);
            }
        }
        renderBackground(g, mx, my, tick);
        CustomEditorTheme.panel(g, left, top, panelWidth, panelHeight);
        CustomEditorTheme.strip(g, left + 4, top + 4, left + panelWidth - 4, top + 37);
        CustomEditorTheme.strip(g, left + 4, top + panelHeight - 102, left + panelWidth - 4, top + panelHeight - 4);
        g.drawString(font, title, left + 12, top + 14, 0xFF87CEFA, false);
        g.drawString(font, font.plainSubstrByWidth(CustomDeviceStorage.rootForDeviceType(deviceType).toString(), panelWidth - 20),
                left + 10, top + 44, 0xFF789B9D, false);
        if (blockbench) g.drawWordWrap(font, Component.translatable("screen.vsie.custom_bbmodel.plugin"),
                left + 10, top + 58, panelWidth - 20, 0xFFFFCC88);
        if (saving == null) {
            for (int row = 0; row < visibleRows() && firstVisible + row < directories.size(); row++) {
                String folder = directories.get(firstVisible + row); int y = listTop() + row * ROW_HEIGHT;
                boolean selected = folder.equals(folderField.getValue());
                g.fill(left + 8, y, left + panelWidth - 8, y + ROW_HEIGHT - 2, selected ? 0xCC62686E : 0x332E3238);
                g.drawString(font, font.plainSubstrByWidth(folder.isEmpty() ? "/" : "/" + folder, panelWidth - 28),
                        left + 14, y + (ROW_HEIGHT - font.lineHeight) / 2, 0xFFE4FAF7, false);
            }
        } else {
            g.drawWordWrap(font, Component.translatable("screen.vsie.custom_bbmodel.saving", (System.nanoTime() - started) / 1_000_000_000L),
                    left + 12, listTop() + 5, panelWidth - 24, 0xFFFFCC88);
        }
        g.drawString(font, Component.translatable("screen.vsie.custom_turret_save.folder"), left + 12, folderField.getY() + 5, 0xFF789B9D, false);
        g.drawString(font, Component.translatable("screen.vsie.custom_turret_save.file_name"), left + 12, nameField.getY() + 5, 0xFF789B9D, false);
        for (var field : new EditBox[]{folderField, nameField}) {
            // The input draws its own skin within the clickable bounds.
            CustomEditorTheme.renderFieldText(g, field, mx, my, tick);
        }
        g.drawString(font, font.plainSubstrByWidth(status.getString(), Math.max(1, panelWidth - 194)), left + 10, top + panelHeight - 24, 0xFFFF7C7C, false);
        CustomEditorTheme.enabledButton(g, font, Component.translatable(blockbench ? "screen.vsie.custom_bbmodel.export" : "screen.vsie.custom_turret_save.save"),
                left + panelWidth - 182, top + panelHeight - 28, 88, 20, saving == null);
        CustomEditorTheme.enabledButton(g, font, Component.translatable("gui.cancel"), left + panelWidth - 86, top + panelHeight - 28, 72, 20, saving == null);
        if (!status.getString().isEmpty() && inside(mx, my, left + 8, top + panelHeight - 30, panelWidth - 198, 24))
            g.renderTooltip(font, status, mx, my);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (saving != null) return true;
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            // Action hit boxes are bounded independently from the directory viewport.
            if (inside(x, y, left + panelWidth - 182, top + panelHeight - 28, 88, 20)) { save(); return true; }
            if (inside(x, y, left + panelWidth - 86, top + panelHeight - 28, 72, 20)) { onClose(); return true; }
            if (inside(x, y, left + 8, listTop(), panelWidth - 16, visibleRows() * ROW_HEIGHT)) {
                int index = firstVisible + (int)((y - listTop()) / ROW_HEIGHT);
                if (index < directories.size()) folderField.setValue(directories.get(index));
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }
    @Override public boolean mouseScrolled(double x, double y, double sx, double sy) {
        if (saving == null) firstVisible = Math.clamp(firstVisible + (sy < 0 ? 1 : -1), 0, Math.max(0, directories.size() - visibleRows()));
        return true;
    }
    private void save() {
        try {
            String name = CustomDeviceStorage.definitionId(nameField.getValue());
            String folder = CustomDeviceStorage.normalizeRelativePath(folderField.getValue());
            if (blockbench) {
                started = System.nanoTime(); folderField.setEditable(false); nameField.setEditable(false);
                saving = java.util.concurrent.CompletableFuture.runAsync(() -> onSave.accept(folder, name));
            } else { onSave.accept(folder, name); minecraft.setScreen(parent); }
        } catch (RuntimeException exception) { status = Component.literal(exception.getMessage() == null ? exception.toString() : exception.getMessage()); }
    }
    @Override public void onClose() { if (saving == null) minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
    private static boolean inside(double x, double y, int l, int t, int w, int h) { return x >= l && x < l + w && y >= t && y < t + h; }
}
