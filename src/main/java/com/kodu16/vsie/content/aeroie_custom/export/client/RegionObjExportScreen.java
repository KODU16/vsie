package com.kodu16.vsie.content.aeroie_custom.export.client;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceStorage;
import com.kodu16.vsie.content.aeroie_custom.export.RegionExportSelection;
import com.kodu16.vsie.foundation.client.CrispScreen;
import com.kodu16.vsie.content.aeroie_custom.client.CustomEditorTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** EBL-styled export screen with an air-surround warning and a Components-root folder picker. */
public final class RegionObjExportScreen extends CrispScreen {
    private static final int FRAME = 0xFF2E3238;
    private static final int PANEL = 0xF23A3D42;
    private static final int ACCENT = 0xFF87CEFA;
    private static final int TEXT = 0xFFE4FAF7;
    private static final int MUTED = 0xFF789B9D;
    private static final int WARNING = 0xFFFFD27C;
    private static final int ROW_HEIGHT = 18;
    private static final DateTimeFormatter DEFAULT_NAME = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private final RegionExportSelection selection;
    private final int sourceSlot;
    private List<String> directories = List.of("");
    private int selected;
    private int firstVisible;
    private EditBox nameField;
    private Component status = Component.empty();
    private int statusColor = MUTED;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private RegionObjExporter.ExportTask exportTask;
    private long nextExportStep;

    public RegionObjExportScreen(RegionExportSelection selection, int sourceSlot) {
        super(Component.translatable("screen.vsie.region_obj_export"));
        this.selection = selection;
        this.sourceSlot = sourceSlot;
    }

    @Override
    protected void init() {
        // The components root is always a valid destination, including a fresh empty library.
        var destinations = new java.util.ArrayList<String>();
        destinations.add("");
        for (String directory : CustomDeviceStorage.scanComponentsDirectories()) {
            if (!directory.isEmpty()) destinations.add(directory);
        }
        directories = List.copyOf(destinations);
        selected = Math.clamp(selected, 0, directories.size() - 1);
        firstVisible = Math.clamp(firstVisible, 0, directories.size() - 1);
        panelWidth = Math.min(520, width - 32);
        panelHeight = Math.min(360, height - 28);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        String retainedName = nameField == null ? "structure_" + DEFAULT_NAME.format(LocalDateTime.now()) : nameField.getValue();
        nameField = new com.kodu16.vsie.content.aeroie_custom.client.CustomEditorEditBox(font, left + 88, top + panelHeight - 57, panelWidth - 112, 18, Component.empty());
        nameField.setMaxLength(64);
        nameField.setValue(retainedName);
        nameField.setEditable(exportTask == null);
        nameField.setTextColor(TEXT);
        nameField.setBordered(true);
        addRenderableWidget(nameField);
        setInitialFocus(nameField);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Progress follows visible frames even when another mod suppresses screen ticks.
        long now = System.nanoTime();
        if (exportTask != null && now >= nextExportStep) {
            nextExportStep = now + 50_000_000L;
            advanceExport();
        }
        // Function: apply world blur before any exporter panel or widget is written to the main render target.
        renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(0, 0, width, height, 0xA61C1E22);
        int right = left + panelWidth;
        int bottom = top + panelHeight;
        // The shared sprite supplies the outer border.
        // Opaque, resizable editor framing.
        CustomEditorTheme.panel(graphics, left, top, right - left, bottom - top);
        CustomEditorTheme.strip(graphics, left + 4, top + 4, right - 4, top + 42);
        CustomEditorTheme.strip(graphics, left + 4, bottom - 68, right - 4, bottom - 4);
        graphics.drawString(font, Component.translatable("screen.vsie.region_obj_export.header"),
                left + 14, top + 15, ACCENT, false);

        if (exportTask == null) {
            int bodyX = left + 24;
            int bodyY = top + 58;
            graphics.drawString(font, Component.translatable("screen.vsie.region_obj_export.corner_1",
                            selection.first().toShortString()),
                    bodyX, bodyY, TEXT, false);
            graphics.drawString(font, Component.translatable("screen.vsie.region_obj_export.corner_2",
                            selection.second().toShortString()),
                    bodyX, bodyY + 17, TEXT, false);
            graphics.drawString(font, Component.translatable("screen.vsie.region_obj_export.volume", selection.volume()),
                    bodyX, bodyY + 34, MUTED, false);
            graphics.drawString(font, Component.translatable("screen.vsie.region_obj_export.air_warning"),
                    bodyX, bodyY + 51, WARNING, false);
            // Give the path its own frame and center text using the same inset as directory rows.
            CustomEditorTheme.field(graphics, left + 8, top + 128, panelWidth - 16, 20, false);
            graphics.drawString(font, font.plainSubstrByWidth(CustomDeviceStorage.componentsRoot().toString(), panelWidth - 28),
                    left + 14, top + 128 + (20 - font.lineHeight) / 2, MUTED, false);
            drawDirectories(graphics, mouseX, mouseY);
        } else {
            drawProgress(graphics);
        }
        graphics.drawString(font, Component.translatable("screen.vsie.region_obj_export.name"),
                left + 12, top + panelHeight - 54, MUTED, false);
        // The input owns its border; no extra background extends into adjacent rows.
        CustomEditorTheme.renderFieldText(graphics, nameField, mouseX, mouseY, partialTick);
        graphics.drawString(font, font.plainSubstrByWidth(status.getString(), Math.max(1, panelWidth - 192)),
                left + 10, top + panelHeight - 25, statusColor, false);
        drawButton(graphics, left + panelWidth - 174, top + panelHeight - 27, 76,
                Component.translatable(exportTask == null ? "screen.vsie.region_obj_export.export" : "screen.vsie.region_obj_export.busy"), true);
        drawButton(graphics, left + panelWidth - 90, top + panelHeight - 27, 76,
                Component.translatable("gui.cancel"), false);
    }

