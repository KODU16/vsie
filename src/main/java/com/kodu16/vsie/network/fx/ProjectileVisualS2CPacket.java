package com.kodu16.vsie.network.fx;

import com.kodu16.vsie.foundation.client.ProjectileVisualClient;
import com.kodu16.vsie.foundation.projectile.ManagedProjectile;
import com.kodu16.vsie.vsie;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.UUID;

/** Frequent motion only; immutable model/FX configuration travels in the separate spawn packet. */
public record ProjectileVisualS2CPacket(ResourceLocation dimension, UUID projectile, long tick, boolean stopped,
                                       Vec3 position, Vec3 velocity, float yaw, float pitch, int age) implements CustomPacketPayload {
    public static final Type<ProjectileVisualS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(vsie.ID,"projectile_visual"));
    public static final StreamCodec<FriendlyByteBuf,ProjectileVisualS2CPacket> CODEC = CustomPacketPayload.codec(ProjectileVisualS2CPacket::encode,ProjectileVisualS2CPacket::decode);
    private static void vector(FriendlyByteBuf b, Vec3 v) { b.writeDouble(v.x); b.writeDouble(v.y); b.writeDouble(v.z); }
    private static Vec3 vector(FriendlyByteBuf b) { return new Vec3(b.readDouble(),b.readDouble(),b.readDouble()); }
    private static void encode(ProjectileVisualS2CPacket p, FriendlyByteBuf b) {
        b.writeResourceLocation(p.dimension); b.writeUUID(p.projectile); b.writeLong(p.tick); b.writeBoolean(p.stopped);
        vector(b,p.position); vector(b,p.velocity); b.writeFloat(p.yaw); b.writeFloat(p.pitch); b.writeVarInt(p.age);
    }
    private static ProjectileVisualS2CPacket decode(FriendlyByteBuf b) {
        return new ProjectileVisualS2CPacket(b.readResourceLocation(),b.readUUID(),b.readLong(),b.readBoolean(),
                vector(b),vector(b),b.readFloat(),b.readFloat(),b.readVarInt());
    }
    public static ProjectileVisualS2CPacket of(ManagedProjectile flight, boolean stopped) {
        return new ProjectileVisualS2CPacket(flight.level.dimension().location(),flight.id,flight.level.getServer().getTickCount(),
                stopped,flight.visualPosition(),stopped ? Vec3.ZERO : flight.velocity,flight.yaw(),flight.pitch(),flight.lifetime.age());
    }
    public static void send(ManagedProjectile flight, boolean stopped) {
        var packet = of(flight,stopped);
        // All same-dimension players still receive offscreen trails; no view-distance filter or terrain ticket.
        for (var player : flight.level.players()) PacketDistributor.sendToPlayer(player,packet);
    }
    public static void handle(ProjectileVisualS2CPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ProjectileVisualClient.accept(packet));
    }
    @Override public Type<ProjectileVisualS2CPacket> type() { return TYPE; }
}
