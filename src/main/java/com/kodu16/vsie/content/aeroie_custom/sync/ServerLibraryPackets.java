package com.kodu16.vsie.content.aeroie_custom.sync;

import com.kodu16.vsie.vsie;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.*;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** An offered content hash is the only downloadable resource; clients never supply filesystem paths. */
public final class ServerLibraryPackets {
    public static final int CHUNK_BYTES = 24_000;
    private ServerLibraryPackets() { }
    public record Offer(String hash, int size) implements CustomPacketPayload {
        public static final Type<Offer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(vsie.ID,"server_library_offer"));
        public static final StreamCodec<FriendlyByteBuf,Offer> CODEC = CustomPacketPayload.codec(
                (p,b) -> { b.writeUtf(p.hash,64); b.writeVarInt(p.size); }, b -> new Offer(b.readUtf(64),b.readVarInt()));
        public static void handle(Offer packet, IPayloadContext context) {
            // Capture the originating listener before queueing so an old connection cannot target a new session.
            ClientAccess.offer(packet, context);
        }
        @Override public Type<Offer> type() { return TYPE; }
    }
    public record Request(String hash) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(vsie.ID,"server_library_request"));
        public static final StreamCodec<FriendlyByteBuf,Request> CODEC = CustomPacketPayload.codec(
                (p,b) -> b.writeUtf(p.hash,64), b -> new Request(b.readUtf(64)));
        public static void handle(Request packet, IPayloadContext context) {
            context.enqueueWork(() -> { if (context.player() instanceof ServerPlayer player) ServerLibrarySync.request(player,packet.hash); });
        }
        @Override public Type<Request> type() { return TYPE; }
    }
    public record Chunk(String hash, int total, int offset, byte[] bytes) implements CustomPacketPayload {
        public static final Type<Chunk> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(vsie.ID,"server_library_chunk"));
        public static final StreamCodec<FriendlyByteBuf,Chunk> CODEC = CustomPacketPayload.codec(
                (p,b) -> { b.writeUtf(p.hash,64); b.writeVarInt(p.total); b.writeVarInt(p.offset); b.writeByteArray(p.bytes); },
                b -> new Chunk(b.readUtf(64),b.readVarInt(),b.readVarInt(),b.readByteArray(CHUNK_BYTES)));
        public static void handle(Chunk packet, IPayloadContext context) { ClientAccess.chunk(packet, context); }
        @Override public Type<Chunk> type() { return TYPE; }
    }
    @OnlyIn(Dist.CLIENT)
    private static final class ClientAccess {
        static void offer(Offer packet, IPayloadContext context) {
            var connection = context.listener().getConnection();
            context.enqueueWork(() -> com.kodu16.vsie.content.aeroie_custom.client.ServerLibraryClient.offer(packet, connection));
        }
        static void chunk(Chunk packet, IPayloadContext context) {
            var connection = context.listener().getConnection();
            context.enqueueWork(() -> com.kodu16.vsie.content.aeroie_custom.client.ServerLibraryClient.chunk(packet, connection));
        }
    }
}
