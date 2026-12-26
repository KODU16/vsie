package com.kodu16.vsie.content.misc.enemy_core.client;

import com.kodu16.vsie.content.controlseat.client.HUD.HudProjection;
import com.kodu16.vsie.content.controlseat.functions.WorldMarkerPainter;
import com.kodu16.vsie.content.misc.enemy_core.EnemyMassChangeAnimation;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.network.misc.EnemyMassChangeS2CPacket;
import com.kodu16.vsie.vsie;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Vector3d;
import java.lang.ref.WeakReference;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** Same-frame HUD-projected billboards, with no world depth/fog or delayed network-position jitter. */
@EventBusSubscriber(value = Dist.CLIENT, modid = vsie.ID, bus = EventBusSubscriber.Bus.GAME)
@SuppressWarnings("removal")
public final class EnemyMassChangeRenderer {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int MAX_LABELS = 128;
    private static final List<Notice> NOTICES = new ArrayList<>();
    private static final List<Projected> FRAME = new ArrayList<>();
    private static final Map<UUID, Long> SEEN = new LinkedHashMap<>();
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);
    private record Notice(EnemyMassChangeS2CPacket packet, String text, long started) { }
    private record Projected(String text, HudProjection.Point point, float scale,
                             EnemyMassChangeAnimation.State animation) { }
    private EnemyMassChangeRenderer() { }

    private static void observeWorld() {
        if (world.get() == MC.level) return;
        NOTICES.clear(); FRAME.clear(); SEEN.clear();
        world = new WeakReference<>(MC.level);
    }
    public static void accept(EnemyMassChangeS2CPacket packet) {
        observeWorld();
        if (MC.level == null || !MC.level.dimension().location().equals(packet.dimension())
                || !Double.isFinite(packet.delta()) || packet.delta() == 0
                || !Double.isFinite(packet.center().x) || !Double.isFinite(packet.center().y)
                || !Double.isFinite(packet.center().z)) return;
        // Several enemy cores on one ship must not draw the same tick's mass change several times.
        Long tick = SEEN.get(packet.ship());
        if (tick != null && tick >= packet.tick()) return;
        SEEN.put(packet.ship(), packet.tick());
        if (SEEN.size() > MAX_LABELS) SEEN.remove(SEEN.keySet().iterator().next());
        if (NOTICES.size() >= MAX_LABELS) NOTICES.removeFirst();
        String number = BigDecimal.valueOf(packet.delta()).setScale(Math.abs(packet.delta()) < .01 ? 4 : 2,
                RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        NOTICES.add(new Notice(packet, (packet.delta() > 0 ? "+" : "") + number, System.nanoTime()));
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) { observeWorld(); }

    @SubscribeEvent public static void project(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER
                || event.getCamera() != MC.gameRenderer.getMainCamera()) return;
        observeWorld();
        FRAME.clear();
        if (MC.level == null || NOTICES.isEmpty()) return;
        long now = System.nanoTime();
        Vec3 camera = event.getCamera().getPosition();
        int width = MC.getWindow().getGuiScaledWidth(), height = MC.getWindow().getGuiScaledHeight();
        Map<UUID, Vec3> centers = new HashMap<>();
        var iterator = NOTICES.iterator();
        while (iterator.hasNext()) {
            Notice notice = iterator.next();
            var animation = EnemyMassChangeAnimation.sample((now - notice.started()) / 1_000_000_000.0);
            if (animation.finished()) { iterator.remove(); continue; }
            if (MC.options.hideGui || MC.screen != null) continue;
            Vec3 center = centers.computeIfAbsent(notice.packet().ship(), id -> resolveCenter(notice.packet()));
            Vec3 offset = center.subtract(camera);
            // Every same-dimension observer may see the notice; projection alone controls visibility.
            var point = HudProjection.point(new Vector3d(offset.x, offset.y, offset.z),
                    event.getModelViewMatrix(), event.getProjectionMatrix(), width, height);
            if (point == null || point.x() < 0 || point.x() > width || point.y() < 0 || point.y() > height) continue;
            // Use the existing ship-label angular font size; motion stays measured in that same font's height.
            float scale = (float) (offset.length() * point.pixelsPerWorldUnit() * .003);
            FRAME.add(new Projected(notice.text(), point, scale, animation));
        }
    }
    private static Vec3 resolveCenter(EnemyMassChangeS2CPacket packet) {
        var ship = ServerShipUtils.getSubLevelAtBlockPos(MC.level, packet.core());
        if (ship instanceof ClientSubLevel client && !client.isRemoved() && client.getUniqueId().equals(packet.ship())) {
            Vec3 current = WorldMarkerPainter.resolveRenderedSubLevelCenter(client);
            if (current != null) return current;
        }
        return packet.center();
    }
    @SubscribeEvent public static void draw(RenderGuiLayerEvent.Post event) {
        if (!VanillaGuiLayers.HOTBAR.equals(event.getName())) return;
        observeWorld();
        if (MC.level == null || MC.options.hideGui || MC.screen != null) { FRAME.clear(); return; }
        if (FRAME.isEmpty()) return;
        var graphics = event.getGuiGraphics();
        graphics.flush();
        for (var label : FRAME) {
            int alpha = Math.round(label.animation().alpha() * 255);
            // Minecraft promotes near-zero font alpha to opaque; skip those final frames to avoid a flash.
            if (alpha < 4 || !(label.scale() > 0)) continue;
            var pose = graphics.pose();
            pose.pushPose();
            pose.translate(label.point().x(), label.point().y(), 0);
            pose.scale(label.scale(), label.scale(), 1);
            float y = -MC.font.lineHeight * (.5f + label.animation().riseHeights());
            MC.font.drawInBatch(label.text(), -MC.font.width(label.text()) / 2f, y,
                    (alpha << 24) | 0xFFFFFF, false, pose.last().pose(), graphics.bufferSource(),
                    Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        graphics.flush();
        FRAME.clear();
    }
}
