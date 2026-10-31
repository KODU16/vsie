package com.kodu16.vsie.content.aeroie_custom.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Vector2f;

/** Shared constant-cost screen-space handles for both custom and save-local editors. */
final class CustomEditorGizmoDrawing {
    private CustomEditorGizmoDrawing() { }

    static void line(Vector2f start, Vector2f end, int argb, float width) {
        Vector2f direction = new Vector2f(end).sub(start);
        if (direction.lengthSquared() < 0.001F) return;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        direction.normalize().mul(width * 0.5F);
        Vector2f side = new Vector2f(-direction.y, direction.x);
        var buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        buffer.addVertex(start.x + side.x, start.y + side.y, 300).setColor(argb);
        buffer.addVertex(start.x - side.x, start.y - side.y, 300).setColor(argb);
        buffer.addVertex(end.x - side.x, end.y - side.y, 300).setColor(argb);
        buffer.addVertex(end.x + side.x, end.y + side.y, 300).setColor(argb);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }

    static void arrow(Vector2f start, Vector2f end, int color) {
        Vector2f direction = new Vector2f(end).sub(start);
        if (direction.lengthSquared() < 0.001F) return;
        direction.normalize(); Vector2f side = new Vector2f(-direction.y, direction.x);
        line(end, new Vector2f(end).sub(new Vector2f(direction).mul(7)).add(new Vector2f(side).mul(3)), color, 1);
        line(end, new Vector2f(end).sub(new Vector2f(direction).mul(7)).sub(new Vector2f(side).mul(3)), color, 1);
    }
}
