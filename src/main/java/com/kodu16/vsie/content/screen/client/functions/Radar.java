package com.kodu16.vsie.content.screen.client.functions;

import com.kodu16.vsie.content.controlseat.functions.WorldMarkerPainter;
import com.kodu16.vsie.content.controlseat.functions.ShipRadarContacts;
import com.kodu16.vsie.content.screen.AbstractScreenBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Vector3d;

import java.util.Map;

public class Radar {
    private static final int RADAR_COLOR_NEUTRAL = 0xFF6699FF;
    private static final int RADAR_COLOR_ENEMY = 0xFFFF5555;
    private static final int RADAR_COLOR_ALLY = 0xFF55FF55;
    private static final int RADAR_COLOR_LOCKED_ENEMY = 0xFFFFFF55;
    private static final int RADAR_COLOR_SELF = 0xFF33FFAA;
    private static final float RADAR_SELF_MARKER_HALF_SIZE = 0.02f;
    private static final float RADAR_TARGET_MARKER_HALF_SIZE = 0.02f;
    private static final float RADAR_TEXT_SCALE = 0.005f;
    private static final float RADAR_LABEL_OFFSET_Y = 0.05f;
    private static final float SCREEN_HALF_EXTENT = 0.5f;
    private static final String UNNAMED_SUBLEVEL = "[Unnamed Sublevel]";

    // Function: draw a filled square marker on the screen plane.
    public static void drawSquare(PoseStack poseStack, float centerX, float centerY, float halfSize, int argb) {
        float minX = centerX - halfSize;
        float maxX = centerX + halfSize;
        float minY = centerY - halfSize;
        float maxY = centerY + halfSize;

        ScreenShapeRenderer.drawQuad(poseStack.last().pose(), minX, minY, maxX, maxY, argb);
    }

    // Function: render the linked control-seat radar snapshot directly from the screen block entity.
    public static void renderRadar(PoseStack poseStack, AbstractScreenBlockEntity screen, MultiBufferSource bufferSource, Font font) {
        drawSquare(poseStack, 0f, 0f, RADAR_SELF_MARKER_HALF_SIZE, RADAR_COLOR_SELF);

        Map<String, Object> shipsData = screen.getRadarShipsData();
        if (shipsData == null || shipsData.isEmpty()) {
            return;
        }

        Vector3d seatWorldPos = screen.getRadarControlSeatWorldPos();
        // Fit every received contact while retaining a useful minimum range for close formations.
        double radarRange = ShipRadarContacts.screenRange(shipsData, seatWorldPos);
        for (Map.Entry<String, Object> entry : shipsData.entrySet()) {
            if (!(entry.getValue() instanceof Map<?, ?> rawMap)) {
                continue;
            }

            @SuppressWarnings("unchecked")
            Map<String, Object> shipData = (Map<String, Object>) rawMap;
            var position = ShipRadarContacts.snapshotPosition(shipData);
            if (position == null) continue;
            double shipX = position.x;
            double shipZ = position.z;
            double dx = shipX - seatWorldPos.x;
            double dz = shipZ - seatWorldPos.z;
            var point = ShipRadarContacts.project(dx, dz, radarRange, SCREEN_HALF_EXTENT - RADAR_TARGET_MARKER_HALF_SIZE);
            float px = (float) point.x();
            float py = (float) point.y();
            if (!isInsideScreenPlane(px, py)) {
                continue;
            }
            String slug = stringValue(shipData.get("slug"));
            int radarColor = com.kodu16.vsie.foundation.EnemyWreckState.isWreck(shipData)
                    ? com.kodu16.vsie.foundation.EnemyWreckState.COLOR : radarColor(screen, slug);

            drawSquare(poseStack, px, py, RADAR_TARGET_MARKER_HALF_SIZE, radarColor);
            // Radar uses the same compact rows as the world HUD, including actual 3D distance.
            var spawnerLabel = com.kodu16.vsie.integration.spawner.SpawnerShipLabel.from(shipData);
            if (spawnerLabel == null) {
                renderShipLabel(poseStack, bufferSource, font, displayName(slug), px, py + RADAR_LABEL_OFFSET_Y, radarColor);
            } else {
                double dy = toDouble(shipData.get("y")) - seatWorldPos.y;
                double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
                float rowY = py + RADAR_LABEL_OFFSET_Y;
                for (String row : spawnerLabel.lines(distance, slug)) {
                    renderShipLabel(poseStack, bufferSource, font, row, px, rowY, radarColor);
                    rowY += (font.lineHeight + 2) * RADAR_TEXT_SCALE;
                }
            }
        }
    }

    // Function: keep radar colors consistent with the control-seat HUD target rules.
    private static int radarColor(AbstractScreenBlockEntity screen, String slug) {
        int priority = WorldMarkerPainter.getPriority(screen.getRadarEnemy(), screen.getRadarAlly(), slug);
        if (!slug.isEmpty() && slug.equals(screen.getRadarLockedEnemySlug()) && priority == 1) {
            return RADAR_COLOR_LOCKED_ENEMY;
        }
        if (priority == 1) {
            return RADAR_COLOR_ENEMY;
        }
        if (priority == 2) {
            return RADAR_COLOR_ALLY;
        }
        return RADAR_COLOR_NEUTRAL;
    }

    private static boolean isInsideScreenPlane(float x, float y) {
        return Math.abs(x) <= SCREEN_HALF_EXTENT && Math.abs(y) <= SCREEN_HALF_EXTENT;
    }

    // Function: draw a compact label below each radar point using the same font scale as server-info mode.
    private static void renderShipLabel(PoseStack poseStack, MultiBufferSource bufferSource, Font font, String label, float centerX, float centerY, int color) {
        poseStack.pushPose();
        poseStack.translate(centerX, centerY, 0.0f);
        poseStack.scale(RADAR_TEXT_SCALE, RADAR_TEXT_SCALE, RADAR_TEXT_SCALE);
        float drawX = -font.width(label) / 2f;
        font.drawInBatch(
                label,
                drawX,
                0f,
                color,
                false,
                poseStack.last().pose(),
                bufferSource,
                Font.DisplayMode.SEE_THROUGH,
                0,
                0x00F000F0
        );
        poseStack.popPose();
    }

    private static String displayName(String slug) {
        return slug == null || slug.isBlank() ? UNNAMED_SUBLEVEL : slug;
    }

    private static String stringValue(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static double toDouble(Object value) {
        return value instanceof Number number ? number.doubleValue() : 0.0D;
    }
}
