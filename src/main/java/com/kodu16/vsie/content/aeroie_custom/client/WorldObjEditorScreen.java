package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.export.client.RegionObjExporter;
import com.kodu16.vsie.content.worldobj.WorldObjBlockEntity;
import com.kodu16.vsie.content.worldobj.WorldObjPackets;
import com.kodu16.vsie.content.worldobj.WorldObjTransform;
import com.kodu16.vsie.content.worldobj.WorldObjBone;
import com.kodu16.vsie.content.worldobj.WorldObjGizmo;
import com.kodu16.vsie.content.aeroie_custom.CustomDeviceDefinition;
import com.kodu16.vsie.foundation.client.CrispScreen;
import com.kodu16.vsie.registries.ModNetworking;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import java.io.IOException;
import java.util.Locale;

/** Photon-style scene/inspector split with coalesced live edits and a cached five-block context. */
public final class WorldObjEditorScreen extends CrispScreen {
    private static final String[] GROUPS = {"pivot", "scale", "translation", "rotation"};
    private final WorldObjBlockEntity block;
    private final EditBox[] fields = new EditBox[12];
    private WorldObjTransform edited, sent;
    private WorldObjClient.Visual context;
    private RegionObjExporter.PreviewExport contextSource;
    private long sourceFingerprint;
    private final java.util.List<net.minecraft.world.level.block.entity.BlockEntity> neighbors = new java.util.ArrayList<>();
    private final java.util.Set<net.minecraft.core.BlockPos> failedNeighbors = new java.util.HashSet<>();
    private Component status = Component.translatable("screen.vsie.world_obj.live");
    private int panelX, right, bottom, ticks;
    private float yaw = 35, pitch = 25, zoom = 12, panX, panY;
    private boolean initializing, invalid;
    private int dragging = -1;
    private int activeAxis = -1;
    private boolean pivotMode;
    private WorldObjGizmo.Projection dragProjection;
    private java.util.UUID selected;
    private int firstBone, knownBones, sourceType;
    private int sceneLeft = 142;
    private static final java.util.List<String> SOURCE_TYPES = java.util.List.of("components", "turret", "weapon", "thruster", "decoration");

    public WorldObjEditorScreen(WorldObjBlockEntity block) {
        super(Component.translatable("screen.vsie.world_obj"));
        this.block = block; selected = block.bones().getFirst().id(); edited = block.bones().getFirst().transform(); sent = edited;
        knownBones = block.bones().size();
    }

