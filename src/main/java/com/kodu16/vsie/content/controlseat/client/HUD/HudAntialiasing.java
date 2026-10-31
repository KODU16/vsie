package com.kodu16.vsie.content.controlseat.client.HUD;

import com.mojang.blaze3d.vertex.BufferBuilder;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Coverage fringes for HUD geometry; callers convert physical pixel widths into GUI coordinates. */
public final class HudAntialiasing {
    private HudAntialiasing() { }

    public static void line(BufferBuilder buffer, Matrix4f matrix, Vector3f from, Vector3f to,
                            float thickness, float feather, int color) {
        Vector3f a = matrix.transformPosition(new Vector3f(from));
        Vector3f b = matrix.transformPosition(new Vector3f(to));
        float dx = b.x - a.x, dy = b.y - a.y;
        float length = (float) Math.hypot(dx, dy);
        if (length < 1E-6f || thickness <= 0) return;
        dx /= length;
        dy /= length;
        float edge = Math.min(feather, Math.min(thickness, length));
        float half = thickness * 0.5f, fade = edge * 0.5f;
        // A 3x3 coverage grid also fades the end caps, avoiding square stair steps at arrow tips.
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                int c00 = coverage(color, col == 0 || row == 0 ? 0 : 1);
                int c10 = coverage(color, col == 2 || row == 0 ? 0 : 1);
                int c11 = coverage(color, col == 2 || row == 2 ? 0 : 1);
                int c01 = coverage(color, col == 0 || row == 2 ? 0 : 1);
                float x0 = across(col, half, fade), x1 = across(col + 1, half, fade);
                float y0 = along(row, length, fade), y1 = along(row + 1, length, fade);
                lineVertex(buffer, a, b, dx, dy, length, x0, y0, c00);
                lineVertex(buffer, a, b, dx, dy, length, x1, y0, c10);
                lineVertex(buffer, a, b, dx, dy, length, x1, y1, c11);
                lineVertex(buffer, a, b, dx, dy, length, x0, y1, c01);
            }
        }
    }

    private static float across(int index, float half, float fade) {
        return switch (index) {
            case 0 -> -half - fade;
            case 1 -> -half + fade;
            case 2 -> half - fade;
            default -> half + fade;
        };
    }

    private static float along(int index, float length, float fade) {
        return switch (index) {
            case 0 -> -fade;
            case 1 -> fade;
            case 2 -> length - fade;
            default -> length + fade;
        };
    }

    private static void lineVertex(BufferBuilder buffer, Vector3f a, Vector3f b, float dx, float dy,
                                   float length, float across, float along, int color) {
        float z = a.z + (b.z - a.z) * Math.max(0, Math.min(1, along / length));
        buffer.addVertex(a.x + dx * along - dy * across, a.y + dy * along + dx * across, z).setColor(color);
    }

    public static void arc(BufferBuilder buffer, Matrix4f matrix, float cx, float cy, float radius,
                           float thickness, double start, double end, float feather, int color) {
        float edge = Math.min(feather, thickness);
        float inner = Math.max(0, radius - thickness);
        double cap = Math.min((end - start) * 0.25, edge / (2 * radius));
        // Bound chord error to 0.12 physical pixels instead of spending vertices on fixed tiny segments.
        double step = 2 * Math.acos(Math.max(-1, Math.min(1, 1 - 0.096 * feather / radius)));
        int segments = Math.max(4, Math.min(256, (int) Math.ceil((end - start) / step)));
        arcSlice(buffer, matrix, cx, cy, inner, radius, edge, start - cap, start + cap, 0, 1, color);
        double previous = start + cap;
        for (int i = 1; i <= segments; i++) {
            double angle = start + cap + (end - start - 2 * cap) * i / segments;
            arcSlice(buffer, matrix, cx, cy, inner, radius, edge, previous, angle, 1, 1, color);
            previous = angle;
        }
        arcSlice(buffer, matrix, cx, cy, inner, radius, edge, end - cap, end + cap, 1, 0, color);
    }

    private static void arcSlice(BufferBuilder buffer, Matrix4f matrix, float cx, float cy,
                                 float inner, float outer, float edge,
                                 double start, double end, float startAlpha, float endAlpha, int color) {
        float c0 = (float) Math.cos(start), s0 = (float) Math.sin(start);
        float c1 = (float) Math.cos(end), s1 = (float) Math.sin(end);
        for (int band = 0; band < 3; band++) {
            float r0 = band == 0 ? Math.max(0, inner - edge * 0.5f)
                    : band == 1 ? inner + edge * 0.5f : outer - edge * 0.5f;
            float r1 = band == 0 ? inner + edge * 0.5f
                    : band == 1 ? outer - edge * 0.5f : outer + edge * 0.5f;
            float innerAlpha = band == 0 ? 0 : 1, outerAlpha = band == 2 ? 0 : 1;
            buffer.addVertex(matrix, cx + r0 * c0, cy + r0 * s0, 0)
                    .setColor(coverage(color, innerAlpha * startAlpha));
            buffer.addVertex(matrix, cx + r1 * c0, cy + r1 * s0, 0)
                    .setColor(coverage(color, outerAlpha * startAlpha));
            buffer.addVertex(matrix, cx + r1 * c1, cy + r1 * s1, 0)
                    .setColor(coverage(color, outerAlpha * endAlpha));
            buffer.addVertex(matrix, cx + r0 * c1, cy + r0 * s1, 0)
                    .setColor(coverage(color, innerAlpha * endAlpha));
        }
    }

    private static int coverage(int color, float opacity) {
        // Preserve RGB in transparent vertices so interpolation fades coverage without adding a dark outline.
        return (color & 0x00FFFFFF) | (Math.round((color >>> 24) * opacity) << 24);
    }
}
