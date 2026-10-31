package com.kodu16.vsie.network.misc;

import com.kodu16.vsie.vsie;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.UUID;

/** Emitted only on an actual mass change; clients animate locally without per-frame network traffic. */
public record EnemyMassChangeS2CPacket(ResourceLocation dimension, UUID ship, BlockPos core,
                                      long tick, double delta, Vec3 center) implements CustomPacketPayload {
    public static final Type<EnemyMassChangeS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(vsie.ID, "enemy_mass_change"));
    public static final StreamCodec<FriendlyByteBuf, EnemyMassChangeS2CPacket> CODEC =
            CustomPacketPayload.codec(EnemyMassChangeS2CPacket::encode, EnemyMassChangeS2CPacket::decode);
    private static void encode(EnemyMassChangeS2CPacket packet, FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(packet.dimension);
        buffer.writeUUID(packet.ship);
        buffer.writeBlockPos(packet.core);
        buffer.writeLong(packet.tick);
        buffer.writeDouble(packet.delta);
        buffer.writeDouble(packet.center.x);
        buffer.writeDouble(packet.center.y);
        buffer.writeDouble(packet.center.z);
    }
    private static EnemyMassChangeS2CPacket decode(FriendlyByteBuf buffer) {
        return new EnemyMassChangeS2CPacket(buffer.readResourceLocation(), buffer.readUUID(), buffer.readBlockPos(),
                buffer.readLong(), buffer.readDouble(), new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()));
    }
    public static void handle(EnemyMassChangeS2CPacket packet, IPayloadContext context) { ClientHandler.handle(packet, context); }
    private static final class ClientHandler {
        // Isolate rendering references from the payload type also loaded by dedicated servers.
        private static void handle(EnemyMassChangeS2CPacket packet, IPayloadContext context) {
            context.enqueueWork(() -> com.kodu16.vsie.content.misc.enemy_core.client.EnemyMassChangeRenderer.accept(packet));
        }
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
