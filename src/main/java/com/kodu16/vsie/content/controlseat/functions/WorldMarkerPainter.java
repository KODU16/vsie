package com.kodu16.vsie.content.controlseat.functions;

import com.kodu16.vsie.content.controlseat.client.ControlSeatClientData;
import com.kodu16.vsie.content.controlseat.client.HUD.HudFrameProjection;
import com.kodu16.vsie.content.controlseat.client.HUD.HudProjection;
import com.kodu16.vsie.content.controlseat.client.HUD.OffscreenTargetRenderer;
import com.kodu16.vsie.content.controlseat.client.HUD.TargetIndicatorLayout;
import com.kodu16.vsie.content.controlseat.client.Input.ClientDataManager;
import com.kodu16.vsie.content.controlseat.entity.ControlSeatMountEntity;
import com.kodu16.vsie.vsie;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@EventBusSubscriber(value = Dist.CLIENT, modid = vsie.ID, bus = EventBusSubscriber.Bus.GAME)
@SuppressWarnings("removal")
public class WorldMarkerPainter {
    public static final Minecraft mc = Minecraft.getInstance();
    private static final String UNNAMED_SUBLEVEL = "[Unnamed Sublevel]";

    private static final int TEXT_COLOR = 0xFFFFFFFF;
    private static final int WRECK_COLOR = com.kodu16.vsie.foundation.EnemyWreckState.COLOR;
    private static final ResourceLocation TARGET_FRAME_TEXTURE = ResourceLocation.fromNamespaceAndPath(vsie.ID, "textures/item/target_frame.png");
    private static final ResourceLocation TARGET_FRAME_ENEMY_TEXTURE = ResourceLocation.fromNamespaceAndPath(vsie.ID, "textures/item/target_frame_enemy.png");
    private static final ResourceLocation TARGET_FRAME_ENEMY_LOCKED_TEXTURE = ResourceLocation.fromNamespaceAndPath(vsie.ID, "textures/item/target_frame_enemy_locked.png");
    private static final ResourceLocation TARGET_FRAME_ALLY_TEXTURE = ResourceLocation.fromNamespaceAndPath(vsie.ID, "textures/item/target_frame_ally.png");

    public static Map<String, Object> shipsData = new HashMap<>();
    public static String enemy = "";
    public static String ally = "";
    public static String lockedenemyslug = "";
    public static Vec3 playerpos = null;
    private static OffscreenMarker offscreenMarker;
    private static List<ScreenMarker> screenMarkers = List.of();
    private static ClientLevel markerWorld;
    @SubscribeEvent
    public static void disconnect(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        // Clear projected markers and old map references before another world can reuse them.
        shipsData = new HashMap<>();
        screenMarkers = List.of();
        offscreenMarker = null;
        markerWorld = null;
        playerpos = null;
        lockedenemyslug = "";
        enemy = "";
        ally = "";
    }

    private record ScreenMarker(Map<String, Object> attr, HudProjection.Point point, double distance) { }

    private record OffscreenMarker(ClientLevel level, String slug, TargetIndicatorLayout.Placement placement,
                                   Vector3f viewDirection, List<Component> rows, boolean wreck) { }

