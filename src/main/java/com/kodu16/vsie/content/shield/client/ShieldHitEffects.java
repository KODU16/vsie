package com.kodu16.vsie.content.shield.client;

import com.kodu16.vsie.foundation.client.AeroIEEffectRenderPolicy;
import com.kodu16.vsie.foundation.client.AeroIEPhotonRenderState;
import com.kodu16.vsie.network.fx.FxPositionS2CPacket;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Six textured fronts replace the original three emitters' two ticks of particle emission. */
@EventBusSubscriber(modid = "vsie", value = Dist.CLIENT)
public final class ShieldHitEffects {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("vsie", "shield_hit");
    private static final int MAX_ACTIVE = 64, MAX_STARTS_PER_TICK = 16, LIFETIME = 20;
    private static final List<Hit> HITS = new ArrayList<>(MAX_ACTIVE);
    private static ClientLevel activeLevel;
    private static long budgetTick = Long.MIN_VALUE;
    private static int startsThisTick;
    private record Hit(Vec3 position, Vec3 velocityPerTick, Quaternionf rotation, Vector3f scale, long startTick) { }
    private ShieldHitEffects() { }

    public static void play(ClientLevel level, FxPositionS2CPacket packet) {
        observeLevel(level);
        long now = level.getGameTime();
        prune(now);
        if (budgetTick != now) {
            budgetTick = now;
            startsThisTick = 0;
        }
        if (startsThisTick >= MAX_STARTS_PER_TICK) return;
        Vec3 position = new Vec3(packet.getX(), packet.getY(), packet.getZ());
        Quaternionf rotation = packet.getRotation();
        for (var other : HITS) {
            // Dense hits on one small patch share a ripple; opposite faces remain independent.
            if (now - other.startTick <= 2 && position.distanceToSqr(other.position) <= 0.25
                    && Math.abs(rotation.dot(other.rotation)) >= 0.95F) return;
        }
        if (HITS.size() >= MAX_ACTIVE) HITS.removeFirst();
        HITS.add(new Hit(position, new Vec3(packet.getVelocityX(), packet.getVelocityY(), packet.getVelocityZ()).scale(0.05),
                rotation, packet.getScale(), now));
        startsThisTick++;
    }

    private static void observeLevel(ClientLevel level) {
        if (activeLevel == level) return;
        // No Photon runtime, entity or particle survives a disconnect or dimension change.
        HITS.clear();
        activeLevel = level;
        budgetTick = Long.MIN_VALUE;
        startsThisTick = 0;
    }

    private static void prune(long now) {
        HITS.removeIf(hit -> now - hit.startTick >= LIFETIME + 2 || now < hit.startTick);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var level = Minecraft.getInstance().level;
        observeLevel(level);
        if (level != null) prune(level.getGameTime());
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        if (event.getCamera() != mc.gameRenderer.getMainCamera()) return;
        observeLevel(mc.level);
        if (mc.level == null || HITS.isEmpty()) return;
        var buffers = mc.renderBuffers().bufferSource();
        var vertices = buffers.getBuffer(ShieldHitRenderType.RING);
        var pose = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var hit : HITS) {
            float elapsed = mc.level.getGameTime() - hit.startTick + partial;
            if (elapsed < 0 || elapsed >= LIFETIME + 1) continue;
            Vec3 center = hit.position.add(hit.velocityPerTick.scale(elapsed)).subtract(camera);
            pose.pushPose();
            try {
                // Subtract the camera in doubles before converting to the local float matrix.
                pose.translate(center.x, center.y, center.z);
                pose.mulPose(hit.rotation);
                pose.scale(hit.scale.x, hit.scale.y, hit.scale.z);
                for (int burst = 0; burst < 2; burst++) {
                    float age = elapsed - burst;
                    if (age < 0 || age >= LIFETIME) continue;
                    float progress = age / LIFETIME;
                    float alpha = Math.min(1, (LIFETIME - age) / 3) * (burst == 0 ? 0.85F : 0.65F);
                    for (int layer = 0; layer < 3; layer++) {
                        // Photon Circle sets velocity to startSpeed / 20; its authored speeds are 3, 2 and 1.
                        float radius = 0.01F + (3 - layer) * 0.05F * (age + 1);
                        float red = Mth.lerp(progress, 1, layer == 0 ? 0 : 125 / 255F);
                        float green = Mth.lerp(progress, 1, layer == 0 ? 138 / 255F : 218 / 255F);
                        float blue = Mth.lerp(progress, 1, layer == 0 ? 247 / 255F : 254 / 255F);
                        ring(vertices, pose.last().pose(), radius / 0.82F, red, green, blue,
                                alpha * (layer == 2 ? 0.65F : 1));
                    }
                }
            } finally {
                pose.popPose();
            }
        }
        // One shared texture and draw batch, with native depth occlusion and AeroIE's distant-FX policy.
        AeroIEEffectRenderPolicy.renderUnlimited(AeroIEPhotonRenderState.INSTANCE,
                () -> buffers.endBatch(ShieldHitRenderType.RING));
    }

    // Coarse sectors only bound the texture; its circular alpha edge remains smooth at every viewing angle.
    private static final int SECTORS = 12;
    private static final float[] COS = new float[SECTORS + 1], SIN = new float[SECTORS + 1];
    static {
        for (int i = 0; i <= SECTORS; i++) {
            COS[i] = (float) Math.cos(i * Math.PI * 2 / SECTORS);
            SIN[i] = (float) Math.sin(i * Math.PI * 2 / SECTORS);
        }
    }

    private static void ring(VertexConsumer vertices, Matrix4f matrix, float size,
                             float red, float green, float blue, float alpha) {
        // Omit the transparent center and outer corners instead of shading six full squares per impact.
        float inner = 0.70F, outer = 0.974F;
        for (int i = 0; i < SECTORS; i++) {
            vertex(vertices, matrix, COS[i] * inner, SIN[i] * inner, size, red, green, blue, alpha);
            vertex(vertices, matrix, COS[i] * outer, SIN[i] * outer, size, red, green, blue, alpha);
            vertex(vertices, matrix, COS[i + 1] * outer, SIN[i + 1] * outer, size, red, green, blue, alpha);
            vertex(vertices, matrix, COS[i + 1] * inner, SIN[i + 1] * inner, size, red, green, blue, alpha);
        }
    }

    private static void vertex(VertexConsumer vertices, Matrix4f matrix, float x, float z, float size,
                               float red, float green, float blue, float alpha) {
        vertices.addVertex(matrix, x * size, 0, z * size).setUv(x * 0.5F + 0.5F, z * 0.5F + 0.5F)
                .setColor(red, green, blue, alpha);
    }
}