    @Override protected void init() {
        activeAxis = -1; dragging = -1; dragProjection = null;
        panelX = width - 196; right = panelX - 8; bottom = height - 32;
        // Keep a valid viewport at Minecraft's minimum GUI resolution as well as large windows.
        sceneLeft = width < 460 ? 90 : 142;
        initializing = true;
        float[] values = edited.values();
        for (int i = 0; i < 12; i++) {
            EditBox field = new CustomEditorEditBox(font, panelX + 10 + (i % 3) * 59, 49 + (i / 3) * 38, 53, 18, Component.empty());
            field.setMaxLength(14); field.setValue(format(values[i])); field.setResponder(ignored -> changed());
            fields[i] = addRenderableWidget(field);
        }
        initializing = false;
        addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable("screen.vsie.world_obj.add"), b -> addPart())
                .bounds(8, height - 80, sceneLeft - 16, 20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable("screen.vsie.world_obj.source", SOURCE_TYPES.get(sourceType)), b -> {
            sourceType = (sourceType + 1) % SOURCE_TYPES.size();
            b.setMessage(Component.translatable("screen.vsie.world_obj.source", SOURCE_TYPES.get(sourceType)));
        }).bounds(8, height - 56, sceneLeft - 16, 20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable("screen.vsie.world_obj.delete"), b -> {
            apply(); ModNetworking.sendToServer(new WorldObjPackets.Edit(block.getBlockPos(), block.assetId(), selected, edited, true));
        }).bounds(8, height - 32, sceneLeft - 16, 20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable("screen.vsie.world_obj.center"), b -> centerPivot())
                .bounds(panelX + 8, height - 58, 87, 20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable("screen.vsie.world_obj.reset"), b -> fill(WorldObjTransform.identity()))
                .bounds(panelX + 100, height - 58, 87, 20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable("gui.done"), b -> onClose())
                .bounds(panelX + 8, height - 31, 179, 20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable("screen.vsie.world_obj.refresh"), b -> refreshContext())
                .bounds(sceneLeft, 8, 94, 18).build());
        // Reuse the custom editor's position/pivot modes and translated labels.
        addRenderableWidget(CustomEditorTheme.buttonBuilder(gizmoModeLabel(), b -> {
            pivotMode = !pivotMode; activeAxis = -1; dragProjection = null; b.setMessage(gizmoModeLabel());
        }).bounds(panelX + 8, 8, 179, 18).build());
        if (contextSource == null) {
            zoom = Math.min(18, Math.max(1, Math.min(right - sceneLeft - 8, bottom - 36) / (float) (Math.max(block.width(), Math.max(block.height(), block.depth())) + 10)));
            refreshContext();
        } else if (context == null) {
            try { context = WorldObjClient.context(contextSource); }
            catch (IOException e) { status = Component.translatable("screen.vsie.world_obj.context_failed", e.getMessage()); }
        }
    }

    private void addPart() {
        apply(); String type = SOURCE_TYPES.get(sourceType);
        minecraft.setScreen(new CustomDeviceAssetPackageScreen(type, part -> {
            try { WorldObjPartImporter.add(block, type, part); }
            catch (IOException | RuntimeException e) { status = Component.translatable("message.vsie.world_obj.failed", e.getMessage()); }
        }, this));
    }

    private WorldObjBone bone() { return block.bones().stream().filter(b -> b.id().equals(selected)).findFirst().orElse(block.bones().getFirst()); }
    private void select(WorldObjBone bone) {
        activeAxis = -1; dragging = -1; dragProjection = null;
        apply(); selected = bone.id(); edited = bone.transform(); sent = edited; fill(edited);
    }

    private void refreshContext() {
        if (context != null) { context.close(); context = null; }
        neighbors.clear(); failedNeighbors.clear();
        try {
            if (Minecraft.getInstance().level == null) return;
            // Background bounds follow the original selection, not the separately chosen anchor.
            contextSource = RegionObjExporter.captureContext(Minecraft.getInstance().level, block.sourceOrigin(), block.width(), block.height(), block.depth(),
                    com.kodu16.vsie.content.worldobj.WorldObjSpace.id(Minecraft.getInstance().level, block.getBlockPos()));
            context = WorldObjClient.context(contextSource);
            var level = Minecraft.getInstance().level;
            var anchor = block.getBlockPos();
            var space = com.kodu16.vsie.content.worldobj.WorldObjSpace.id(level, anchor);
            var origin = block.sourceOrigin();
            for (var pos : net.minecraft.core.BlockPos.betweenClosed(origin.offset(-5, -5, -5),
                    origin.offset(block.width() + 4, block.height() + 4, block.depth() + 4))) {
                if (pos.equals(anchor) || !com.kodu16.vsie.content.worldobj.WorldObjSpace.loaded(level, pos)
                        || !java.util.Objects.equals(space, com.kodu16.vsie.content.worldobj.WorldObjSpace.id(level, pos))) continue;
                var actual = level.getBlockEntity(pos);
                if (actual != null && !(actual instanceof WorldObjBlockEntity)) {
                    // Copies retain inventories/model data for visual fidelity but never tick or join the world.
                    var copy = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(pos.immutable(), actual.getBlockState(),
                            actual.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
                    if (copy != null) { copy.setLevel(level); neighbors.add(copy); }
                }
            }
            status = Component.translatable("screen.vsie.world_obj.live");
            sourceFingerprint = sourceFingerprint();
        } catch (IOException | RuntimeException e) {
            status = Component.translatable("screen.vsie.world_obj.context_failed", e.getMessage());
        }
    }

    private void centerPivot() {
        float[] v = edited.values(), b = bone().bounds();
        v[0] = (b[0] + b[3]) / 2; v[1] = (b[1] + b[4]) / 2; v[2] = (b[2] + b[5]) / 2;
        fill(WorldObjTransform.from(v));
    }

    /** Rebuild stale capture-time backgrounds once the converted source blocks reach the client. */
    private long sourceFingerprint() {
        long hash = com.kodu16.vsie.content.worldobj.WorldObjAsset.HASH_SEED;
        var level = Minecraft.getInstance().level;
        if (level == null) return hash;
        var origin = block.sourceOrigin();
        for (var pos : net.minecraft.core.BlockPos.betweenClosed(origin,
                origin.offset(block.width() - 1, block.height() - 1, block.depth() - 1)))
            hash = com.kodu16.vsie.content.worldobj.WorldObjAsset.appendState(hash,
                    net.minecraft.world.level.block.Block.getId(level.getBlockState(pos)));
        return hash;
    }

    private void fill(WorldObjTransform value) {
        initializing = true;
        float[] values = value.values();
        for (int i = 0; i < fields.length; i++) fields[i].setValue(format(values[i]));
        initializing = false; changed();
    }

    private void changed() {
        if (initializing) return;
        try {
            float[] values = new float[12];
            for (int i = 0; i < fields.length; i++) values[i] = Float.parseFloat(fields[i].getValue());
            edited = WorldObjTransform.from(values); block.setBoneTransform(selected, edited, true); invalid = false;
            status = Component.translatable("screen.vsie.world_obj.live");
        } catch (IllegalArgumentException e) {
            invalid = true; status = Component.translatable("screen.vsie.world_obj.invalid");
        }
    }

    @Override public void tick() {
        if (minecraft == null || minecraft.level == null || minecraft.level.getBlockEntity(block.getBlockPos()) != block) {
            onClose(); return;
        }
        int count = block.bones().size(); boolean added = count > knownBones; knownBones = count;
        if (added) select(block.bones().getLast());
        else if (block.bones().stream().noneMatch(b -> b.id().equals(selected))) select(block.bones().getFirst());
        // Immediate local preview, with no more than one authoritative update every three ticks.
        if (++ticks % 3 == 0) apply();
        if (ticks % 5 == 0 && sourceFingerprint != sourceFingerprint()) refreshContext();
    }

    private void apply() {
        if (minecraft != null && minecraft.getConnection() != null && !invalid && !edited.equals(sent) && block.assetId() != null) {
            ModNetworking.sendToServer(new WorldObjPackets.Edit(block.getBlockPos(), block.assetId(), selected, edited, false));
            sent = edited;
        }
    }

    @Override public void removed() {
        apply();
        if (context != null) { context.close(); context = null; }
    }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xEE252A30);
        g.fill(sceneLeft, 30, right, bottom, 0xFF303841);
        // Local structures share the custom editor's material without changing scene rendering.
        CustomEditorTheme.panel(g, 8, 30, sceneLeft - 16, height - 115);
        CustomEditorTheme.panel(g, panelX, 30, width - 6 - panelX, height - 36);
        drawScene(g);
        drawGizmo(g);
        g.drawString(font, title, 8, 12, 0xFFE4FAF7, false);
        int visible = Math.max(1, (height - 123) / 20);
        firstBone = Math.clamp(firstBone, 0, Math.max(0, block.bones().size() - visible));
        for (int row = 0; row < visible && firstBone + row < block.bones().size(); row++) {
            WorldObjBone bone = block.bones().get(firstBone + row); int y = 38 + row * 20;
            // Every entry has identical indentation; no groups or parent-child tree can be created.
            if (bone.id().equals(selected)) g.fill(10, y - 2, sceneLeft - 10, y + 16, 0xFF626C79);
            g.drawString(font, font.plainSubstrByWidth(bone.name(), sceneLeft - 30), 14, y + 3, 0xFFE4FAF7, false);
        }
        for (int group = 0; group < 4; group++)
            g.drawString(font, Component.translatable("screen.vsie.world_obj." + GROUPS[group]), panelX + 10, 36 + group * 38, 0xFFAACCCC, false);
        for (int axis = 0; axis < 3; axis++) g.drawString(font, "XYZ".substring(axis, axis + 1), panelX + 46 + axis * 59, 36,
                new int[]{0xFFFF7777, 0xFF77FF88, 0xFF7799FF}[axis], false);
        g.drawString(font, font.plainSubstrByWidth(status.getString(), Math.max(1, right - sceneLeft)), sceneLeft, height - 24, invalid ? 0xFFFF5555 : 0xFFAACCCC, false);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void drawScene(GuiGraphics g) {
        // Like Photon's SceneView, context is cached independently of the edited object transform.
        g.enableScissor(sceneLeft, 30, right, bottom); g.flush();
        RenderSystem.depthMask(true); RenderSystem.clear(256, Minecraft.ON_OSX); RenderSystem.enableDepthTest();
        var stack = g.pose(); stack.pushPose();
        try {
            stack.translate((sceneLeft + right) / 2F + panX, (30 + bottom) / 2F + panY, 300);
            stack.scale(zoom, -zoom, zoom);
            stack.mulPose(Axis.XP.rotationDegrees(pitch)); stack.mulPose(Axis.YP.rotationDegrees(yaw));
            stack.translate(-block.sourceOffset().getX() - block.width() / 2F,
                    -block.sourceOffset().getY() - block.height() / 2F, -block.sourceOffset().getZ() - block.depth() / 2F);
            if (context != null && contextSource != null) {
                stack.pushPose();
                var offset = contextSource.min().subtract(block.getBlockPos());
                stack.translate(offset.getX(), offset.getY(), offset.getZ());
                context.renderPreview(stack, g.bufferSource()); stack.popPose();
            }
            renderNeighbors(g);
            block.setBoneTransform(selected, edited, true);
            WorldObjClient.renderPreview(block, stack, g.bufferSource());
            stack.pushPose(); stack.mulPose(edited.matrix());
            LevelRenderer.renderLineBox(stack, g.bufferSource().getBuffer(RenderType.lines()),
                    new AABB(bone().bounds()[0], bone().bounds()[1], bone().bounds()[2], bone().bounds()[3], bone().bounds()[4], bone().bounds()[5]), 0.5F, 0.8F, 1, 1);
            stack.popPose();
        } finally {
            // GuiGraphics.flush disables depth during submission; the scene must retain its depth test.
            stack.popPose(); g.bufferSource().endBatch(); RenderSystem.clear(256, Minecraft.ON_OSX);
            RenderSystem.disableDepthTest(); g.disableScissor();
        }
    }

    private Component gizmoModeLabel() {
        return Component.translatable("screen.vsie.custom_turret_editor." + (pivotMode ? "adjust_pivot" : "adjust_position"));
    }

    private WorldObjGizmo.Projection projectGizmo() {
        return WorldObjGizmo.project(edited, pivotMode, pitch, yaw, zoom,
                (sceneLeft + right) / 2F + panX, (30 + bottom) / 2F + panY,
                block.sourceOffset().getX() + block.width() / 2F,
                block.sourceOffset().getY() + block.height() / 2F, block.sourceOffset().getZ() + block.depth() / 2F);
    }

    /** Screen-space handles stay visible through the context, like AeroIE_custom's gizmo. */
    private void drawGizmo(GuiGraphics g) {
        var projection = projectGizmo();
        int[] colors = {0xFFFF7777, 0xFF77FF88, 0xFF7799FF};
        g.enableScissor(sceneLeft, 30, right, bottom);
        g.flush(); RenderSystem.disableDepthTest();
        for (int axis = 0; axis < 3; axis++) {
            var start = projection.origin(); var end = projection.ends()[axis];
            int color = activeAxis == axis ? 0xFFFFDD66 : colors[axis];
            CustomEditorGizmoDrawing.line(start, end, color, pivotMode ? 2 : 1);
            if (pivotMode) g.fill((int) end.x - 3, (int) end.y - 3, (int) end.x + 4, (int) end.y + 4, color);
            else CustomEditorGizmoDrawing.arrow(start, end, color);
            g.drawString(font, "XYZ".substring(axis, axis + 1), (int) end.x + 4, (int) end.y - 4, color, false);
        }
        if (pivotMode) g.fill((int) projection.origin().x - 4, (int) projection.origin().y - 4,
                (int) projection.origin().x + 5, (int) projection.origin().y + 5, 0xFFFFDD66);
        g.disableScissor();
    }

    @SuppressWarnings("unchecked")
    private void renderNeighbors(GuiGraphics g) {
        var stack = g.pose();
        // Query every frame so edits, newly loaded anchors and moved geometry appear without a refresh.
        for (var neighbor : WorldObjClient.previewNeighbors(block)) {
            var offset = neighbor.getBlockPos().subtract(block.getBlockPos());
            stack.pushPose(); stack.translate(offset.getX(), offset.getY(), offset.getZ());
            WorldObjClient.renderPreview(neighbor, stack, g.bufferSource()); stack.popPose();
        }
        try (var ignored = new com.kodu16.vsie.content.worldobj.WorldObjPreviewScope()) {
            for (var neighbor : neighbors) {
                if (failedNeighbors.contains(neighbor.getBlockPos())) continue;
                var renderer = (net.minecraft.client.renderer.blockentity.BlockEntityRenderer<net.minecraft.world.level.block.entity.BlockEntity>)
                        Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(neighbor);
                if (renderer == null) continue;
                var offset = neighbor.getBlockPos().subtract(block.getBlockPos());
                stack.pushPose();
                try {
                    stack.translate(offset.getX(), offset.getY(), offset.getZ());
                    renderer.render(neighbor, 0, stack, g.bufferSource(), LightTexture.FULL_BRIGHT,
                            net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
                } catch (RuntimeException e) {
                    // A third-party renderer that rejects a read-only copy cannot crash the whole editor.
                    failedNeighbors.add(neighbor.getBlockPos());
                    status = Component.translatable("screen.vsie.world_obj.context_failed", e.getMessage());
                } finally { stack.popPose(); }
            }
        }
    }

    private boolean inScene(double x, double y) { return x >= sceneLeft && x < right && y >= 30 && y < bottom; }
    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && x >= 8 && x < sceneLeft - 8 && y >= 38 && y < height - 85) {
            int index = firstBone + (int) ((y - 38) / 20);
            if (index < block.bones().size()) { select(block.bones().get(index)); return true; }
        }
        if (inScene(x, y) && (button == 0 || button == 1 || button == 2)) {
            dragging = button;
            if (button == 0 && !invalid) {
                dragProjection = projectGizmo();
                activeAxis = WorldObjGizmo.nearestAxis(dragProjection, (float) x, (float) y);
            }
            return true;
        }
        return super.mouseClicked(x, y, button);
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        boolean handled = dragging == button;
        if (handled) { dragging = -1; activeAxis = -1; dragProjection = null; apply(); }
        return handled || super.mouseReleased(x, y, button);
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button == 0 && dragging == 0 && activeAxis >= 0 && dragProjection != null) {
            try { fill(WorldObjGizmo.drag(edited, pivotMode, activeAxis,
                    WorldObjGizmo.dragAmount(dragProjection, activeAxis, (float) dx, (float) dy))); }
            catch (IllegalArgumentException e) { status = Component.translatable("screen.vsie.world_obj.invalid"); }
            return true;
        }
        // Match custom editor controls: left blank space pans, right drag orbits; middle also pans.
        if (button == 1 && dragging == 1) { yaw += (float) dx * 0.6F; pitch = Math.clamp(pitch + (float) dy * 0.6F, -89, 89); return true; }
        if ((button == 0 && dragging == 0) || (button == 2 && dragging == 2)) { panX += (float) dx; panY += (float) dy; return true; }
        return super.mouseDragged(x, y, button, dx, dy);
    }
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (activeAxis >= 0) return true;
        if (x >= 8 && x < sceneLeft - 8 && y >= 30 && y < height - 85) { firstBone += dy < 0 ? 1 : -1; return true; }
        if (inScene(x, y)) { zoom = Math.clamp(zoom * (float) Math.pow(1.1, dy), 0.05F, 128); return true; }
        return super.mouseScrolled(x, y, dx, dy);
    }
    private static String format(float n) { return Float.toString(n); }
}
