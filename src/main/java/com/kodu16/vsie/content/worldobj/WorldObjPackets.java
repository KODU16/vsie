package com.kodu16.vsie.content.worldobj;

import com.kodu16.vsie.content.aeroie_custom.client.WorldObjClient;
import com.kodu16.vsie.vsie;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.UUID;
import java.util.List;
import java.util.ArrayList;

/** Small, bounded packets keep save-local capture, asset download, and live edits separate. */
public final class WorldObjPackets {
    private WorldObjPackets() { }
    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> id(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(vsie.ID, "world_obj_" + name));
    }

    public record Capture(UUID token, BlockPos first, BlockPos second) implements CustomPacketPayload {
        public static final Type<Capture> TYPE = id("capture");
        public static final StreamCodec<FriendlyByteBuf, Capture> CODEC = CustomPacketPayload.codec(
                (p, b) -> { b.writeUUID(p.token); b.writeBlockPos(p.first); b.writeBlockPos(p.second); },
                b -> new Capture(b.readUUID(), b.readBlockPos(), b.readBlockPos()));
        public static void handle(Capture p, IPayloadContext c) { c.enqueueWork(() -> WorldObjClient.capture(p)); }
        @Override public Type<Capture> type() { return TYPE; }
    }

    public record Upload(UUID token, long fingerprint, int offset, int total, byte[] chunk) implements CustomPacketPayload {
        public static final Type<Upload> TYPE = id("upload");
        public static final StreamCodec<FriendlyByteBuf, Upload> CODEC = CustomPacketPayload.codec(
                (p, b) -> { b.writeUUID(p.token); b.writeLong(p.fingerprint); b.writeVarInt(p.offset); b.writeVarInt(p.total); b.writeByteArray(p.chunk); },
                b -> new Upload(b.readUUID(), b.readLong(), b.readVarInt(), b.readVarInt(), b.readByteArray(WorldObjAsset.CHUNK_BYTES)));
        public static void handle(Upload p, IPayloadContext c) {
            c.enqueueWork(() -> { if (c.player() instanceof ServerPlayer player) WorldObjService.upload(player, p); });
        }
        @Override public Type<Upload> type() { return TYPE; }
    }

    public record Request(BlockPos anchor, UUID asset) implements CustomPacketPayload {
        public static final Type<Request> TYPE = id("request");
        public static final StreamCodec<FriendlyByteBuf, Request> CODEC = CustomPacketPayload.codec(
                (p, b) -> { b.writeBlockPos(p.anchor); b.writeUUID(p.asset); }, b -> new Request(b.readBlockPos(), b.readUUID()));
        public static void handle(Request p, IPayloadContext c) {
            c.enqueueWork(() -> { if (c.player() instanceof ServerPlayer player) WorldObjService.request(player, p.anchor, p.asset); });
        }
        @Override public Type<Request> type() { return TYPE; }
    }

    public record Asset(UUID id, BlockPos anchor, int offset, int total, byte[] chunk, boolean open) implements CustomPacketPayload {
        public static final Type<Asset> TYPE = WorldObjPackets.id("asset");
        public static final StreamCodec<FriendlyByteBuf, Asset> CODEC = CustomPacketPayload.codec(
                (p, b) -> { b.writeUUID(p.id); b.writeBlockPos(p.anchor); b.writeVarInt(p.offset); b.writeVarInt(p.total); b.writeByteArray(p.chunk); b.writeBoolean(p.open); },
                b -> new Asset(b.readUUID(), b.readBlockPos(), b.readVarInt(), b.readVarInt(), b.readByteArray(WorldObjAsset.CHUNK_BYTES), b.readBoolean()));
        public static void handle(Asset p, IPayloadContext c) { c.enqueueWork(() -> WorldObjClient.accept(p)); }
        @Override public Type<Asset> type() { return TYPE; }
    }

    public record Edit(BlockPos anchor, UUID id, UUID bone, WorldObjTransform transform, boolean delete) implements CustomPacketPayload {
        public static final Type<Edit> TYPE = WorldObjPackets.id("edit");
        public static final StreamCodec<FriendlyByteBuf, Edit> CODEC = CustomPacketPayload.codec(
                (p, b) -> { b.writeBlockPos(p.anchor); b.writeUUID(p.id); b.writeUUID(p.bone); for (float v : p.transform.values()) b.writeFloat(v); b.writeBoolean(p.delete); },
                b -> {
                    BlockPos pos = b.readBlockPos(); UUID id = b.readUUID(), bone = b.readUUID(); float[] v = new float[12];
                    for (int i = 0; i < 12; i++) v[i] = b.readFloat();
                    // Validate in the handler so a bad edit is refused without disconnecting a player.
                    return new Edit(pos, id, bone, new WorldObjTransform(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11]), b.readBoolean());
                });
        public static void handle(Edit p, IPayloadContext c) {
            c.enqueueWork(() -> { if (c.player() instanceof ServerPlayer player) WorldObjService.edit(player, p); });
        }
        @Override public Type<Edit> type() { return TYPE; }
    }

    /** Destruction releases client mesh, texture and in-flight transfer caches as well as save data. */
    public record Removed(List<UUID> assets) implements CustomPacketPayload {
        public Removed { assets = List.copyOf(assets); if (assets.size() > 33) throw new IllegalArgumentException("Asset limit"); }
        public static final Type<Removed> TYPE = id("removed");
        public static final StreamCodec<FriendlyByteBuf, Removed> CODEC = CustomPacketPayload.codec(
                (p, b) -> { b.writeVarInt(p.assets.size()); p.assets.forEach(b::writeUUID); },
                b -> {
                    int count = b.readVarInt();
                    if (count < 0 || count > 33) throw new IllegalArgumentException("Asset limit");
                    List<UUID> assets = new ArrayList<>();
                    for (int i = 0; i < count; i++) assets.add(b.readUUID());
                    return new Removed(assets);
                });
        public static void handle(Removed p, IPayloadContext c) { c.enqueueWork(() -> WorldObjClient.remove(p.assets)); }
        @Override public Type<Removed> type() { return TYPE; }
    }

    public record Part(BlockPos anchor, UUID container, UUID upload, String name, int offset, int total, byte[] chunk) implements CustomPacketPayload {
        public static final Type<Part> TYPE = id("part");
        public static final StreamCodec<FriendlyByteBuf, Part> CODEC = CustomPacketPayload.codec(
                (p, b) -> { b.writeBlockPos(p.anchor); b.writeUUID(p.container); b.writeUUID(p.upload); b.writeUtf(p.name, 64);
                    b.writeVarInt(p.offset); b.writeVarInt(p.total); b.writeByteArray(p.chunk); },
                b -> new Part(b.readBlockPos(), b.readUUID(), b.readUUID(), b.readUtf(64), b.readVarInt(), b.readVarInt(), b.readByteArray(WorldObjAsset.CHUNK_BYTES)));
        public static void handle(Part p, IPayloadContext c) {
            c.enqueueWork(() -> { if (c.player() instanceof ServerPlayer player) WorldObjService.part(player, p); });
        }
        @Override public Type<Part> type() { return TYPE; }
    }
}
