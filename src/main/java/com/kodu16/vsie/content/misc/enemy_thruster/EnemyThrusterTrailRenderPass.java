package com.kodu16.vsie.content.misc.enemy_thruster;

import com.kodu16.vsie.content.thruster.client.trailflame.EnemyTrailVisibility;
import com.kodu16.vsie.content.thruster.client.trailflame.ThrusterTrailRenderer;
import com.kodu16.vsie.content.thruster.client.trailflame.ThrusterFlameLayer;
import com.kodu16.vsie.foundation.client.AeroIEEffectRenderPolicy;
import com.kodu16.vsie.foundation.client.AeroIEPhotonRenderState;
import com.kodu16.vsie.foundation.translucentbeamrendertype;
import com.kodu16.vsie.vsie;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.LinkedHashSet;
import java.util.Set;

/** Sample only aft-facing exhausts even when Sable skips their block entity renderers. */
@EventBusSubscriber(modid = vsie.ID, value = Dist.CLIENT)
public final class EnemyThrusterTrailRenderPass {
    private static Set<EnemyThrusterBlockEntity> thrusters = new LinkedHashSet<>();
    private static final Set<EnemyThrusterBlockEntity> detached = new LinkedHashSet<>();
    private static ClientLevel trackedLevel;
    private static long nextScanTick;
    private static long visualTick;
    private static double frameClock;
    static double renderClock(float partial) {
        frameClock = Math.max(frameClock, visualTick + (double) partial);
        return frameClock;
    }

    private EnemyThrusterTrailRenderPass() { }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var level = Minecraft.getInstance().level;
        if (level != trackedLevel) {
            trackedLevel = level;
            thrusters.clear();
            detached.clear();
            nextScanTick = Long.MIN_VALUE;
            visualTick = 0;
            frameClock = 0;
        }
        if (level == null) return;
        if (Minecraft.getInstance().isPaused()) return;
        visualTick++;
        long now = level.getGameTime();
        if (now >= nextScanTick) {
            nextScanTick = now + 5;
            Set<EnemyThrusterBlockEntity> visiblePlots = new LinkedHashSet<>();
            var container = SubLevelContainer.getContainer(level);
            if (container != null) for (var ship : container.getAllSubLevels()) {
                if (ship.isRemoved()) continue;
                for (var holder : ship.getPlot().getLoadedChunks()) {
                    var chunk = holder.getChunk();
                    if (chunk == null) continue;
                    for (var blockEntity : chunk.getBlockEntities().values()) {
                        if (blockEntity instanceof EnemyThrusterBlockEntity thruster && !thruster.isRemoved()
                                && thruster.isRearFacingThruster())
                            visiblePlots.add(thruster);
                    }
                }
            }
            // Untracking the emitter must not erase geometry it has already left in this dimension.
            for (var thruster : thrusters) {
                if (!visiblePlots.contains(thruster) && thruster.shouldRenderTrail()) detached.add(thruster);
            }
            detached.removeAll(visiblePlots);
            thrusters = visiblePlots;
        }
        for (var thruster : thrusters) {
            if (!thruster.isRemoved()) thruster.ageClientTrail(visualTick);
            else thruster.ageDetachedTrail(visualTick);
        }
        detached.removeIf(thruster -> {
            thruster.ageDetachedTrail(visualTick);
            return !thruster.shouldRenderTrail();
        });
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || (thrusters.isEmpty() && detached.isEmpty())) return;
        var client = Minecraft.getInstance();
        if (client.level == null || client.level != trackedLevel || event.getCamera() != client.gameRenderer.getMainCamera()) return;
        var camera = event.getCamera().getPosition();
        var buffers = client.renderBuffers().bufferSource();
        var pose = new PoseStack();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double projection = Math.abs(event.getProjectionMatrix().m11());
        boolean drew = false;
        for (var thruster : thrusters) {
            if (!thruster.isRemoved()) thruster.sampleClientTrailFrame(renderClock(partial));
            else thruster.ageDetachedTrail(renderClock(partial));
            boolean flame = !thruster.isRemoved() && thruster.shouldRenderFlame();
            if (!thruster.shouldRenderTrail() && !flame) continue;
            var mouth = thruster.getTrailRenderWorldPosition().subtract(camera);
            float radius = EnemyTrailVisibility.radius(EnemyThrusterBlockEntity.NOZZLE_SIDE * .5f,
                    mouth.length(), projection, client.getWindow().getHeight());
            ThrusterTrailRenderer.render(pose, thruster, buffers, 4, radius, 1, .12f, .08f,
                    thruster.getMaxTrailLength(), partial);
            if (flame) {
                // Place live exhaust in the same camera-relative batch as its retained history.
                var axis = thruster.getTrailWorldDirection();
                pose.pushPose();
                pose.translate(mouth.x, mouth.y, mouth.z);
                pose.mulPose(new org.joml.Quaternionf().rotationTo(0, 0, 1,
                        (float) axis.x, (float) axis.y, (float) axis.z));
                ThrusterFlameLayer.renderFlameMesh(pose, buffers,
                        Math.min((float) thruster.getMaxTrailLength(), thruster.getRaycastDistance() * 1.5f),
                        radius, thruster.getBlockPos().asLong(), client.level.getGameTime() + partial, 4, true);
                pose.popPose();
            }
            drew = true;
        }
        for (var thruster : detached) {
            thruster.ageDetachedTrail(renderClock(partial));
            // The history renderer uses frozen samples, so neither nozzle pose nor plot is needed.
            ThrusterTrailRenderer.render(pose, thruster, buffers, 4, EnemyThrusterBlockEntity.NOZZLE_SIDE * .5f,
                    1, .12f, .08f, Double.POSITIVE_INFINITY, partial);
            drew = true;
        }
        if (!drew) return;
        // Flush one batch after the world transparency buffers have been prepared.
        AeroIEEffectRenderPolicy.renderUnlimited(AeroIEPhotonRenderState.INSTANCE,
                () -> {
                    buffers.endBatch(translucentbeamrendertype.ENEMY_WAKE);
                    buffers.endBatch(translucentbeamrendertype.ENEMY_EXHAUST);
                });
    }
}
