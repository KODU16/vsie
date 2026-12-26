package com.kodu16.vsie.content.misc.enemy_cannon.client;

import com.kodu16.vsie.content.misc.enemy_cannon.EnemyCannonTrailPolicy;
import com.kodu16.vsie.content.thruster.client.trailflame.EnemyTrailVisibility;
import com.kodu16.vsie.content.thruster.client.trailflame.TrailRibbonGeometry;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** An emissive head and short streak remain visible independently of native CBC entity tracking. */
public final class EnemyCannonTracerRenderer {
    private EnemyCannonTracerRenderer() { }

    public static void render(Entity anchor, float partial, Camera camera, VertexConsumer vertices) {
        Vec3 eye = camera.getPosition();
        Vector3f head = new Vector3f(
                (float) (net.minecraft.util.Mth.lerp(partial, anchor.xOld, anchor.getX()) - eye.x),
                (float) (net.minecraft.util.Mth.lerp(partial, anchor.yOld, anchor.getY()) - eye.y),
                (float) (net.minecraft.util.Mth.lerp(partial, anchor.zOld, anchor.getZ()) - eye.z));
        Vec3 velocity = anchor.getDeltaMovement();
        if (velocity.lengthSqr() < 1E-10) return;
        Vec3 offset = velocity.normalize().scale(EnemyCannonTrailPolicy.TARGET_LENGTH);
        Vector3f tail = new Vector3f(head).sub((float) offset.x, (float) offset.y, (float) offset.z);
        var view = RenderSystem.getModelViewMatrix();
        double projection = Math.abs(RenderSystem.getProjectionMatrix().m11());
        int height = Minecraft.getInstance().getWindow().getHeight();
        float width = EnemyTrailVisibility.radius(.12f, head.length(), projection, height);
        double headDepth = -(view.m02() * head.x + view.m12() * head.y + view.m22() * head.z + view.m32());
        double tailDepth = -(view.m02() * tail.x + view.m12() * tail.y + view.m22() * tail.z + view.m32());
        // Clip on the CPU before using distant depth clamping, including shells crossing the camera.
        var clip = TrailRibbonGeometry.clipNear(tailDepth, headDepth, .05 + width);
        if (clip != null) {
            Vector3f start = new Vector3f(tail).lerp(head, (float) clip.start());
            Vector3f end = new Vector3f(tail).lerp(head, (float) clip.end());
            Vector3f side = TrailRibbonGeometry.side(start, end, null, new Vector3f()).mul(width);
            int color = EnemyCannonTrailPolicy.OUTER_COLOR;
            vertex(vertices, new Vector3f(start).add(side), color, .12f);
            vertex(vertices, new Vector3f(start).sub(side), color, .12f);
            vertex(vertices, new Vector3f(end).sub(side), color, .95f);
            vertex(vertices, new Vector3f(end).add(side), color, .95f);
        }
        if (headDepth < .05 + width) return;
        // A camera-facing head also covers end-on views, where a line streak has zero projected area.
        Vector3f right = new Vector3f(width, 0, 0).rotate(camera.rotation());
        Vector3f up = new Vector3f(0, width, 0).rotate(camera.rotation());
        int core = EnemyCannonTrailPolicy.CORE_COLOR;
        vertex(vertices, new Vector3f(head).sub(right).sub(up), core, 1);
        vertex(vertices, new Vector3f(head).add(right).sub(up), core, 1);
        vertex(vertices, new Vector3f(head).add(right).add(up), core, 1);
        vertex(vertices, new Vector3f(head).sub(right).add(up), core, 1);
    }

    private static void vertex(VertexConsumer vertices, Vector3f point, int color, float alpha) {
        vertices.addVertex(point.x, point.y, point.z)
                .setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, alpha)
                .setNormal(0, 1, 0);
    }
}
