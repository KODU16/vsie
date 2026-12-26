package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceDefinition;
import com.kodu16.vsie.content.aeroie_custom.CustomDeviceStorage;
import com.kodu16.vsie.foundation.client.CrispScreen;
import com.kodu16.vsie.network.aeroie_custom.SelectCustomDeviceC2SPacket;
import com.kodu16.vsie.registries.ModNetworking;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import org.lwjgl.glfw.GLFW;
import java.util.ArrayList;
import java.util.List;

/** Filters definitions in the left library; the center is a passive, freely movable model preview. */
public final class CustomDeviceSelectorScreen extends CrispScreen {
    private static final int ROW_HEIGHT = 24, TEXT = 0xFFE4FAF7, MUTED = 0xFFAAC3C1, ACCENT = 0xFF87CEFA;
    private record Entry(String folder, CustomDefinitionFolders.Summary file) { }
    private final InteractionHand hand;
    private CustomDefinitionFolders catalog;
    private final List<Entry> entries = new ArrayList<>();
    private final boolean[] enabledTypes = {true, true, true, true};
    private static final String[] TYPES = {"turret", "weapon", "thruster", "decoration"};
    private boolean showOther;
    private int selected = -1, firstVisible;
    private Entry loadedEntry;
    private CustomDeviceDefinition loadedDefinition;
    private int left, top, panelWidth, panelHeight, libraryWidth, detailsWidth;
    private float yaw = CustomDeviceEditorCamera.INITIAL_YAW_DEGREES,
            pitch = CustomDeviceEditorCamera.INITIAL_PITCH_DEGREES, zoom = 36, panX, panY;
    private int dragButton = -1;

    public CustomDeviceSelectorScreen(InteractionHand hand) {
        super(Component.translatable("screen.vsie.custom_turret_selector"));
        this.hand = hand;
    }

    @Override protected void init() {
        panelWidth = Math.min(960, width - 24);
        panelHeight = Math.min(540, height - 24);
        left = (width - panelWidth) / 2; top = (height - panelHeight) / 2;
        libraryWidth = Math.max(110, Math.min(220, panelWidth / 4));
        detailsWidth = Math.max(100, Math.min(180, panelWidth / 4));
        catalog = CustomDefinitionFolders.scanForPlacement();
        refreshEntries();
        addRenderableWidget(Checkbox.builder(Component.translatable("screen.vsie.custom_definition_folder.show_other"), font)
                .pos(left + 10, top + 60).selected(showOther).onValueChange((box, checked) -> {
                    showOther = checked; refreshEntries();
                }).build());
    }

    private boolean accepts(String type) {
        for (int i = 0; i < TYPES.length; i++) if (TYPES[i].equals(type)) return enabledTypes[i];
        return false;
    }

