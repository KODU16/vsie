package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.export.RegionExportSelection;
import com.kodu16.vsie.content.aeroie_custom.export.client.RegionObjExporter;
import com.kodu16.vsie.content.worldobj.*;
import com.kodu16.vsie.integration.replay.ReplayAssets;
import com.kodu16.vsie.registries.ModNetworking;
import com.kodu16.vsie.vsie;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.*;

/** Session-local CPU/GPU caches receive save-owned assets; nothing is written to the filesystem. */
@EventBusSubscriber(value = Dist.CLIENT, modid = vsie.ID)
public final class WorldObjClient {
    private static final LinkedHashMap<UUID, Visual> VISUALS = new LinkedHashMap<>(16, 0.75F, true);
    private static final Map<UUID, WorldObjTransfer> TRANSFERS = new HashMap<>();
    private static final Map<UUID, Long> REQUESTED = new HashMap<>();
    // Requests made before replay detection must not mark the recorded asset as invalid.
    private static final Set<UUID> REPLAY_INVALID = new HashSet<>();
    private static final Map<BlockPos, WorldObjBlockEntity> ANCHORS = new HashMap<>();
    private static WorldObjPackets.Asset pendingOpen;
    private static Object connection;
    private static long textureSequence;
    private WorldObjClient() { }

    /** The preview owns its context texture; shared world visuals are owned by the session cache. */
    public static final class Visual implements AutoCloseable {
        private final CustomObjMesh mesh;
        private final ResourceLocation texture;
        private final long weight;
        private final byte[] bundle;

        private Visual(WorldObjAsset asset, byte[] bundle) throws IOException {
            this.bundle = bundle;
            mesh = CustomObjMesh.loadMemory(asset.obj());
            NativeImage image = NativeImage.read(new ByteArrayInputStream(asset.png()));
            weight = asset.obj().length() * 4L + image.getWidth() * (long) image.getHeight() * 4
                    + (bundle == null ? 0 : bundle.length);
            texture = ResourceLocation.fromNamespaceAndPath(vsie.ID, "world_obj/session_" + textureSequence++);
            Minecraft.getInstance().getTextureManager().register(texture, new DynamicTexture(image));
        }
        public void render(PoseStack stack, MultiBufferSource buffers, int light) {
            // The dispatcher already accounts for Sable light scaling; only emissive materials override it.
            mesh.render(stack, buffers, texture, light);
        }
        public void renderPreview(PoseStack stack, MultiBufferSource buffers) {
            // Local point lighting retains shape shading without depending on the GUI's entity lights.
            mesh.renderPreview(stack, buffers, texture);
        }
        @Override public void close() { mesh.closeGpu(); Minecraft.getInstance().getTextureManager().release(texture); }
    }

    public static Visual context(RegionObjExporter.PreviewExport context) throws IOException {
        return context == null ? null : new Visual(context.asset(), null);
    }

    private static void session() {
        Object current = Minecraft.getInstance().getConnection();
        if (connection != current) { clear(); connection = current; }
    }

    private static void clear() {
        VISUALS.values().forEach(Visual::close);
        VISUALS.clear(); TRANSFERS.clear(); REQUESTED.clear(); REPLAY_INVALID.clear(); ANCHORS.clear(); pendingOpen = null;
    }

    /** Loaded anchors are indexed independently of their position, size and world-render visibility. */
    public static void track(WorldObjBlockEntity block) {
        session(); ANCHORS.put(block.getBlockPos().immutable(), block);
    }

    public static void untrack(WorldObjBlockEntity block) {
        ANCHORS.remove(block.getBlockPos(), block);
    }

    public static List<WorldObjBlockEntity> previewNeighbors(WorldObjBlockEntity edited) {
        session();
        var origin = edited.sourceOrigin();
        var bounds = new net.minecraft.world.phys.AABB(origin.getX() - 5, origin.getY() - 5, origin.getZ() - 5,
                origin.getX() + edited.width() + 5, origin.getY() + edited.height() + 5, origin.getZ() + edited.depth() + 5);
        var space = WorldObjSpace.id(edited.getLevel(), edited.getBlockPos());
        // Compare geometry bounds, not anchor cells; a moved OBJ may have its anchor far outside the box.
        return ANCHORS.values().stream().filter(other -> other != edited && !other.isRemoved()
                && other.getLevel() == edited.getLevel()
                && Objects.equals(space, WorldObjSpace.id(other.getLevel(), other.getBlockPos()))
                && bounds.intersects(other.renderBounds())).toList();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear(); CustomDeviceAssetCache.invalidateMeshes(); CustomObjGpu.clear(); connection = null;
        // Bone buffers belong to this client session.
        com.kodu16.vsie.foundation.GeoBoneBuffers.clear();
    }

    /** Destroyed anchors must not leave meshes, GPU textures, downloads or delayed editor opens behind. */
    public static void remove(List<UUID> assets) {
        for (UUID id : assets) {
            Visual visual = VISUALS.remove(id);
            if (visual != null) visual.close();
            TRANSFERS.remove(id); REQUESTED.remove(id);
        }
        if (pendingOpen != null && assets.contains(pendingOpen.id())) pendingOpen = null;
    }

