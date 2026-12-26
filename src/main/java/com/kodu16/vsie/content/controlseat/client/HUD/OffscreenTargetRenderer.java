package com.kodu16.vsie.content.controlseat.client.HUD;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/** Camera-fixed, crossed-fin target pointer with the same label rows as the world marker. */
public final class OffscreenTargetRenderer {
    private static final int BRIGHT = 0xFFBBFF88;
    private static final int DIM = 0xB070C654;
    private static final int INFO_COLUMN_WIDTH = 80;
    private OffscreenTargetRenderer() { }

    public static void render(GuiGraphics graphics, TargetIndicatorLayout.Placement placement,
                              Vector3f viewDirection, List<Component> rows) {
        render(graphics, placement, viewDirection, rows, false);
    }

    public static void render(GuiGraphics graphics, TargetIndicatorLayout.Placement placement,
                              Vector3f viewDirection, List<Component> rows, boolean wreck) {
        var mc = Minecraft.getInstance();
        // Offscreen tracking carries the same wreck state as the onscreen frame and labels.
        int bright = wreck ? com.kodu16.vsie.foundation.EnemyWreckState.COLOR : BRIGHT;
        int dim = wreck ? 0xB0999999 : DIM;
        int width = graphics.guiWidth(), height = graphics.guiHeight();
        // Scale the model, text and their offsets together to keep a stable compact layout.
        float scale = TargetIndicatorLayout.modelScale(width, height);
        Matrix4f arrow = new Matrix4f(graphics.pose().last().pose())
                .translate((float) placement.x(), (float) placement.y(), 0)
                // Orient the actual 3-D model toward the target, including pitch and rear-facing depth.
                .rotate(TargetIndicatorLayout.orientation(viewDirection))
                .scale(scale).rotateY((float) Math.toRadians(35));
        graphics.flush();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        try {
            BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            // Two perpendicular dart planes meet along their long axis, giving an actual cross-shaped section.
            Vector3f tip = new Vector3f(0, -TargetIndicatorLayout.MODEL_LENGTH, 0), notch = new Vector3f(0, -5, 0);
            fin(buffer, arrow, tip, new Vector3f(6, 0, 0), notch, new Vector3f(-6, 0, 0), bright);
            fin(buffer, arrow, tip, new Vector3f(0, 0, 6), notch, new Vector3f(0, 0, -6), dim);
            line(buffer, arrow, new Vector3f(), tip, bright);
            BufferUploader.drawWithShader(buffer.buildOrThrow());
        } finally {
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
        }
        // Attach TGT to the projected middle of the actual model, rather than the information column.
        if (!rows.isEmpty()) {
            Vector3f tag = new Vector3f(viewDirection).mul(23 * scale)
                    .add((float) placement.x(), (float) placement.y(), 0);
            graphics.pose().pushPose();
            try {
                graphics.pose().translate(tag.x, tag.y, 0);
                graphics.pose().scale(scale, scale, 1);
                graphics.drawString(mc.font, rows.getFirst(), -mc.font.width(rows.getFirst()) / 2,
                        -mc.font.lineHeight / 2, 0xFFFFFFFF, true);
            } finally {
                graphics.pose().popPose();
            }
        }
        // Fixed offsets from the tail: changing bearing, name width or row count never flips or recenters the labels.
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(placement.x(), placement.y(), 0);
            graphics.pose().scale(scale, scale, 1);
            int y = 6;
            for (int row = 1; row < rows.size(); row++) {
                // A narrow column wraps long names too, without combining separate information fields.
                for (var line : mc.font.split(rows.get(row), INFO_COLUMN_WIDTH)) {
                    graphics.drawString(mc.font, line, 10, y, 0xFFFFFFFF, true);
                    y += mc.font.lineHeight + 1;
                }
            }
        } finally {
            graphics.pose().popPose();
        }
    }

    private static void fin(BufferBuilder buffer, Matrix4f matrix, Vector3f tip, Vector3f a,
                            Vector3f notch, Vector3f b, int color) {
        line(buffer, matrix, tip, a, color);
        line(buffer, matrix, a, notch, color);
        line(buffer, matrix, notch, b, color);
        line(buffer, matrix, b, tip, color);
    }

    private static void line(BufferBuilder buffer, Matrix4f matrix, Vector3f from, Vector3f to, int color) {
        // Smooth after model rotation, using a narrow physical-pixel fringe rather than extra render passes.
        float feather = (float) (1.25 / Minecraft.getInstance().getWindow().getGuiScale());
        HudAntialiasing.line(buffer, matrix, from, to, 1.1f * TargetIndicatorLayout.MODEL_SCALE, feather, color);
    }
}