    private void refreshEntries() {
        Entry previous = selected >= 0 && selected < entries.size() ? entries.get(selected) : null;
        entries.clear();
        // Catalog metadata removes disabled types from the library before any folder is opened.
        for (String folder : catalog.paths(showOther, this::accepts)) {
            var files = catalog.summaries(folder).stream().filter(file -> accepts(file.type())).toList();
            for (var file : files) entries.add(new Entry(folder, file));
            if (files.isEmpty() && showOther) entries.add(new Entry(folder, null));
        }
        selected = previous == null ? -1 : entries.indexOf(previous);
        if (selected < 0) for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).file != null) { selected = i; break; }
        }
        firstVisible = 0;
        resetView();
    }

    private CustomDeviceDefinition definition() {
        Entry entry = selected < 0 || selected >= entries.size() ? null : entries.get(selected);
        if (entry == null || entry.file == null) return null;
        if (!entry.equals(loadedEntry)) {
            // Only the selected folder is parsed; toggling filters and drawing rows reuse tiny summaries.
            loadedEntry = entry;
            loadedDefinition = catalog.files(entry.folder).stream().filter(file -> file.fileName().equals(entry.file.fileName()))
                    .map(CustomDeviceStorage.DefinitionFile::definition).findFirst().orElse(null);
        }
        return loadedDefinition;
    }

    private int contentTop() { return top + 88; }
    private int contentBottom() { return top + panelHeight - 42; }
    private int previewLeft() { return left + libraryWidth + 8; }
    private int previewRight() { return left + panelWidth - detailsWidth - 8; }
    private int visibleRows() { return Math.max(1, (contentBottom() - contentTop()) / ROW_HEIGHT); }
    private int filterWidth() { return (panelWidth - 26) / 4; }
    private boolean inPreview(double x, double y) {
        return inside(x, y, previewLeft(), contentTop(), previewRight() - previewLeft(), contentBottom() - contentTop());
    }
    private void resetView() {
        CustomDeviceDefinition model = definition();
        yaw = CustomDeviceEditorCamera.initialYaw(model != null && model.isGeckoAsset());
        pitch = CustomDeviceEditorCamera.INITIAL_PITCH_DEGREES;
        // Use the same measured, centered initial framing as the editor whenever selection changes.
        var frame = CustomDevicePreviewFraming.fit(model, previewRight() - previewLeft(),
                contentBottom() - contentTop() - 28, yaw, pitch);
        zoom = frame.scale(); panX = frame.panX(); panY = frame.panY(); dragButton = -1;
    }

    @Override public void render(GuiGraphics g, int mx, int my, float tick) {
        renderBackground(g, mx, my, tick);
        g.fill(0, 0, width, height, 0xA61C1E22);
        CustomEditorTheme.panel(g, left, top, panelWidth, panelHeight);
        CustomEditorTheme.strip(g, left + 4, top + 4, left + panelWidth - 4, top + 56);
        g.drawString(font, Component.translatable("screen.vsie.custom_turret_selector.header"), left + 12, top + 11, ACCENT, false);
        for (int i = 0; i < TYPES.length; i++) {
            int x = left + 10 + i * (filterWidth() + 2);
            var face = CustomEditorTheme.button(g, x, top + 30, filterWidth(), 20, false);
            g.fill(x + 5, top + 36, x + 12, top + 43, enabledTypes[i] ? ACCENT : 0xFF565B61);
            g.drawString(font, Component.translatable("screen.vsie.custom_turret_selector.filter." + TYPES[i]),
                    x + 17, face.labelY(top + 30, 20, font.lineHeight), enabledTypes[i] ? TEXT : MUTED, false);
        }
        drawLibrary(g, mx, my);
        drawPreview(g);
        drawDetails(g);
        int footer = top + panelHeight - 30;
        CustomEditorTheme.strip(g, left + 4, footer - 5, left + panelWidth - 4, top + panelHeight - 4);
        g.drawString(font, CustomDefinitionFolders.clipped(font, Component.translatable("screen.vsie.custom_turret_selector.controls"),
                Math.max(1, panelWidth - 178)), left + 10, footer + 6, MUTED, false);
        CustomEditorTheme.enabledButton(g, font, Component.translatable("screen.vsie.custom_turret_selector.load"),
                left + panelWidth - 160, footer, 72, 22, definition() != null);
        CustomEditorTheme.buttonWithLabel(g, font, Component.translatable("gui.cancel"), left + panelWidth - 80, footer, 68, 22, false);
        super.render(g, mx, my, tick);
    }

    private void drawLibrary(GuiGraphics g, int mx, int my) {
        int right = left + libraryWidth;
        g.fill(left + 4, contentTop(), right, contentBottom(), 0xFF494D52);
        g.enableScissor(left + 4, contentTop(), right, contentBottom());
        for (int row = 0; row < visibleRows(); row++) {
            int index = row + firstVisible;
            if (index >= entries.size()) break;
            int y = contentTop() + row * ROW_HEIGHT;
            Entry entry = entries.get(index);
            boolean hovered = inside(mx, my, left + 4, y, libraryWidth - 4, ROW_HEIGHT);
            g.fill(left + 5, y, right - 2, y + ROW_HEIGHT - 3,
                    index == selected ? 0xFF62686E : hovered ? 0xFF565B61 : 0x00494D52);
            Component label = entry.file == null ? catalog.label(entry.folder)
                    : CustomDefinitionFolders.summaryLabel(entry.file, displayName(entry));
            g.drawString(font, CustomDefinitionFolders.clipped(font, label, libraryWidth - 18), left + 10, y + 6,
                    entry.file == null ? 0xFF789B9D : TEXT, false);
        }
        g.disableScissor();
        if (entries.isEmpty()) g.drawWordWrap(font, Component.translatable("screen.vsie.custom_turret_selector.empty_folder"),
                left + 10, contentTop() + 8, libraryWidth - 18, MUTED);
    }

    private static String displayName(Entry entry) {
        String folder = entry.folder;
        if (folder.contains(":")) folder = folder.substring(folder.indexOf(':') + 1);
        return (folder.isEmpty() ? "" : folder + "/") + entry.file.name();
    }

    private void drawPreview(GuiGraphics g) {
        int x = previewLeft(), right = previewRight(), y = contentTop(), bottom = contentBottom();
        g.fill(x, y, right, bottom, 0xFF272A2F);
        CustomDeviceDefinition model = definition();
        if (model == null) return;
        // Passive renderers share asset caches, but never apply edits or publish gameplay firepoint samples.
        g.enableScissor(x, y, right, bottom);
        g.flush();
        RenderSystem.depthMask(true);
        RenderSystem.clear(256, net.minecraft.client.Minecraft.ON_OSX);
        RenderSystem.enableDepthTest();
        var stack = g.pose();
        stack.pushPose();
        try {
            stack.translate((x + right) / 2F + panX, (y + bottom) / 2F + panY, 200);
            stack.scale(zoom, -zoom, zoom);
            stack.mulPose(Axis.XP.rotationDegrees(pitch)); stack.mulPose(Axis.YP.rotationDegrees(yaw));
            if (model.isGeckoAsset()) CustomGeckoPreview.render(model, stack, g.bufferSource(), LightTexture.FULL_BRIGHT);
            else CustomDeviceMeshRenderer.render(model, stack, g.bufferSource(), LightTexture.FULL_BRIGHT);
            g.flush();
        } finally {
            stack.popPose();
            RenderSystem.depthMask(true); RenderSystem.clear(256, net.minecraft.client.Minecraft.ON_OSX);
            RenderSystem.disableDepthTest(); g.disableScissor();
        }
        g.drawString(font, CustomDefinitionFolders.clipped(font, Component.translatable("screen.vsie.custom_turret_selector.preview_controls"),
                right - x - 12), x + 6, bottom - 16, MUTED, false);
    }

    private void drawDetails(GuiGraphics g) {
        CustomDeviceDefinition model = definition();
        if (model == null) return;
        int x = previewRight() + 10, w = detailsWidth - 18, y = contentTop() + 6;
        g.enableScissor(x, contentTop(), left + panelWidth - 6, contentBottom());
        g.drawString(font, CustomDefinitionFolders.clipped(font, Component.literal(model.name), w), x, y, TEXT, false);
        y += 24;
        Component[] lines = {
                Component.translatable("screen.vsie.custom_turret_selector.id", model.id),
                Component.translatable("screen.vsie.custom_turret_selector.type", Component.translatable("screen.vsie.custom_turret_editor.device_type." + model.deviceType)),
                Component.translatable("screen.vsie.custom_gecko.source." + model.assetSource),
                Component.translatable("screen.vsie.custom_turret_selector.bones", model.bones.size()),
                Component.translatable("screen.vsie.custom_turret_selector.hint")};
        for (Component line : lines) {
            var wrapped = font.split(line, w);
            for (var text : wrapped) { g.drawString(font, text, x, y, MUTED, false); y += font.lineHeight + 3; }
            y += 10;
        }
        g.disableScissor();
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int i = 0; i < TYPES.length; i++) if (inside(x, y, left + 10 + i * (filterWidth() + 2), top + 30, filterWidth(), 20)) {
                enabledTypes[i] = !enabledTypes[i]; refreshEntries(); return true;
            }
            int footer = top + panelHeight - 30;
            if (inside(x, y, left + panelWidth - 160, footer, 72, 22)) { loadSelection(); return true; }
            if (inside(x, y, left + panelWidth - 80, footer, 68, 22)) { onClose(); return true; }
            if (inside(x, y, left + 4, contentTop(), libraryWidth - 4, visibleRows() * ROW_HEIGHT)) {
                int index = firstVisible + (int)(y - contentTop()) / ROW_HEIGHT;
                if (index < entries.size()) { selected = index; resetView(); }
                return true;
            }
        }
        if (inPreview(x, y) && definition() != null && button >= 0 && button <= 2) {
            dragButton = button; return true;
        }
        return false;
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button == dragButton && definition() != null) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) { yaw += (float)dx * .6F; pitch = Math.max(-89, Math.min(89, pitch + (float)dy * .6F)); }
            else { panX += (float)dx; panY += (float)dy; }
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        if (dragButton == button) { dragButton = -1; return true; }
        return super.mouseReleased(x, y, button);
    }
    @Override public boolean mouseScrolled(double x, double y, double sx, double sy) {
        if (inPreview(x, y)) { zoom = (float)Math.max(.00001, Math.min(4096, zoom * Math.pow(1.15, sy))); return true; }
        if (inside(x, y, left, contentTop(), libraryWidth, contentBottom() - contentTop())) {
            firstVisible = Math.max(0, Math.min(Math.max(0, entries.size() - visibleRows()), firstVisible + (sy < 0 ? 1 : -1)));
            return true;
        }
        return super.mouseScrolled(x, y, sx, sy);
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (!entries.isEmpty() && (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN)) {
            selected = Math.floorMod(selected + (key == GLFW.GLFW_KEY_UP ? -1 : 1), entries.size());
            firstVisible = Math.max(0, Math.min(firstVisible, selected));
            if (selected >= firstVisible + visibleRows()) firstVisible = selected - visibleRows() + 1;
            resetView(); return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
    private void loadSelection() {
        CustomDeviceDefinition model = definition();
        if (model == null) return;
        ModNetworking.sendToServer(new SelectCustomDeviceC2SPacket(hand, model.toJson())); onClose();
    }
    private static boolean inside(double x, double y, int left, int top, int w, int h) {
        return x >= left && x < left + w && y >= top && y < top + h;
    }
    @Override public boolean isPauseScreen() { return false; }
}