    private void drawDirectories(GuiGraphics graphics, int mouseX, int mouseY) {
        int listTop = top + 154;
        int visible = Math.max(0, (panelHeight - 232) / ROW_HEIGHT);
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
            String label = path.isEmpty() ? "/" : "/" + path;
            graphics.drawString(font, Component.literal("▸ " + label), left + 14, y + (ROW_HEIGHT - font.lineHeight) / 2,
                    active ? TEXT : 0xFFAAC3C1, false);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (exportTask != null) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && inside(mouseX, mouseY, left + panelWidth - 90, top + panelHeight - 27, 76, 20)) onClose();
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            int listTop = top + 154;
            int row = (int) ((mouseY - listTop) / ROW_HEIGHT);
            int index = firstVisible + row;
            if (inside(mouseX, mouseY, left + 8, listTop, panelWidth - 16, Math.max(0, (panelHeight - 232) / ROW_HEIGHT) * ROW_HEIGHT)
                    && row >= 0 && index < directories.size()) {
                selected = index;
                return true;
            }
            if (inside(mouseX, mouseY, left + panelWidth - 174, top + panelHeight - 27, 76, 20)) {
                export();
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
        // Keep the chosen destination stable while the export is running.
        if (exportTask != null) return true;
        int visible = Math.max(0, (panelHeight - 232) / ROW_HEIGHT);
        firstVisible = Math.max(0, Math.min(Math.max(0, directories.size() - visible),
                firstVisible + (scrollY < 0 ? 1 : -1)));
        return true;
    }

    private void export() {
        if (exportTask != null) return;
        if (minecraft == null || minecraft.level == null) {
            setError(Component.translatable("screen.vsie.region_obj_export.no_world"));
            return;
        }
        try {
            String name = CustomDeviceStorage.definitionId(nameField.getValue());
            // Resolve the destination before showing a running state; failures must leave no phantom task.
            String folder = directories.get(selected);
            com.mojang.logging.LogUtils.getLogger().info("[AeroIE OBJ] Request {} in {}: {} -> {}",
                    name, minecraft.level.dimension().location(), selection.first(), selection.second());
            status = Component.translatable("screen.vsie.region_obj_export.stage.prepare");
            statusColor = ACCENT;
            com.mojang.logging.LogUtils.getLogger().info("[AeroIE OBJ] Destination folder={} choices={} selected={}",
                    folder.isEmpty() ? "/" : folder, directories.size(), selected);
            exportTask = RegionObjExporter.beginExport(minecraft.level, selection, folder, name);
            nameField.setEditable(false);
            // Show the initial task before touching model/atlas APIs in a later frame.
            nextExportStep = System.nanoTime() + 50_000_000L;
        } catch (IOException | RuntimeException exception) {
            // Startup errors need the same full diagnostic stack as failures after task creation.
            com.mojang.logging.LogUtils.getLogger().error("[AeroIE OBJ] Failed to start export; choices={} selected={}",
                    directories.size(), selected, exception);
            exportTask = null;
            nameField.setEditable(true);
            setError(Component.literal(
                    exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage()));
        }
    }

