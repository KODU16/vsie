package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.*;
import com.kodu16.vsie.foundation.client.CrispScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Multi-select authoring screen; compression and dependency traversal run off the render thread. */
public final class CustomLibraryScreen extends CrispScreen {
    private final Screen parent;
    private List<CustomLibraryPackages.Selection> entries = List.of();
    private final Set<CustomLibraryPackages.Selection> selected = new HashSet<>();
    private EditBox search;
    private String packageName = "", packageId = "";
    private int left, right, top, bottom, scroll;
    private boolean busy;
    private Component status = Component.translatable("screen.vsie.library.hint");
    public CustomLibraryScreen(Screen parent) { super(Component.translatable("screen.vsie.library.title")); this.parent = parent; }
    private static Component text(String key) { return Component.translatable("screen.vsie.library." + key); }
    @Override protected void init() {
        left = Math.max(10, (width - 680) / 2); right = width - left; top = 72; bottom = height - 80;
        String query = search == null ? "" : search.getValue();
        search = new EditBox(font, left, 30, right - left - 186, 20, text("search"));
        search.setValue(query); search.setResponder(value -> scroll = 0); addRenderableWidget(search);
        addRenderableWidget(CustomEditorTheme.buttonBuilder(text("all"), b -> selected.addAll(filtered())).bounds(right - 180, 30, 86, 20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(text("none"), b -> selected.clear()).bounds(right - 90, 30, 90, 20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(text("export"), b -> openExportDialog()).bounds(right - 278, height - 58, 88, 20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(text("refresh"), b -> refresh(true)).bounds(right - 186, height - 58, 96, 20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(text("back"), b -> onClose()).bounds(right - 86, height - 58, 86, 20).build());
        if (entries.isEmpty() && !busy) refresh(false);
    }
    private List<CustomLibraryPackages.Selection> filtered() {
        String query = search.getValue().toLowerCase(Locale.ROOT);
        return entries.stream().filter(e -> e.label().toLowerCase(Locale.ROOT).contains(query)).toList();
    }
    private void refresh(boolean reload) {
        if (busy) return; busy = true; status = text("working");
        CompletableFuture.supplyAsync(() -> {
            List<String> errors = CustomLibraryPackages.refresh();
            return Map.entry(CustomLibraryPackages.selections(), errors);
        }).whenComplete((result, error) -> minecraft.execute(() -> {
            busy = false;
            if (error != null) { failure(error); return; }
            entries = result.getKey(); selected.clear(); scroll = 0;
            status = result.getValue().isEmpty() ? text("hint") : Component.literal(String.join("; ", result.getValue()));
            // Explicit refresh picks up newly copied archives without restarting Minecraft.
            if (reload) minecraft.reloadResourcePacks();
        }));
    }
    private void openExportDialog() {
        if (busy) return;
        if (selected.isEmpty()) {
            status = text("empty_selection");
            return;
        }
        minecraft.setScreen(new ExportDialog(this));
    }

    private void export(String name, String id) {
        packageName = name;
        packageId = id;
        List<CustomLibraryPackages.Selection> chosen = entries.stream().filter(selected::contains).toList();
        var resources = minecraft.getResourceManager();
        busy = true; status = text("working");
        CompletableFuture.supplyAsync(() -> {
            try {
                return CustomLibraryPackages.export(name, id, chosen, new LibraryFxAssets(location -> {
                    var resource = resources.getResource(location);
                    if (resource.isEmpty()) return null;
                    var asset = resource.get();
                    // Include user resource packs and imported library assets; installed mods supply their own built-ins.
                    if (!asset.sourcePackId().startsWith("file/")
                            && !location.getNamespace().startsWith("aeroie_library_")) return null;
                    try (var in = asset.open()) {
                        byte[] bytes = in.readNBytes(8 * 1024 * 1024 + 1);
                        if (bytes.length > 8 * 1024 * 1024) throw new java.io.IOException("Photon asset too large");
                        return bytes;
                    }
                }));
            } catch (Exception ex) { throw new java.util.concurrent.CompletionException(ex); }
        }).whenComplete((path, error) -> minecraft.execute(() -> {
            busy = false;
            if (error != null) failure(error);
            else status = Component.translatable("screen.vsie.library.saved", path.getFileName().toString());
        }));
    }
    private void failure(Throwable error) {
        while (error.getCause() != null) error = error.getCause();
        status = Component.literal(String.valueOf(error.getMessage()));
    }
    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        renderBackground(g, mx, my, delta);
        CustomEditorTheme.panel(g, left - 6, 6, right - left + 12, height - 12);
        g.drawString(font, title, left, 14, 0xFF87CEFA, false);
        g.drawString(font, text("search"), left, 57, 0xFFAAC3C1, false);
        var visible = filtered(); int rows = Math.max(1, (bottom - top) / 20);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, visible.size() - rows)));
        for (int row = 0; row < rows && row + scroll < visible.size(); row++) {
            var entry = visible.get(row + scroll); int y = top + row * 20;
            boolean checked = selected.contains(entry);
            g.fill(left, y, right - 8, y + 19, checked ? 0xFF506A77 : 0xFF393E44);
            // Match the loader's localized colored type tags; dependency files are never separate choices.
            Component label = Component.literal(checked ? "[x] " : "[ ] ").append(CustomDefinitionFolders.definitionLabel(
                    entry.definition(), entry.definition().name + " [" + entry.definition().id + "]"));
            g.drawString(font, CustomDefinitionFolders.clipped(font, label, right - left - 24), left + 5, y + 5, 0xFFE4FAF7, false);
        }
        // A narrow proportional scrollbar appears only when the list exceeds the viewport.
        if (visible.size() > rows) {
            int h = bottom - top, thumb = Math.max(8, h * rows / visible.size());
            int y = top + (h - thumb) * scroll / (visible.size() - rows);
            g.fill(right - 5, top, right, bottom, 0xFF30343A); g.fill(right - 5, y, right, y + thumb, 0xFF87CEFA);
        }
        g.drawString(font, selected.size() + " / " + entries.size(), right - 80, 57, 0xFF87CEFA, false);
        super.render(g, mx, my, delta);
        g.drawString(font, font.plainSubstrByWidth(status.getString(), right - left), left, height - 28, 0xFFAAC3C1, false);
        if (my >= height - 30 && my < height - 14) g.renderTooltip(font, status, mx, my);
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        if (busy) return true;
        if (button == 0 && x >= left && x < right && y >= top && y < bottom) {
            var visible = filtered(); int index = scroll + (int)(y - top) / 20;
            if (index < visible.size()) { var entry = visible.get(index); if (!selected.remove(entry)) selected.add(entry); }
            return true;
        }
        return super.mouseClicked(x, y, button);
    }
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (x >= left && x <= right && y >= top && y <= bottom) { scroll -= (int)Math.signum(dy) * 3; return true; }
        return super.mouseScrolled(x, y, dx, dy);
    }
    @Override public void onClose() { if (!busy) minecraft.setScreen(parent); }

    /** Collect both manifest fields before starting the asynchronous export. */
    private static final class ExportDialog extends CrispScreen {
        private final CustomLibraryScreen parent;
        private EditBox name, id;
        private Button confirm;
        private int left, top, panelWidth;

        private ExportDialog(CustomLibraryScreen parent) {
            super(text("export"));
            this.parent = parent;
        }

        @Override protected void init() {
            panelWidth = Math.min(300, width - 20);
            left = (width - panelWidth) / 2;
            top = (height - 132) / 2;
            name = field(top + 34, "name", name == null ? parent.packageName : name.getValue(), 64);
            id = field(top + 70, "id", id == null ? parent.packageId : id.getValue(), 128);
            confirm = addRenderableWidget(CustomEditorTheme.buttonBuilder(text("export"), b -> {
                parent.export(name.getValue(), id.getValue());
                onClose();
            }).bounds(left + panelWidth - 174, top + 106, 80, 20).build());
            addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable("gui.cancel"), b -> onClose())
                    .bounds(left + panelWidth - 88, top + 106, 80, 20).build());
            name.setResponder(value -> updateConfirm());
            id.setResponder(value -> updateConfirm());
            updateConfirm();
            setInitialFocus(name);
        }

        private EditBox field(int y, String label, String value, int limit) {
            var field = new EditBox(font, left + 10, y, panelWidth - 20, 19, text(label));
            field.setMaxLength(limit);
            field.setValue(value);
            return addRenderableWidget(field);
        }

        private void updateConfirm() {
            confirm.active = CustomLibraryPackages.validName(name.getValue()) && CustomLibraryPackages.validId(id.getValue());
        }

        @Override public void render(GuiGraphics g, int mx, int my, float delta) {
            renderBackground(g, mx, my, delta);
            CustomEditorTheme.panel(g, left, top, panelWidth, 132);
            g.drawString(font, title, left + 10, top + 8, 0xFF87CEFA, false);
            g.drawString(font, text("name"), left + 10, top + 23, 0xFFAAC3C1, false);
            g.drawString(font, text("id"), left + 10, top + 59, 0xFFAAC3C1, false);
            if (!name.getValue().isEmpty() && !CustomLibraryPackages.validName(name.getValue()))
                g.drawString(font, CustomDefinitionFolders.clipped(font, text("invalid_name"), panelWidth - 20),
                        left + 10, top + 92, 0xFFFF9696, false);
            super.render(g, mx, my, delta);
        }

        @Override public void onClose() { minecraft.setScreen(parent); }
    }
}
