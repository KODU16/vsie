package com.kodu16.vsie.content.worldobj;

import com.kodu16.vsie.content.aeroie_custom.export.RegionExportSelection;
import com.kodu16.vsie.registries.ModNetworking;
import com.kodu16.vsie.registries.vsieBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import java.io.IOException;
import java.util.*;

/** Server-authoritative, preflighted conversion; source blocks survive capture/upload failures. */
public final class WorldObjService {
    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private static final Map<String, Long> REQUESTS = new HashMap<>();
    private static final Map<UUID, PartTransfer> PARTS = new HashMap<>();
    private record PartTransfer(UUID upload, UUID container, BlockPos anchor, String name, ServerLevel level,
                                long expires, WorldObjTransfer transfer) { }
    private WorldObjService() { }

    private static final class Pending {
        final UUID token = UUID.randomUUID();
        final ServerLevel level;
        final RegionExportSelection selection;
        final long expires = System.currentTimeMillis() + 60000;
        final List<BlockState> states;
        final long fingerprint;
        final UUID space;
        final BlockPos anchor;
        final BlockState anchorState;
        WorldObjTransfer transfer;
        Pending(ServerLevel level, RegionExportSelection selection, List<BlockState> states, BlockPos anchor) {
            this.level = level; this.selection = selection; this.states = states;
            space = WorldObjSpace.id(level, selection.first());
            this.anchor = anchor.immutable(); this.anchorState = level.getBlockState(anchor);
            long hash = WorldObjAsset.HASH_SEED;
            for (BlockState state : states) hash = WorldObjAsset.appendState(hash, Block.getId(state));
            fingerprint = hash;
        }
    }

    public static void begin(ServerPlayer player, RegionExportSelection selection, BlockPos anchor) {
        try {
            PENDING.entrySet().removeIf(e -> e.getValue().expires < System.currentTimeMillis());
            Pending previous = PENDING.get(player.getUUID());
            if (previous != null) throw new IOException("A structure capture is already pending; retry in one minute");
            checkSelection(player, selection);
            checkAnchor(player, selection, anchor);
            Pending pending = new Pending(player.serverLevel(), selection, snapshot(player, selection), anchor);
            PENDING.put(player.getUUID(), pending);
            ModNetworking.sendToPlayer(new WorldObjPackets.Capture(pending.token, selection.first(), selection.second()), player);
            player.displayClientMessage(Component.translatable("message.vsie.world_obj.capturing"), true);
        } catch (IOException e) { error(player, e.getMessage()); }
    }

    public static void upload(ServerPlayer player, WorldObjPackets.Upload packet) {
        Pending pending = PENDING.get(player.getUUID());
        if (pending == null || !pending.token.equals(packet.token())) return;
        try {
            // Client capture cancellation never authorizes any world mutation.
            if (packet.total() == 0) { PENDING.remove(player.getUUID()); return; }
            if (pending.level != player.serverLevel() || pending.expires < System.currentTimeMillis()
                    || !holdingTool(player) || packet.fingerprint() != pending.fingerprint)
                throw new IOException("Selection changed or capture expired; source blocks were kept");
            if (pending.transfer == null) pending.transfer = new WorldObjTransfer(packet.total());
            pending.transfer.append(packet.offset(), packet.total(), packet.chunk());
            if (!pending.transfer.complete()) return;
            byte[] bundle = pending.transfer.bytes();
            WorldObjAsset.decode(bundle);
            checkSelection(player, pending.selection);
            checkAnchor(player, pending.selection, pending.anchor);
            if (pending.level.getBlockState(pending.anchor) != pending.anchorState)
                throw new IOException("Anchor location changed during capture; source blocks were kept");
            if (!Objects.equals(pending.space, WorldObjSpace.id(pending.level, pending.selection.first())))
                throw new IOException("The selected ship changed during capture");
            if (!snapshot(player, pending.selection).equals(pending.states)) throw new IOException("Selection changed during capture");
            convert(player, pending, bundle);
            PENDING.remove(player.getUUID());
        } catch (IOException | IllegalArgumentException e) {
            PENDING.remove(player.getUUID()); error(player, e.getMessage());
        }
    }