    /** Advance only from render so tick and render never double the capture budget. */
    private void advanceExport() {
        if (exportTask == null) return;
        try {
            exportTask.advance();
            var progress = exportTask.progress();
            status = Component.translatable("screen.vsie.region_obj_export.stage." + progress.stage());
            if (exportTask.done()) {
                var result = exportTask.result();
                // Clear only the tool and exact selection that produced this successful export.
                com.kodu16.vsie.registries.ModNetworking.sendToServer(
                        new com.kodu16.vsie.network.aeroie_custom.ClearRegionExportSelectionC2SPacket(
                                sourceSlot, selection.dimension(), selection.first(), selection.second()));
                status = Component.translatable("screen.vsie.region_obj_export.success", result.blocks(), result.quads(),
                        result.skippedDynamicBlocks(), result.skippedUnloadedBlocks());
                statusColor = 0xFF79D27C; exportTask = null; nameField.setEditable(true);
            }
        } catch (IOException | RuntimeException ex) {
            com.mojang.logging.LogUtils.getLogger().error("[AeroIE OBJ] Export screen failed", ex);
            exportTask.cancel(); exportTask = null; nameField.setEditable(true);
            Throwable cause = ex; while (cause.getCause() != null) cause = cause.getCause();
            setError(Component.literal(cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage()));
        }
    }
    private void drawProgress(GuiGraphics graphics) {
        var progress = exportTask.progress();
        int x = left + 24, y = top + 58, span = panelWidth - 48;
        graphics.drawWordWrap(font, Component.translatable("screen.vsie.region_obj_export.stage." + progress.stage()), x, y, span, ACCENT);
        Component count = progress.total() > 0
                ? Component.translatable("screen.vsie.region_obj_export.progress", progress.completed(), progress.total(),
                        Math.clamp(progress.completed() * 100 / progress.total(), 0, 100), progress.elapsedSeconds())
                : Component.translatable("screen.vsie.region_obj_export.elapsed", progress.elapsedSeconds());
        graphics.drawString(font, count, x, y + 25, TEXT, false);
        graphics.fill(x, y + 41, x + span, y + 47, 0xFF242A30);
        if (progress.total() > 0) {
            int filled = (int)Math.clamp(progress.completed() * span / progress.total(), 0, span);
            graphics.fill(x, y + 41, x + filled, y + 47, ACCENT);
        } else {
            // PNG compression has no reliable percentage; keep a moving indicator and live elapsed time.
            int bar = Math.max(8, span / 6);
            int offset = (int)((System.nanoTime() / 20_000_000L) % Math.max(1, span - bar));
            graphics.fill(x + offset, y + 41, x + offset + bar, y + 47, ACCENT);
        }
        graphics.drawWordWrap(font, Component.translatable(exportTask.isSaving()
                ? "screen.vsie.region_obj_export.keep_open" : "screen.vsie.region_obj_export.capture_hint"), x, y + 59, span, WARNING);
    }
    @Override public void onClose() {
        if (exportTask != null) {
            // Preserve the visible save warning and progress until publishing finishes or reports failure.
            if (exportTask.isSaving()) return;
            exportTask.cancel(); exportTask = null;
        }
        super.onClose();
    }
    @Override public void removed() {
        if (exportTask != null && !exportTask.isSaving()) exportTask.cancel();
    }

    private void setError(Component message) {
        status = message;
        statusColor = 0xFFFF7C7C;
    }

    private static void drawButton(GuiGraphics graphics, int x, int y, int width, Component label, boolean accent) {
        // Texture, colour and label placement share the same physical press state.
        CustomEditorTheme.buttonWithLabel(graphics, net.minecraft.client.Minecraft.getInstance().font,
                label, x, y, width, 20, accent);
    }

    private static boolean inside(double x, double y, int left, int top, int width, int height) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