    @SubscribeEvent
    public static void onRenderOffscreenTarget(RenderGuiLayerEvent.Post event) {
        if (!VanillaGuiLayers.HOTBAR.equals(event.getName())) return;
        // Consume exactly one main-world frame, including when the seat or HUD disappears before GUI rendering.
        OffscreenMarker marker = offscreenMarker;
        var visibleMarkers = screenMarkers;
        ClientLevel frameWorld = markerWorld;
        offscreenMarker = null;
        screenMarkers = List.of();
        markerWorld = null;
        if (mc.options.hideGui || mc.screen != null || frameWorld != mc.level
                || !(mc.getCameraEntity() instanceof Player player)
                || !(player.getVehicle() instanceof ControlSeatMountEntity)) return;
        if (!visibleMarkers.isEmpty()) {
            var graphics = event.getGuiGraphics();
            graphics.flush();
            for (var visible : visibleMarkers) renderScreenMarker(graphics, visible);
            // All marker labels share the GUI font batch; never flush once per label or touch the world buffers.
            graphics.flush();
        }
        if (marker != null && marker.level() == mc.level
                && marker.slug().equals(ClientDataManager.getClientData(player).lockedenemyslug))
            OffscreenTargetRenderer.render(event.getGuiGraphics(), marker.placement(), marker.viewDirection(), marker.rows(), marker.wreck());
    }


    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            return;
        }
        if (event.getCamera() != mc.gameRenderer.getMainCamera()) return;
        HudFrameProjection.capture(event);
        offscreenMarker = null;
        screenMarkers = List.of();
        markerWorld = null;
        // Function: these world-space markers are part of the control-seat HUD and should hide with F1.
        if (mc.options.hideGui) {
            return;
        }

        getRenderpos(event.getCamera().getPosition());
        if (playerpos == null) {
            return;
        }
        List<RenderedShipMarker> renderedMarkers = collectRenderedMarkers();
        if (renderedMarkers.isEmpty()) {
            return;
        }
        for (RenderedShipMarker marker : renderedMarkers) {
            if (lockedenemyslug.isEmpty() || !lockedenemyslug.equals(stringValue(marker.attr().get("slug")))) continue;
            Vec3 offset = marker.renderedCenter().subtract(playerpos);
            // Use the actual frame matrices, including FOV, camera roll and view bobbing. Subtract in double precision first.
            Vector4f clip = new Vector4f((float) offset.x, (float) offset.y, (float) offset.z, 1);
            event.getModelViewMatrix().transform(clip);
            Vector3f viewDirection = new Vector3f(clip.x, -clip.y, clip.z);
            if (!viewDirection.isFinite() || viewDirection.lengthSquared() < 1E-12) break;
            viewDirection.normalize();
            event.getProjectionMatrix().transform(clip);
            var placement = TargetIndicatorLayout.place(clip.x, clip.y, clip.w,
                    mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
            if (placement != null) {
                List<Component> rows = new ArrayList<>();
                rows.add(targetTag(marker.attr()));
                rows.addAll(markerLabelRows(marker.attr(), playerpos.distanceTo(marker.renderedCenter()), true));
                offscreenMarker = new OffscreenMarker(mc.level, lockedenemyslug, placement, viewDirection, rows,
                        com.kodu16.vsie.foundation.EnemyWreckState.isWreck(marker.attr()));
            }
            break;
        }
        List<ScreenMarker> projected = new ArrayList<>();
        int width = mc.getWindow().getGuiScaledWidth(), height = mc.getWindow().getGuiScaledHeight();
        for (var marker : renderedMarkers) {
            Vec3 offset = marker.renderedCenter().subtract(playerpos);
            var point = HudProjection.point(new org.joml.Vector3d(offset.x, offset.y, offset.z),
                    event.getModelViewMatrix(), event.getProjectionMatrix(), width, height);
            if (point != null && point.x() >= 0 && point.x() <= width && point.y() >= 0 && point.y() <= height)
                projected.add(new ScreenMarker(marker.attr(), point, offset.length()));
        }
        // Submit icons and labels in GUI space, avoiding world clip planes, fog and mutable world render batches.
        screenMarkers = projected;
        markerWorld = mc.level;
    }


    private static void renderScreenMarker(GuiGraphics graphics, ScreenMarker marker) {
        Map<String, Object> attr = marker.attr();
        String slug = stringValue(attr.get("slug"));
        boolean locked = !slug.isEmpty() && slug.equals(lockedenemyslug);
        float scale = (float) (marker.distance() * marker.point().pixelsPerWorldUnit());
        var pose = graphics.pose();
        pose.pushPose();
        try {
            // Preserve the world billboard's angular size while retaining fractional screen coordinates.
            pose.translate(marker.point().x(), marker.point().y(), 0);
            pose.pushPose();
            try {
                float iconScale = scale * 0.1f / 16;
                pose.scale(iconScale, iconScale, 1);
                // Font batches may clear blending; establish it for each transparent frame texture.
                com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
                if (com.kodu16.vsie.foundation.EnemyWreckState.isWreck(attr)) drawWreckFrame(graphics, locked);
                else graphics.blit(markerTexture(getPriority(enemy, ally, slug), locked), -8, -8, 0, 0, 16, 16, 16, 16);
            } finally {
                pose.popPose();
            }
            float textScale = scale * 0.003f;
            pose.scale(textScale, textScale, 1);
            if (locked) drawMarkerLabel(graphics, targetTag(attr), 6);
            var rows = markerLabelRows(attr, marker.distance(), false);
            for (int row = 0; row < rows.size(); row++) drawMarkerLabel(graphics, rows.get(row), 18 + row * 12);
        } finally {
            pose.popPose();
        }
    }

    private static Component targetTag(Map<String, Object> attributes) {
        return com.kodu16.vsie.foundation.EnemyWreckState.isWreck(attributes)
                ? Component.literal("TGT").withStyle(style -> style.withColor(WRECK_COLOR & 0xFFFFFF))
                : Component.literal("TGT").withStyle(ChatFormatting.RED);
    }

    private static void drawWreckFrame(GuiGraphics graphics, boolean locked) {
        // Use the existing frame footprint with neutral corner brackets, including a longer locked frame.
        int arm = locked ? 6 : 4;
        for (int sideX = 0; sideX < 2; sideX++) for (int sideY = 0; sideY < 2; sideY++) {
            int x = sideX == 0 ? -8 : 7;
            int y = sideY == 0 ? -8 : 7;
            graphics.fill(sideX == 0 ? x : x - arm + 1, y, sideX == 0 ? x + arm : x + 1, y + 1, WRECK_COLOR);
            graphics.fill(x, sideY == 0 ? y : y - arm + 1, x + 1, sideY == 0 ? y + arm : y + 1, WRECK_COLOR);
        }
    }

    private static void drawMarkerLabel(GuiGraphics graphics, Component label, int y) {
        mc.font.drawInBatch(label, -mc.font.width(label) / 2f, y, TEXT_COLOR, false,
                graphics.pose().last().pose(), graphics.bufferSource(), net.minecraft.client.gui.Font.DisplayMode.NORMAL,
                0, net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
    }


    private static List<Component> markerLabelRows(Map<String, Object> attr, double distance, boolean vertical) {
        // Keep the indicator text identical to the existing sublevel information below its target frame.
        String rawSlug = stringValue(attr.get("slug"));
        ChatFormatting nameColor = markerNameColor(getPriority(enemy, ally, rawSlug));
        var spawnerLabel = com.kodu16.vsie.integration.spawner.SpawnerShipLabel.from(attr);
        List<Component> rows = new ArrayList<>();
        if (spawnerLabel != null) {
            var labels = spawnerLabel.lines(distance, rawSlug);
            for (int row = 0; row < labels.size(); row++)
                rows.add(Component.literal(labels.get(row)).withStyle(labels.get(row).endsWith(" m") ? ChatFormatting.WHITE : nameColor));
        } else {
            int index = toInt(attr.get("targetIndex"));
            String name = (index > 0 ? "[" + index + "] " : "") + displayName(rawSlug);
            rows.add(Component.literal(name).withStyle(nameColor));
            // The compact arrow has one status field per row; world markers retain their original status line.
            if (vertical) {
                rows.add(Component.literal(String.format(Locale.ROOT, "Distance %.1f m", distance))
                        .withStyle(ChatFormatting.WHITE));
                rows.add(Component.literal(String.format(Locale.ROOT, "Speed %.1f m/s", toDouble(attr.get("speed"))))
                        .withStyle(ChatFormatting.WHITE));
            } else {
                rows.add(Component.literal(String.format(Locale.ROOT, "Distance %.1f m  Speed %.1f m/s",
                        distance, toDouble(attr.get("speed")))).withStyle(ChatFormatting.WHITE));
            }
        }
        // Wreck distance, model, name and speed all share the same readable light-gray presentation.
        if (com.kodu16.vsie.foundation.EnemyWreckState.isWreck(attr))
            rows.replaceAll(row -> row.copy().withStyle(style -> style.withColor(WRECK_COLOR & 0xFFFFFF)));
        return rows;
    }

    private static void getRenderpos(Vec3 cameraPos) {
        var level = mc.level;
        if (level == null) {
            return;
        }

        if (!(mc.getCameraEntity() instanceof Player player)) {
            shipsData = new HashMap<>();
            enemy = "";
            ally = "";
            lockedenemyslug = "";
            playerpos = null;
            return;
        }

        ControlSeatClientData data = ClientDataManager.getClientData(player);
        if (!(player.getVehicle() instanceof ControlSeatMountEntity mount)) {
            // Function: leaving the control seat must clear stale ship scan markers from the previous seated session.
            data.shipsData = new HashMap<>();
            data.lockedenemyslug = "";
            shipsData = new HashMap<>();
            enemy = "";
            ally = "";
            lockedenemyslug = "";
            playerpos = null;
            return;
        }
        data.bindSeat(mount.getBoundBlockPos());
        shipsData = data.shipsData;
        enemy = data.enemy;
        ally = data.ally;
        lockedenemyslug = data.lockedenemyslug;
        // Function: use the render camera position because it is already partial-tick interpolated.
        playerpos = cameraPos;
    }



    private static ResourceLocation markerTexture(int targetType, boolean lockedEnemy) {
        if (lockedEnemy) {
            return TARGET_FRAME_ENEMY_LOCKED_TEXTURE;
        }
        if (targetType == 1) {
            return TARGET_FRAME_ENEMY_TEXTURE;
        }
        if (targetType == 2) {
            return TARGET_FRAME_ALLY_TEXTURE;
        }
        return TARGET_FRAME_TEXTURE;
    }

    private static ChatFormatting markerNameColor(int targetType) {
        if (targetType == 1) {
            return ChatFormatting.RED;
        }
        if (targetType == 2) {
            return ChatFormatting.GREEN;
        }
        return ChatFormatting.AQUA;
    }



    public static int getPriority(String a, String b, String c) {
        if (c == null || c.isEmpty()) {
            return 0;
        }

        boolean hasEnemy = a != null && !a.isEmpty();
        boolean hasAlly = b != null && !b.isEmpty();
        int posA = hasEnemy ? c.indexOf(a) : -1;
        int posB = hasAlly ? c.indexOf(b) : -1;

        if (posA == -1 && posB == -1) {
            return 0;
        }
        if (posA != -1 && posB == -1) {
            return 1;
        }
        if (posA == -1) {
            return 2;
        }
        return posA < posB ? 1 : 2;
    }

    private static String displayName(String rawSlug) {
        return rawSlug == null || rawSlug.isBlank() ? UNNAMED_SUBLEVEL : rawSlug;
    }

    private static String stringValue(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static int toInt(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }

    private static double toDouble(Object value) {
        return value instanceof Number number ? number.doubleValue() : 0.0D;
    }

    private static List<RenderedShipMarker> collectRenderedMarkers() {
        ClientLevel level = mc.level;
        if (level == null) {
            return Collections.emptyList();
        }

        var container = SubLevelContainer.getContainer(level);
        UUID ownSubLevelId = getMountedSubLevelId(level);
        Map<String, org.joml.Vector3d> renderedCenters = new HashMap<>();
        if (container != null) for (ClientSubLevel subLevel : container.getAllSubLevels()) {
            if (subLevel == null || subLevel.isRemoved()) {
                continue;
            }

            String entryKey = stableShipKey(subLevel);
            if (entryKey == null) {
                continue;
            }

            Vec3 renderedCenter = resolveRenderedSubLevelCenter(subLevel);
            if (renderedCenter == null) {
                continue;
            }
            renderedCenters.put(entryKey, new org.joml.Vector3d(renderedCenter.x, renderedCenter.y, renderedCenter.z));
        }
        List<RenderedShipMarker> renderedMarkers = new ArrayList<>();
        for (var contact : ShipRadarContacts.resolve(shipsData, renderedCenters,
                ownSubLevelId == null ? null : ownSubLevelId.toString(), level.dimension().location().toString())) {
            var center = contact.center();
            renderedMarkers.add(new RenderedShipMarker(contact.attributes(), new Vec3(center.x, center.y, center.z)));
        }
        return renderedMarkers;
    }

    // Shared by transient mass labels so every ship annotation follows the same interpolated bounding-box center.
    public static Vec3 resolveRenderedSubLevelCenter(ClientSubLevel subLevel) {
        BoundingBox3ic bounds = subLevel.getPlot().getBoundingBox();
        if (bounds == null || bounds.volume() <= 0) {
            return null;
        }

        Vec3 localCenter = new Vec3(
                (bounds.minX() + bounds.maxX() + 1.0D) * 0.5D,
                (bounds.minY() + bounds.maxY() + 1.0D) * 0.5D,
                (bounds.minZ() + bounds.maxZ() + 1.0D) * 0.5D
        );
        // Function: marker icons must use the same partial-tick render pose as Sable's visible ship model.
        return subLevel.renderPose().transformPosition(localCenter);
    }

    private static UUID getMountedSubLevelId(ClientLevel level) {
        if (mc.player == null || !(mc.player.getVehicle() instanceof ControlSeatMountEntity mount)) {
            return null;
        }

        var ownSubLevel = com.kodu16.vsie.foundation.ServerShipUtils.getSubLevelAtBlockPos(level, mount.getBoundBlockPos());
        return ownSubLevel == null ? null : ownSubLevel.getUniqueId();
    }

    private static String stableShipKey(ClientSubLevel subLevel) {
        UUID uuid = subLevel.getUniqueId();
        return uuid == null ? null : uuid.toString();
    }

    private record RenderedShipMarker(Map<String, Object> attr, Vec3 renderedCenter) {
    }
}
