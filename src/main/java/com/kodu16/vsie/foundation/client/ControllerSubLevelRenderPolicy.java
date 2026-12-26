package com.kodu16.vsie.foundation.client;

import com.kodu16.vsie.foundation.ControllerSubLevelPolicy;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Vector3d;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** Draw controller geometry beyond chunk-view fog and the projection's far plane. */
public final class ControllerSubLevelRenderPolicy {
    private static ClientSubLevel drawingShip;

    // A dispatcher may emit many individual calls, all under the same ship pose and fog policy.
    public static boolean batching(SubLevel ship) { return ship != null && drawingShip == ship; }

    public static void renderDevices(ClientSubLevel ship, Vec3 camera, Runnable draw) {
        var buffers = Minecraft.getInstance().renderBuffers();
        Runnable flush = () -> {
            buffers.bufferSource().endBatch();
            buffers.crumblingBufferSource().endBatch();
        };
        flush.run();
        AeroIEEffectRenderPolicy.renderUnlimited(AeroIEPhotonRenderState.INSTANCE,depthClampSafe(ship,camera),()->{
            var previous = drawingShip;
            drawingShip = ship;
            try { draw.run(); }
            finally { drawingShip = previous; flush.run(); }
        });
    }

    private ControllerSubLevelRenderPolicy() { }

    public static void renderBatches(Iterable<ClientSubLevel> subLevels, ShaderInstance shader, boolean boundShader,
                                     Consumer<List<ClientSubLevel>> draw) {
        renderBatches(subLevels, shader, boundShader, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), draw);
    }

    public static void renderBatches(Iterable<ClientSubLevel> subLevels, ShaderInstance shader, boolean boundShader,
                                     Vec3 camera, Consumer<List<ClientSubLevel>> draw) {
        var ordinary = new ArrayList<ClientSubLevel>();
        var near = new ArrayList<ClientSubLevel>();
        var distant = new ArrayList<ClientSubLevel>();
        for (var ship : subLevels) {
            if (!ControllerSubLevelPolicy.hasController(ship)) ordinary.add(ship);
            else (depthClampSafe(ship, camera) ? distant : near).add(ship);
        }
        if (!ordinary.isEmpty()) draw.accept(ordinary);
        renderControlled(near, shader, boundShader, false, draw);
        renderControlled(distant, shader, boundShader, true, draw);
    }

    /** Classify the camera in the interpolated plot rather than a previous physics frame's world AABB. */
    public static boolean depthClampSafe(SubLevel ship, Vec3 camera) {
        if (!(ship instanceof ClientSubLevel client) || client.isRemoved()) return false;
        var bounds = client.getPlot().getBoundingBox();
        if (bounds == null || bounds.volume() <= 0) return false;
        var pose = client.renderPose();
        var local = pose.transformPositionInverse(new Vector3d(camera.x, camera.y, camera.z), new Vector3d());
        return ControllerDepthClip.mayClamp(local, new Vector3d(bounds.minX(), bounds.minY(), bounds.minZ()),
                new Vector3d(bounds.maxX() + 1d, bounds.maxY() + 1d, bounds.maxZ() + 1d), pose.scale());
    }

    private static void renderControlled(List<ClientSubLevel> controlled, ShaderInstance shader, boolean boundShader,
                                         boolean clampDepth, Consumer<List<ClientSubLevel>> draw) {
        if (!controlled.isEmpty()) {
            float start = RenderSystem.getShaderFogStart(), end = RenderSystem.getShaderFogEnd();
            try {
                AeroIEEffectRenderPolicy.renderUnlimited(AeroIEPhotonRenderState.INSTANCE, clampDepth, () -> {
                    // Vanilla has already bound this shader; Fancy uploads defaults inside its draw call.
                    if (boundShader) uploadFog(shader, 1.0E30F, 2.0E30F);
                    draw.accept(controlled);
                });
            } finally {
                if (boundShader) uploadFog(shader, start, end);
            }
        }
    }

    private static void uploadFog(ShaderInstance shader, float start, float end) {
        if (shader.FOG_START != null) { shader.FOG_START.set(start); shader.FOG_START.upload(); }
        if (shader.FOG_END != null) { shader.FOG_END.set(end); shader.FOG_END.upload(); }
    }
}
