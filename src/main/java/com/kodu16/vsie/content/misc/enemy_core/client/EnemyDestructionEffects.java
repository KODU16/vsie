package com.kodu16.vsie.content.misc.enemy_core.client;

import com.kodu16.vsie.foundation.client.AeroIEEffectRenderPolicy;
import com.kodu16.vsie.foundation.client.AeroIEPhotonRenderState;
import com.kodu16.vsie.network.fx.EnemyDestructionS2CPacket;
import com.kodu16.vsie.vsie;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;
import org.joml.Vector3d;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Deterministic three-dimensional destruction clouds are projected independently by each observing client. */
@EventBusSubscriber(modid = vsie.ID, value = Dist.CLIENT)
public final class EnemyDestructionEffects {
    private static final int LIFETIME = 40;
    private static final ResourceLocation ATLAS = ResourceLocation.withDefaultNamespace("textures/atlas/particles.png");
    private static final List<Burst> BURSTS = new ArrayList<>();
    private static ClientLevel world;
    private record CloudParticle(Vector3d direction, double spread, double size, int delay, int lifetime) { }
    private record Burst(EnemyDestructionS2CPacket packet, long born, List<CloudParticle> particles) { }
    private EnemyDestructionEffects() { }

    public static void accept(EnemyDestructionS2CPacket packet) {
        var level = Minecraft.getInstance().level;
        observe(level);
        if (level == null || !level.dimension().location().equals(packet.dimension()) || !(packet.radius() > 0)
                || !Double.isFinite(packet.radius())) return;
        if (BURSTS.stream().anyMatch(burst -> burst.packet.ship().equals(packet.ship()))) return;
        if (BURSTS.size() >= 64) BURSTS.removeFirst();
        if (packet.retainWreck()) com.kodu16.vsie.foundation.client.EnemyWreckClientState.mark(packet.ship());
        BURSTS.add(new Burst(packet, level.getGameTime(), particles(packet.ship())));
    }

    private static List<CloudParticle> particles(java.util.UUID id) {
        // Every client starts from the same layout, then applies its own camera-dependent cloud scale.
        var random = new Random(id.getMostSignificantBits() ^ id.getLeastSignificantBits());
        List<CloudParticle> particles = new ArrayList<>(32);
        for (int i = 0; i < 32; i++) {
            Vector3d direction = new Vector3d(random.nextDouble() * 2 - 1,
                    random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1);
            if (direction.lengthSquared() < 1E-12) direction.set(0, 1, 0);
            direction.normalize();
            particles.add(new CloudParticle(direction, .45 + random.nextDouble() * .45,
                    .18 + random.nextDouble() * .16, i < 8 ? 0 : random.nextInt(7), 24 + random.nextInt(9)));
        }
        return particles;
    }

    private static void observe(ClientLevel level) {
        if (world != level) { BURSTS.clear(); world = level; }
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        observe(Minecraft.getInstance().level);
        if (world != null) BURSTS.removeIf(burst -> world.getGameTime() - burst.born >= LIFETIME);
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || BURSTS.isEmpty()) return;
        var client = Minecraft.getInstance();
        if (client.level != world || world == null || event.getCamera() != client.gameRenderer.getMainCamera()) return;
        var camera = event.getCamera();
        // ParticleEngine registers its atlas directly with TextureManager, outside ModelManager's block/item atlases.
        var texture = client.getTextureManager().getTexture(ATLAS);
        if (!(texture instanceof net.minecraft.client.renderer.texture.TextureAtlas atlas)) return;
        var buffer = client.renderBuffers().bufferSource();
        VertexConsumer vertices = buffer.getBuffer(BurstRenderType.FLASH);
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double projection = Math.abs(event.getProjectionMatrix().m11());
        for (var burst : BURSTS) {
            float age = world.getGameTime() - burst.born + partial;
            if (age < 0 || age >= LIFETIME) continue;
            Vec3 relative = burst.packet.center().subtract(camera.getPosition());
            var view = event.getModelViewMatrix();
            double depth = -(view.m02() * relative.x + view.m12() * relative.y + view.m22() * relative.z + view.m32());
            if (depth < .05) continue;
            // One local scale applies to the whole distribution for this camera, FOV and framebuffer.
            double growth = .65 + .35 * Math.sin(Math.PI * age / LIFETIME);
            double cloudRadius = EnemyDestructionVisibility.radius(burst.packet.radius() * growth,
                    relative.length(), projection, client.getWindow().getHeight());
            for (var particle : burst.particles) {
                float particleAge = age - particle.delay;
                if (particleAge < 0 || particleAge >= particle.lifetime) continue;
                double progress = particleAge / particle.lifetime;
                var sample = EnemyDestructionVisibility.sample(particle.direction,
                        particle.spread * (.35 + .65 * progress),
                        particle.size * (.75 + .25 * Math.sin(Math.PI * progress)), cloudRadius);
                var offset = sample.offset();
                Vector3f center = new Vector3f((float) (relative.x + offset.x),
                        (float) (relative.y + offset.y), (float) (relative.z + offset.z));
                double particleDepth = -(view.m02() * center.x + view.m12() * center.y + view.m22() * center.z + view.m32());
                if (particleDepth < .05) continue;
                float radius = (float) sample.particleRadius();
                Vector3f right = new Vector3f(radius, 0, 0).rotate(camera.rotation());
                Vector3f up = new Vector3f(0, radius, 0).rotate(camera.rotation());
                var sprite = atlas.getSprite(ResourceLocation.withDefaultNamespace(
                        "explosion_" + Math.min(15, (int) (progress * 16))));
                float alpha = Math.min(1, (particleAge + 1) / 2) * Math.min(1, (particle.lifetime - particleAge) / 6);
                vertex(vertices, new Vector3f(center).sub(right).sub(up), sprite.getU0(), sprite.getV1(), alpha);
                vertex(vertices, new Vector3f(center).add(right).sub(up), sprite.getU1(), sprite.getV1(), alpha);
                vertex(vertices, new Vector3f(center).add(right).add(up), sprite.getU1(), sprite.getV0(), alpha);
                vertex(vertices, new Vector3f(center).sub(right).add(up), sprite.getU0(), sprite.getV0(), alpha);
            }
        }
        AeroIEEffectRenderPolicy.renderUnlimited(AeroIEPhotonRenderState.INSTANCE,
                () -> buffer.endBatch(BurstRenderType.FLASH));
    }

    private static void vertex(VertexConsumer vertices, Vector3f point, float u, float v, float alpha) {
        vertices.addVertex(point.x, point.y, point.z).setUv(u, v).setColor(1f, .8f, .6f, alpha);
    }

    private static final class BurstRenderType extends RenderType {
        private BurstRenderType(String name, VertexFormat format, VertexFormat.Mode mode, int size,
                                boolean crumbling, boolean sort, Runnable setup, Runnable clear) {
            super(name, format, mode, size, crumbling, sort, setup, clear);
        }
        static final RenderType FLASH = create("aeroie_enemy_destruction", DefaultVertexFormat.POSITION_TEX_COLOR,
                VertexFormat.Mode.QUADS, 4096, false, true, CompositeState.builder()
                        .setShaderState(new ShaderStateShard(GameRenderer::getPositionTexColorShader))
                        .setTextureState(new TextureStateShard(ATLAS, true, false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL)
                        .setLightmapState(NO_LIGHTMAP).setOverlayState(NO_OVERLAY)
                        .setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
                        .setOutputState(MAIN_TARGET).createCompositeState(false));
    }
}