    /** An external anchor must be empty, nearby, accessible, and in the same world/ship space. */
    private static void checkAnchor(ServerPlayer player, RegionExportSelection selection, BlockPos anchor) throws IOException {
        ServerLevel level = player.serverLevel();
        BlockPos min = selection.min(), max = selection.max();
        boolean inside = anchor.getX() >= min.getX() && anchor.getX() <= max.getX()
                && anchor.getY() >= min.getY() && anchor.getY() <= max.getY()
                && anchor.getZ() >= min.getZ() && anchor.getZ() <= max.getZ();
        if (!WorldObjSpace.loaded(level, anchor) || level.isOutsideBuildHeight(anchor)
                || !Objects.equals(WorldObjSpace.id(level, anchor), WorldObjSpace.id(level, selection.first()))
                || (!inside && (!level.getBlockState(anchor).isAir() || level.getBlockEntity(anchor) != null))
                || !level.mayInteract(player, anchor) || !level.mayInteract(player, BlockPos.containing(WorldObjSpace.worldCenter(level, anchor)))
                || !level.getWorldBorder().isWithinBounds(BlockPos.containing(WorldObjSpace.worldCenter(level, anchor)))
                || player.position().distanceToSqr(WorldObjSpace.worldCenter(level, anchor)) > 64 * 64)
            throw new IOException("Choose an empty anchor beside a block in the same world/ship, or a block inside the selection");
        try { WorldObjCreationPolicy.initialTransform(1, 1, 1, min.getX() - anchor.getX(), min.getY() - anchor.getY(), min.getZ() - anchor.getZ()); }
        catch (IllegalArgumentException e) { throw new IOException("Anchor must be within 256 blocks of the model origin", e); }
        if (!inside && NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, anchor, level.getBlockState(anchor), player)).isCanceled())
            throw new IOException("Block protection denied the anchor location");
    }

    private static void checkSelection(ServerPlayer player, RegionExportSelection selection) throws IOException {
        BlockPos min = selection.min(), max = selection.max();
        if (!selection.isIn(player.serverLevel()) || !holdingTool(player) || !player.mayBuild()
                || selection.volume() > WorldObjAsset.MAX_BLOCKS
                || max.getX() - (long) min.getX() >= 64 || max.getY() - (long) min.getY() >= 64 || max.getZ() - (long) min.getZ() >= 64
                || player.position().distanceToSqr(WorldObjSpace.worldCenter(player.serverLevel(), min)) > 64 * 64
                || player.position().distanceToSqr(WorldObjSpace.worldCenter(player.serverLevel(), max)) > 64 * 64)
            throw new IOException("Select at most 4096 nearby blocks, with each edge at most 64 blocks");
    }

    private static List<BlockState> snapshot(ServerPlayer player, RegionExportSelection selection) throws IOException {
        ServerLevel level = player.serverLevel();
        List<BlockState> states = new ArrayList<>();
        boolean nonAir = false;
        UUID space = WorldObjSpace.id(level, selection.first());
        for (BlockPos pos : positions(selection.min(), selection.max())) {
            BlockPos physical = BlockPos.containing(WorldObjSpace.worldCenter(level, pos));
            if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(physical) || !WorldObjSpace.loaded(level, pos)
                    || !level.mayInteract(player, pos) || !level.mayInteract(player, physical)
                    || !Objects.equals(space, WorldObjSpace.id(level, pos)))
                throw new IOException("Selection must contain accessible, loaded blocks in one world or one Sable ship");
            BlockState state = level.getBlockState(pos);
            if (!state.isAir()) {
                nonAir = true;
                // Waterlogged slabs/stairs still have ordinary baked geometry; capture the block, not its fluid.
                if (state.hasBlockEntity() || state.getRenderShape() != RenderShape.MODEL
                        || state.getDestroySpeed(level, pos) < 0)
                    throw new IOException("Containers, machines, fluids and non-model blocks cannot be converted");
                if (NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, player)).isCanceled())
                    throw new IOException("Block protection denied this selection");
            }
            states.add(state);
        }
        if (!nonAir) throw new IOException("The selection is empty");
        return states;
    }

    private static void convert(ServerPlayer player, Pending pending, byte[] bundle) throws IOException {
        ServerLevel level = pending.level;
        BlockPos anchor = pending.anchor, min = pending.selection.min(), max = pending.selection.max();
        List<BlockPos> positions = positions(min, max);
        UUID id = UUID.randomUUID();
        int w = max.getX() - min.getX() + 1, h = max.getY() - min.getY() + 1, d = max.getZ() - min.getZ() + 1;
        WorldObjSavedData data = WorldObjSavedData.get(level);
        data.put(id, new WorldObjSavedData.Entry(bundle));
        boolean committed = false;
        try {
            // Defer neighbor updates until the whole region is replaced; never create item drops.
            // Install the anchor first so selecting an entire ship never leaves its plot empty.
            if (!level.setBlock(anchor, vsieBlocks.WORLD_OBJ_BLOCK.getDefaultState(), 18)
                    || !(level.getBlockEntity(anchor) instanceof WorldObjBlockEntity block))
                throw new IOException("Could not place OBJ anchor");
            block.initialize(id, w, h, d, min.subtract(anchor));
            for (int i = 0; i < positions.size(); i++) {
                if (!positions.get(i).equals(anchor) && !pending.states.get(i).isAir()
                        && !level.setBlock(positions.get(i), Blocks.AIR.defaultBlockState(), 18))
                    throw new IOException("Could not remove selected block");
            }
            for (BlockPos pos : positions) level.updateNeighborsAt(pos, level.getBlockState(pos).getBlock());
            level.updateNeighborsAt(anchor, level.getBlockState(anchor).getBlock());
            // Validate the final anchor before declaring success, not just before clearing the source.
            if (level.getBlockEntity(anchor) != block || !id.equals(block.assetId()) || data.entry(id) == null)
                throw new IOException("OBJ anchor was removed during conversion");
            // Flush cleared source cells before the asset packet opens and caches the GUI background.
            for (int i = 0; i < positions.size(); i++)
                if (!positions.get(i).equals(anchor) && !pending.states.get(i).isAir())
                    player.connection.send(new net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket(level, positions.get(i)));
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket(level, anchor));
            player.connection.send(block.getUpdatePacket());
            committed = true;
        } finally {
            if (!committed) {
                // Roll back the complete original region if replacement fails midway.
                for (int i = 0; i < positions.size(); i++) level.setBlock(positions.get(i), pending.states.get(i), 18);
                if (!positions.contains(anchor)) level.setBlock(anchor, pending.anchorState, 18);
                data.remove(id);
            }
        }
        RegionExportSelection.clear(player.getMainHandItem());
        RegionExportSelection.clear(player.getOffhandItem());
        sendAsset(player, id, anchor, bundle, true);
        player.displayClientMessage(Component.translatable("message.vsie.world_obj.created"), true);
    }

    public static void request(ServerPlayer player, BlockPos pos, UUID asset) {
        ServerLevel level = player.serverLevel();
        if (!WorldObjSpace.loaded(level, pos) || player.position().distanceToSqr(WorldObjSpace.worldCenter(level, pos)) > 2048D * 2048
                || !(level.getBlockEntity(pos) instanceof WorldObjBlockEntity block)
                || block.bones().stream().noneMatch(b -> b.asset().equals(asset))) return;
        long now = System.currentTimeMillis();
        REQUESTS.entrySet().removeIf(e -> now - e.getValue() > 30000);
        String key = player.getUUID() + ":" + asset;
        if (now - REQUESTS.getOrDefault(key, 0L) < 5000) return;
        REQUESTS.put(key, now);
        var entry = WorldObjSavedData.get(level).entry(asset);
        if (entry != null) sendAsset(player, asset, pos, entry.bundle(), false);
    }

    private static void sendAsset(ServerPlayer player, UUID id, BlockPos pos, byte[] bundle, boolean open) {
        for (int offset = 0; offset < bundle.length; offset += WorldObjAsset.CHUNK_BYTES) {
            byte[] chunk = Arrays.copyOfRange(bundle, offset, Math.min(bundle.length, offset + WorldObjAsset.CHUNK_BYTES));
            ModNetworking.sendToPlayer(new WorldObjPackets.Asset(id, pos, offset, bundle.length, chunk, open), player);
        }
    }

    public static void edit(ServerPlayer player, WorldObjPackets.Edit packet) {
        ServerLevel level = player.serverLevel();
        BlockPos pos = packet.anchor();
        if (!holdingTool(player) || !player.mayBuild() || !WorldObjSpace.loaded(level, pos) || !level.mayInteract(player, pos)
                || !level.mayInteract(player, BlockPos.containing(WorldObjSpace.worldCenter(level, pos)))
                || player.position().distanceToSqr(WorldObjSpace.worldCenter(level, pos)) > 64 * 64
                || !(level.getBlockEntity(pos) instanceof WorldObjBlockEntity block) || !packet.id().equals(block.assetId())) return;
        try {
            if (NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, block.getBlockState(), player)).isCanceled())
                throw new IOException("Block protection denied editing");
            if (packet.delete()) {
                WorldObjBone removed = block.bones().stream().filter(b -> b.id().equals(packet.bone())).findFirst().orElse(null);
                if (removed == null) return;
                block.removeBone(packet.bone());
                if (!removed.asset().equals(block.assetId())
                        && block.bones().stream().noneMatch(b -> b.asset().equals(removed.asset())))
                    purge(level, List.of(removed.asset()));
            } else block.setBoneTransform(packet.bone(), WorldObjTransform.from(packet.transform().values()), false);
        } catch (IOException | IllegalArgumentException e) { error(player, e.getMessage()); }
    }


    private static List<BlockPos> positions(BlockPos min, BlockPos max) {
        List<BlockPos> positions = new ArrayList<>();
        for (int y = min.getY(); y <= max.getY(); y++)
            for (int z = min.getZ(); z <= max.getZ(); z++)
                for (int x = min.getX(); x <= max.getX(); x++) positions.add(new BlockPos(x, y, z));
        return positions;
    }

    /** Each imported part gets a save-owned snapshot and a flat bone, never an external path reference. */
    public static void part(ServerPlayer player, WorldObjPackets.Part packet) {
        try {
            ServerLevel level = player.serverLevel(); BlockPos pos = packet.anchor();
            if (!holdingTool(player) || !player.mayBuild() || !WorldObjSpace.loaded(level, pos)
                    || player.position().distanceToSqr(WorldObjSpace.worldCenter(level, pos)) > 64 * 64
                    || !level.mayInteract(player, pos) || !level.mayInteract(player, BlockPos.containing(WorldObjSpace.worldCenter(level, pos)))
                    || !(level.getBlockEntity(pos) instanceof WorldObjBlockEntity block) || !packet.container().equals(block.assetId())) return;
            if (NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, block.getBlockState(), player)).isCanceled())
                throw new IOException("Protection denied importing a part");
            PARTS.entrySet().removeIf(e -> e.getValue().expires < System.currentTimeMillis());
            if (packet.offset() == 0) PARTS.put(player.getUUID(), new PartTransfer(packet.upload(), packet.container(), pos,
                    packet.name(), level, System.currentTimeMillis() + 60000, new WorldObjTransfer(packet.total())));
            PartTransfer pending = PARTS.get(player.getUUID());
            if (pending == null || pending.level != level || !pending.anchor.equals(pos) || !pending.container.equals(packet.container())
                    || !pending.upload.equals(packet.upload()) || !pending.name.equals(packet.name())) throw new IOException("Invalid part transfer");
            pending.transfer.append(packet.offset(), packet.total(), packet.chunk());
            if (!pending.transfer.complete()) return;
            PARTS.remove(player.getUUID());
            if (block.bones().size() >= 32) throw new IOException("At most 32 flat mesh bones are allowed");
            byte[] bundle = pending.transfer.bytes(); WorldObjAsset asset = WorldObjAsset.decode(bundle);
            UUID id = UUID.randomUUID();
            WorldObjSavedData.get(level).put(id, new WorldObjSavedData.Entry(bundle));
            block.addBone(new WorldObjBone(id, id, pending.name, WorldObjTransform.identity(), asset.bounds()));
            sendAsset(player, id, pos, bundle, false);
        } catch (IOException | IllegalArgumentException e) { PARTS.remove(player.getUUID()); error(player, e.getMessage()); }
    }

    /** Permanent removal invalidates every owned mesh, including an original bone deleted earlier. */
    public static void destroy(ServerLevel level, WorldObjBlockEntity block) {
        Set<UUID> assets = new HashSet<>();
        if (block.assetId() != null) assets.add(block.assetId());
        block.bones().forEach(b -> assets.add(b.asset()));
        PARTS.entrySet().removeIf(e -> e.getValue().container.equals(block.assetId()));
        purge(level, List.copyOf(assets));
    }

    private static void purge(ServerLevel level, List<UUID> assets) {
        var data = WorldObjSavedData.get(level);
        assets.forEach(data::remove);
        REQUESTS.keySet().removeIf(key -> assets.stream().anyMatch(id -> key.endsWith(":" + id)));
        // Notify even clients outside tracking range so cached meshes/textures cannot linger.
        var packet = new WorldObjPackets.Removed(assets);
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers())
            ModNetworking.sendToPlayer(packet, player);
    }

    private static boolean holdingTool(ServerPlayer player) {
        return player.getMainHandItem().getItem() instanceof WorldObjToolItem || player.getOffhandItem().getItem() instanceof WorldObjToolItem;
    }
    private static void error(ServerPlayer player, String reason) {
        player.displayClientMessage(Component.translatable("message.vsie.world_obj.failed", reason), false);
    }
}
