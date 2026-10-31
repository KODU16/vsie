package com.kodu16.vsie.network.fx;

import com.kodu16.vsie.foundation.client.ProjectileVisualClient;
import com.kodu16.vsie.foundation.projectile.ManagedProjectile;
import com.kodu16.vsie.foundation.projectile.ProjectileFxSpec;
import com.kodu16.vsie.vsie;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.ArrayList;
import java.util.List;

/** One-time render configuration, also sent when a player joins an already-active flight. */
public record ProjectileSpawnS2CPacket(ProjectileVisualS2CPacket pose, ResourceLocation entityType, CompoundTag configuration,
                                      int fxStart, int fxEnd, double eyeHeight, List<ProjectileFxSpec> effects) implements CustomPacketPayload {
    public static final Type<ProjectileSpawnS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(vsie.ID,"projectile_spawn"));
    public static final StreamCodec<FriendlyByteBuf,ProjectileSpawnS2CPacket> CODEC = CustomPacketPayload.codec(ProjectileSpawnS2CPacket::encode,ProjectileSpawnS2CPacket::decode);
    private static void encode(ProjectileSpawnS2CPacket p, FriendlyByteBuf b) {
        ProjectileVisualS2CPacket.CODEC.encode(b,p.pose); b.writeResourceLocation(p.entityType); b.writeNbt(p.configuration);
        b.writeVarInt(p.fxStart); b.writeVarInt(p.fxEnd); b.writeDouble(p.eyeHeight); b.writeVarInt(p.effects.size());
        for (var fx : p.effects) {
            b.writeResourceLocation(fx.id()); b.writeFloat(fx.scale()); b.writeFloat(fx.rotX()); b.writeFloat(fx.rotY()); b.writeFloat(fx.rotZ()); b.writeBoolean(fx.alignY());
        }
    }
    private static ProjectileSpawnS2CPacket decode(FriendlyByteBuf b) {
        var pose = ProjectileVisualS2CPacket.CODEC.decode(b); var type = b.readResourceLocation(); var data = b.readNbt();
        int start = b.readVarInt(), end = b.readVarInt(); double eye = b.readDouble(); int count = b.readVarInt();
        if (count < 0 || count > 16) throw new IllegalArgumentException("Invalid projectile FX count");
        var effects = new ArrayList<ProjectileFxSpec>(count);
        for (int i=0;i<count;i++) effects.add(new ProjectileFxSpec(b.readResourceLocation(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readBoolean()));
        return new ProjectileSpawnS2CPacket(pose,type,data == null ? new CompoundTag() : data,start,end,eye,List.copyOf(effects));
    }
    public static void send(ManagedProjectile flight, ServerPlayer only) {
        var packet = new ProjectileSpawnS2CPacket(ProjectileVisualS2CPacket.of(flight,false),BuiltInRegistries.ENTITY_TYPE.getKey(flight.type),
                flight.configuration,flight.fxStart,flight.fxEnd,flight.eyeHeight,flight.effects);
        if (only != null) PacketDistributor.sendToPlayer(only,packet);
        else for (var player : flight.level.players()) PacketDistributor.sendToPlayer(player,packet);
    }
    public static void handle(ProjectileSpawnS2CPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ProjectileVisualClient.spawn(packet));
    }
    @Override public Type<ProjectileSpawnS2CPacket> type() { return TYPE; }
}
