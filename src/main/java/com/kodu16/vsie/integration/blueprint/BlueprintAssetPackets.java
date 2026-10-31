package com.kodu16.vsie.integration.blueprint;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceBlockEntity;
import com.kodu16.vsie.content.worldobj.*;
import com.kodu16.vsie.registries.ModNetworking;
import com.kodu16.vsie.vsie;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.*;

/** A client may download only a package referenced by a nearby loaded device, never an arbitrary file. */
public final class BlueprintAssetPackets {
    private static final Map<UUID, Long> REQUESTS = new HashMap<>();
    private BlueprintAssetPackets() { }
    public record Request(BlockPos pos, String hash) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(vsie.ID, "blueprint_custom_request"));
        public static final StreamCodec<FriendlyByteBuf, Request> CODEC = CustomPacketPayload.codec(
                (p, b) -> { b.writeBlockPos(p.pos); b.writeUtf(p.hash, 64); }, b -> new Request(b.readBlockPos(), b.readUtf(64)));
        public static void handle(Request packet, IPayloadContext context) {
            context.enqueueWork(() -> { if (context.player() instanceof ServerPlayer player) download(player, packet); });
        }
        @Override public Type<Request> type() { return TYPE; }
    }
    public record Chunk(String hash, int offset, int total, byte[] bytes) implements CustomPacketPayload {
        public static final Type<Chunk> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(vsie.ID, "blueprint_custom_chunk"));
        public static final StreamCodec<FriendlyByteBuf, Chunk> CODEC = CustomPacketPayload.codec(
                (p, b) -> { b.writeUtf(p.hash, 64); b.writeVarInt(p.offset); b.writeVarInt(p.total); b.writeByteArray(p.bytes); },
                b -> new Chunk(b.readUtf(64), b.readVarInt(), b.readVarInt(), b.readByteArray(WorldObjAsset.CHUNK_BYTES)));
        public static void handle(Chunk packet, IPayloadContext context) {
            context.enqueueWork(() -> BlueprintAssetsClient.accept(packet));
        }
        @Override public Type<Chunk> type() { return TYPE; }
    }
    private static void download(ServerPlayer player, Request request) {
        var level = player.serverLevel();
        if (!request.hash.matches("[a-f0-9]{64}") || !WorldObjSpace.loaded(level, request.pos)
                || player.position().distanceToSqr(WorldObjSpace.worldCenter(level, request.pos)) > 2048D * 2048
                || !(level.getBlockEntity(request.pos) instanceof CustomDeviceBlockEntity device)
                || !BlueprintCustomAssets.hash(device.getDefinition()).filter(request.hash::equals).isPresent()) return;
        long now = System.currentTimeMillis();
        if (now - REQUESTS.getOrDefault(player.getUUID(), 0L) < 1000) return;
        REQUESTS.put(player.getUUID(), now);
        byte[] bundle = BlueprintCustomSavedData.get(level).get(request.hash);
        if (bundle == null) return;
        for (int offset = 0; offset < bundle.length; offset += WorldObjAsset.CHUNK_BYTES)
            ModNetworking.sendToPlayer(new Chunk(request.hash, offset, bundle.length,
                    Arrays.copyOfRange(bundle, offset, Math.min(bundle.length, offset + WorldObjAsset.CHUNK_BYTES))), player);
    }
}