    public static void capture(WorldObjPackets.Capture packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        try {
            RegionExportSelection selection = new RegionExportSelection(mc.level.dimension().location(), packet.first(), packet.second());
            RegionObjExporter.LocalExport captured = RegionObjExporter.captureLocal(mc.level, selection);
            byte[] bundle = captured.bundle();
            for (int offset = 0; offset < bundle.length; offset += WorldObjAsset.CHUNK_BYTES) {
                ModNetworking.sendToServer(new WorldObjPackets.Upload(packet.token(), captured.fingerprint(), offset, bundle.length,
                        Arrays.copyOfRange(bundle, offset, Math.min(bundle.length, offset + WorldObjAsset.CHUNK_BYTES))));
            }
        } catch (IOException | RuntimeException e) {
            ModNetworking.sendToServer(new WorldObjPackets.Upload(packet.token(), 0, 0, 0, new byte[0]));
            error(e.getMessage());
        }
    }

    public static void accept(WorldObjPackets.Asset packet) {
        session();
        try {
            if (packet.offset() == 0) TRANSFERS.put(packet.id(), new WorldObjTransfer(packet.total()));
            WorldObjTransfer transfer = TRANSFERS.get(packet.id());
            if (transfer == null) return;
            transfer.append(packet.offset(), packet.total(), packet.chunk());
            if (!transfer.complete()) return;
            TRANSFERS.remove(packet.id()); REQUESTED.remove(packet.id());
            byte[] bundle = transfer.bytes();
            installVisual(packet.id(), bundle);
            ReplayAssets.recordStructure(packet.id(), bundle);
            if (packet.open() && !ReplayAssets.active()) pendingOpen = packet;
        } catch (IOException | RuntimeException e) { TRANSFERS.remove(packet.id()); error(e.getMessage()); }
    }

    /** Live downloads and replay archives share the same validation and GPU cache budget. */
    private static Visual installVisual(UUID id, byte[] bundle) throws IOException {
        Visual visual = new Visual(WorldObjAsset.decode(bundle), bundle);
        Visual old = VISUALS.put(id, visual);
        if (old != null) old.close();
        while (VISUALS.size() > 64 || (VISUALS.size() > 1
                && VISUALS.values().stream().mapToLong(v -> v.weight).sum() > 128L * 1024 * 1024)) {
            var iterator = VISUALS.entrySet().iterator();
            var entry = iterator.next();
            entry.getValue().close();
            iterator.remove();
        }
        return visual;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (pendingOpen == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pendingOpen.anchor()) instanceof WorldObjBlockEntity block
                && pendingOpen.id().equals(block.assetId())) {
            open(pendingOpen.anchor(), pendingOpen.id()); pendingOpen = null;
        }
    }

    public static void open(BlockPos pos, UUID id) {
        session();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WorldObjBlockEntity block && id.equals(block.assetId()))
            mc.setScreen(new WorldObjEditorScreen(block));
    }

    public static void render(WorldObjBlockEntity block, PoseStack stack, MultiBufferSource buffers, int light) {
        // Sable may create renderable virtual-chunk BEs before NeoForge's ordinary onLoad queue runs.
        track(block);
        render(block, stack, buffers, light, false);
    }

    public static void renderPreview(WorldObjBlockEntity block, PoseStack stack, MultiBufferSource buffers) {
        render(block, stack, buffers, net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, true);
    }

    private static void render(WorldObjBlockEntity block, PoseStack stack, MultiBufferSource buffers, int light, boolean preview) {
        session();
        if (block.assetId() == null) return;
        for (WorldObjBone bone : block.bones()) renderBone(block, bone, stack, buffers, light, preview);
    }

    private static void renderBone(WorldObjBlockEntity block, WorldObjBone bone, PoseStack stack, MultiBufferSource buffers, int light, boolean preview) {
        Visual visual = VISUALS.get(bone.asset());
        if (visual == null && ReplayAssets.active()) {
            byte[] bundle = ReplayAssets.structure(bone.asset());
            if (bundle == null || REPLAY_INVALID.contains(bone.asset())) return;
            try {
                visual = installVisual(bone.asset(), bundle);
            } catch (IOException | RuntimeException error) {
                // Keep a malformed recorded bundle from retrying on every render pass.
                REPLAY_INVALID.add(bone.asset());
                return;
            }
        }
        if (visual == null) {
            long now = System.currentTimeMillis();
            if (now - REQUESTED.getOrDefault(bone.asset(), 0L) > 5000) {
                REQUESTED.put(bone.asset(), now);
                ModNetworking.sendToServer(new WorldObjPackets.Request(block.getBlockPos(), bone.asset()));
            }
            return;
        }
        // A cached asset may have arrived before recording started; archive it when it is seen.
        if (!preview) ReplayAssets.recordStructure(bone.asset(), visual.bundle);
        stack.pushPose(); stack.mulPose(bone.transform().matrix());
        if (preview) visual.renderPreview(stack, buffers);
        else visual.render(stack, buffers, light);
        stack.popPose();
    }

    private static void error(String message) {
        if (Minecraft.getInstance().player != null)
            Minecraft.getInstance().player.displayClientMessage(Component.translatable("message.vsie.world_obj.failed", message), false);
    }
}
