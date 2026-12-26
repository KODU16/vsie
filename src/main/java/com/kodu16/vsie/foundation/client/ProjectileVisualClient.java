package com.kodu16.vsie.foundation.client;

import com.kodu16.vsie.foundation.projectile.CachedFlightProjectile;
import com.kodu16.vsie.foundation.projectile.ProjectileVisualState;
import com.kodu16.vsie.network.fx.ProjectileVisualS2CPacket;
import com.kodu16.vsie.network.fx.ProjectileSpawnS2CPacket;
import com.kodu16.vsie.foundation.projectile.ProjectileFxSpec;
import com.kodu16.vsie.utility.vsieFxHelper;
import com.kodu16.vsie.vsie;
import com.lowdragmc.photon.client.fx.EntityEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

/** Unregistered FX anchors tick independently of ClientLevel's loaded-chunk entity list. */
@EventBusSubscriber(value = Dist.CLIENT, modid = vsie.ID)
public final class ProjectileVisualClient {
    private static final Map<UUID, Visual> VISUALS = new HashMap<>();
    private static final Map<UUID, Integer> STOPPED = new HashMap<>();
    private static final Set<UUID> CBC_TRACERS = new HashSet<>();
    // Retired anchors remain owned until Photon finishes their tails, including world-change cleanup.
    private static final Set<Marker> OWNED_ANCHORS = new HashSet<>();
    private static final Map<Marker,Integer> RETIRING_ANCHORS = new HashMap<>();
    private static ClientLevel currentLevel;
    private static int clock;
    private static int anchorId = Integer.MIN_VALUE;
    private static final class Visual {
        final Marker anchor;
        final ProjectileVisualState motion = new ProjectileVisualState();
        final Set<ResourceLocation> effects = new HashSet<>();
        float yaw, pitch;
        Entity model;
        double eyeHeight;
        int age, ageClock, fxStart = Integer.MAX_VALUE, fxEnd;
        List<ProjectileFxSpec> specifications = List.of();
        boolean cbc;
        Visual(ClientLevel level, UUID id, Vec3 position) {
            anchor = new Marker(EntityType.MARKER, level);
            // Entity.equals/hashCode use the numeric id; avoid collisions with native server entity FX caches.
            anchor.setId(anchorId++);
            anchor.setUUID(id);
            OWNED_ANCHORS.add(anchor);
            anchor.setPos(position);
            anchor.xo = anchor.xOld = position.x;
            anchor.yo = anchor.yOld = position.y;
            anchor.zo = anchor.zOld = position.z;
            motion.update(Long.MIN_VALUE + 1, clock, pose(position), pose(Vec3.ZERO));
        }
    }
    private ProjectileVisualClient() { }
    private static ProjectileVisualState.Pose pose(Vec3 v) { return new ProjectileVisualState.Pose(v.x, v.y, v.z); }
    private static void level(ClientLevel level) {
        if (currentLevel == level) return;
        clear(); currentLevel = level;
    }
    public static Entity anchor(Level level, Entity source) {
        if (!(source instanceof CachedFlightProjectile) || !(level instanceof ClientLevel client)) return source;
        level(client);
        Visual visual = VISUALS.computeIfAbsent(source.getUUID(), id -> {
            Visual created = new Visual(client, id, source.getEyePosition());
            // Native tracking may start the FX before the first independent pose arrives.
            created.yaw = source.getYRot(); created.pitch = source.getXRot();
            created.anchor.setYRot(created.yaw); created.anchor.setXRot(created.pitch);
            return created;
        });
        if (STOPPED.containsKey(source.getUUID())) visual.anchor.discard();
        return visual.anchor;
    }
    public static boolean claim(Entity anchor, FX fx) {
        Visual visual = VISUALS.get(anchor.getUUID());
        // Only deduplicate our own anchors, preserving unrelated entity FX and other mods' semantics.
        return visual == null || visual.anchor != anchor
                || (!STOPPED.containsKey(anchor.getUUID()) && visual.effects.add(fx.getFxLocation()));
    }
    public static boolean isEnemyCbc(Entity entity) {
        // Native spawn metadata covers autocannons and the interval before the independent visual packet arrives.
        return entity instanceof com.kodu16.vsie.foundation.projectile.EnemyCbcIdentity identity && identity.aeroie$isEnemyShell()
                || CBC_TRACERS.contains(entity.getUUID());
    }

    public static void acceptCbc(ProjectileVisualS2CPacket packet) {
        ClientLevel client = Minecraft.getInstance().level;
        if (client == null || !client.dimension().location().equals(packet.dimension())) return;
        level(client);
        CBC_TRACERS.add(packet.projectile());
        if (!packet.stopped() && !STOPPED.containsKey(packet.projectile())) {
            Visual visual = VISUALS.computeIfAbsent(packet.projectile(), id -> new Visual(client, id, packet.position()));
            visual.cbc = true;
            visual.fxStart = 0; visual.fxEnd = Integer.MAX_VALUE;
            visual.specifications = List.of(new ProjectileFxSpec(com.kodu16.vsie.content.misc.enemy_cannon.EnemyCannonTracerEffects.TRAIL));
            visual.anchor.setDeltaMovement(packet.velocity());
        }
        accept(packet);
    }

