package com.kodu16.vsie.content.controlseat.client.HUD;

import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Reuses the main world's actual frame matrices, including dynamic FOV, bobbing and inherited ship roll. */
public final class HudFrameProjection {
    private static final Matrix4f VIEW = new Matrix4f(), PROJECTION = new Matrix4f();
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);
    private static Vec3 camera = Vec3.ZERO;
    private HudFrameProjection() { }

    public static void capture(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getCamera() != mc.gameRenderer.getMainCamera() || mc.level == null) return;
        if (world.get() != mc.level) world = new WeakReference<>(mc.level);
        VIEW.set(event.getModelViewMatrix());
        PROJECTION.set(event.getProjectionMatrix());
        camera = event.getCamera().getPosition();
    }

    public static HudProjection.Point point(Vec3 position, int width, int height) {
        if (world.get() != Minecraft.getInstance().level) return null;
        // Perform world-coordinate subtraction in doubles before converting the small result to GPU precision.
        return HudProjection.point(new Vector3d(position.x - camera.x, position.y - camera.y, position.z - camera.z),
                VIEW, PROJECTION, width, height);
    }

    public static HudProjection.Point direction(Vector3dc direction, int width, int height) {
        if (world.get() != Minecraft.getInstance().level) return null;
        return HudProjection.direction(direction, VIEW, PROJECTION, width, height);
    }
}