    public static void accept(ProjectileVisualS2CPacket packet) {
        ClientLevel client = Minecraft.getInstance().level;
        if (client == null || !client.dimension().location().equals(packet.dimension())) return;
        level(client);
        if (packet.stopped()) {
            STOPPED.put(packet.projectile(), clock + 100);
            Visual visual = VISUALS.remove(packet.projectile());
            if (visual != null) {
                // Commit the authoritative endpoint before allowing Photon tails to age out naturally.
                visual.anchor.setPos(packet.position()); visual.motion.stop();
                if (visual.cbc) visual.anchor.setDeltaMovement(Vec3.ZERO);
                visual.anchor.xo = visual.anchor.xOld = packet.position().x;
                visual.anchor.yo = visual.anchor.yOld = packet.position().y;
                visual.anchor.zo = visual.anchor.zOld = packet.position().z;
                visual.anchor.setYRot(packet.yaw()); visual.anchor.setXRot(packet.pitch());
                // Allow one complete Photon simulation tick to sample the terminal point before stopping emission.
                RETIRING_ANCHORS.put(visual.anchor,clock+2);
                if (visual.model != null) visual.model.discard();
            }
            return;
        }
        if (STOPPED.containsKey(packet.projectile())) return;
        Visual visual = VISUALS.computeIfAbsent(packet.projectile(), id -> new Visual(client, id, packet.position()));
        if (!visual.motion.update(packet.tick(), clock, pose(packet.position()), pose(packet.velocity()))) return;
        visual.yaw = packet.yaw(); visual.pitch = packet.pitch();
        visual.age = packet.age(); visual.ageClock = clock;
        visual.anchor.setYRot(visual.yaw); visual.anchor.setXRot(visual.pitch);
        if (visual.model != null) {
            visual.model.setDeltaMovement(packet.velocity());
            visual.model.setYRot(visual.yaw); visual.model.setXRot(visual.pitch);
        }
        startEffects(visual,packet.velocity());
    }
    public static void spawn(ProjectileSpawnS2CPacket packet) {
        ClientLevel client = Minecraft.getInstance().level;
        if (client == null || !client.dimension().location().equals(packet.pose().dimension())) return;
        level(client);
        if (STOPPED.containsKey(packet.pose().projectile())) return;
        Visual visual = VISUALS.computeIfAbsent(packet.pose().projectile(),id -> new Visual(client,id,packet.pose().position()));
        if (visual.model == null) {
            // Client-only render object: never inserted into ClientLevel, so chunks cannot tick or remove it.
            var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(packet.entityType());
            Entity model = type.create(client);
            if (!(model instanceof CachedFlightProjectile source)) return;
            source.restoreManaged(packet.configuration(),packet.pose().age());
            model.setUUID(packet.pose().projectile()); model.setId(anchorId++);
            model.setPos(packet.pose().position().add(0,-packet.eyeHeight(),0));
            model.xo = model.xOld = model.getX(); model.yo = model.yOld = model.getY(); model.zo = model.zOld = model.getZ();
            visual.model = model;
        }
        visual.eyeHeight = packet.eyeHeight(); visual.fxStart = packet.fxStart(); visual.fxEnd = packet.fxEnd();
        visual.specifications = packet.effects();
        accept(packet.pose());
    }
    private static void startEffects(Visual visual, Vec3 velocity) {
        int age = visual.age + clock-visual.ageClock;
        // Only immediate bullet FX gets a spawn seed; a delayed missile handoff keeps its authored tick boundary.
        if ((visual.fxStart > 1 ? age < visual.fxStart : age+1 < visual.fxStart) || age > visual.fxEnd) return;
        for (var spec : visual.specifications) {
            if (visual.effects.contains(spec.id())) continue;
            FX fx = vsieFxHelper.resolveFx(spec.id());
            if (fx == null) continue;
            ProjectileEffectExecutor effect = visual.cbc
                    ? new com.kodu16.vsie.content.misc.enemy_cannon.client.EnemyCannonTrailExecutor(fx, currentLevel, visual.anchor)
                    : new ProjectileEffectExecutor(fx, currentLevel, visual.anchor,
                        spec.alignY() ? EntityEffectExecutor.AutoRotate.NONE : EntityEffectExecutor.AutoRotate.XROT);
            effect.setScale(new Vector3f(spec.scale()));
            effect.setRotation(new Quaternionf().rotateX((float) Math.toRadians(spec.rotX()))
                    .rotateY((float) Math.toRadians(spec.rotY())).rotateZ((float) Math.toRadians(spec.rotZ())));
            // Heavy electromagnetic FX was authored with +Y forward, not the normal bullet axis.
            if (spec.alignY() && velocity.lengthSqr() > 1.0E-6) {
                Vec3 direction = velocity.normalize();
                effect.setRotation(new Quaternionf().rotationTo(0, 1, 0,
                        (float) direction.x, (float) direction.y, (float) direction.z));
            }
            effect.setForcedDeath(false);
            effect.start();
        }
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != currentLevel) level(minecraft.level);
        if (minecraft.level == null || minecraft.isPaused()) return;
        clock++;
        RETIRING_ANCHORS.entrySet().removeIf(entry -> {
            if (clock < entry.getValue()) return false;
            entry.getKey().discard(); return true;
        });
        STOPPED.values().removeIf(expiry -> expiry < clock);
        CBC_TRACERS.removeIf(id -> !VISUALS.containsKey(id) && !STOPPED.containsKey(id));
        OWNED_ANCHORS.removeIf(anchor -> anchor.isRemoved() && !EntityEffectExecutor.CACHE.containsKey(anchor));
        var iterator = VISUALS.entrySet().iterator();
        while (iterator.hasNext()) {
            Visual visual = iterator.next().getValue();
            if (visual.motion.expired(clock)) {
                visual.anchor.discard(); if (visual.model != null) visual.model.discard(); iterator.remove(); continue;
            }
            var p = visual.motion.position(clock);
            var anchor = visual.anchor;
            // Preserve tick-start history for Photon interpolation; never insert the anchor into world entity sections.
            anchor.xo = anchor.xOld = anchor.getX(); anchor.yo = anchor.yOld = anchor.getY(); anchor.zo = anchor.zOld = anchor.getZ();
            anchor.yRotO = anchor.getYRot(); anchor.xRotO = anchor.getXRot();
            anchor.setPos(p.x(), p.y(), p.z()); anchor.setYRot(visual.yaw); anchor.setXRot(visual.pitch);
            anchor.tickCount++;
            if (visual.model != null) {
                Entity model = visual.model;
                model.xo = model.xOld = anchor.xo; model.yo = model.yOld = anchor.yo-visual.eyeHeight; model.zo = model.zOld = anchor.zo;
                model.yRotO = model.getYRot(); model.xRotO = model.getXRot();
                model.setPos(p.x(),p.y()-visual.eyeHeight,p.z()); model.setYRot(visual.yaw); model.setXRot(visual.pitch);
                model.tickCount = visual.age + clock-visual.ageClock;
                if (model instanceof com.kodu16.vsie.content.missile.AbstractMissileEntity missile) missile.managedClientSound();
            }
            var previous = visual.motion.position(clock-1);
            startEffects(visual,new Vec3(p.x()-previous.x(),p.y()-previous.y(),p.z()-previous.z()));
        }
    }
    @SubscribeEvent public static void render(net.neoforged.neoforge.client.event.RenderLevelStageEvent event) {
        boolean cannonPass = event.getStage() == net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_PARTICLES;
        if (!cannonPass && event.getStage() != net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        Vec3 camera = event.getCamera().getPosition();
        var buffers = minecraft.renderBuffers().bufferSource();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        boolean drewCannon = false;
        for (var visual : VISUALS.values()) {
            if (cannonPass) {
                if (visual.cbc && !visual.anchor.isRemoved()) {
                    // Share the late main-target pass with wakes so Fabulous cannot clear this batch later.
                    com.kodu16.vsie.content.misc.enemy_cannon.client.EnemyCannonTracerRenderer.render(
                            visual.anchor, partial, event.getCamera(),
                            buffers.getBuffer(com.kodu16.vsie.foundation.translucentbeamrendertype.ENEMY_EXHAUST));
                    drewCannon = true;
                }
                continue;
            }
            Entity model = visual.model;
            if (model == null || model.isRemoved()) continue;
            // Render the existing bullet/Gecko renderer directly, independent of entity and chunk visibility lists.
            double x = net.minecraft.util.Mth.lerp(partial,model.xOld,model.getX())-camera.x;
            double y = net.minecraft.util.Mth.lerp(partial,model.yOld,model.getY())-camera.y;
            double z = net.minecraft.util.Mth.lerp(partial,model.zOld,model.getZ())-camera.z;
            minecraft.getEntityRenderDispatcher().render(model,x,y,z,model.getYRot(),partial,event.getPoseStack(),buffers,
                    minecraft.getEntityRenderDispatcher().getPackedLightCoords(model,partial));
        }
        if (drewCannon) AeroIEEffectRenderPolicy.renderUnlimited(AeroIEPhotonRenderState.INSTANCE,
                () -> buffers.endBatch(com.kodu16.vsie.foundation.translucentbeamrendertype.ENEMY_EXHAUST));
    }
    private static void clear() {
        VISUALS.values().forEach(v -> {
            v.anchor.discard();
            if (v.model != null) v.model.discard();
            // Old-level emitters may no longer tick, so release their Photon cache on disconnect/world change.
        });
        for (var anchor : OWNED_ANCHORS) {
            var effects = EntityEffectExecutor.CACHE.remove(anchor);
            if (effects != null) effects.forEach(effect -> { if (effect.getRuntime() != null) effect.getRuntime().destroy(true); });
        }
        OWNED_ANCHORS.clear(); RETIRING_ANCHORS.clear();
        VISUALS.clear(); STOPPED.clear(); CBC_TRACERS.clear(); clock = 0;
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); currentLevel = null; }
}
