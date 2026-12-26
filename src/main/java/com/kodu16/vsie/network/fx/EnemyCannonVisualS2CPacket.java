package com.kodu16.vsie.network.fx;

import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.vsie;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Native CBC keeps authoritative physics; its visual stream does not depend on entity tracking distance. */
public record EnemyCannonVisualS2CPacket(ProjectileVisualS2CPacket pose) implements CustomPacketPayload {
    public static final Type<EnemyCannonVisualS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(vsie.ID, "enemy_cannon_visual"));
    public static final StreamCodec<FriendlyByteBuf, EnemyCannonVisualS2CPacket> CODEC = CustomPacketPayload.codec(
            (packet, buffer) -> ProjectileVisualS2CPacket.CODEC.encode(buffer, packet.pose),
            buffer -> new EnemyCannonVisualS2CPacket(ProjectileVisualS2CPacket.CODEC.decode(buffer)));

    public static void send(Entity entity, boolean stopped, ServerPlayer only) {
        if (!(entity.level() instanceof ServerLevel level)) return;
        Vec3 position = entity.getEyePosition();
        var ship = ServerShipUtils.getSubLevelAtBlockPos(level, entity.blockPosition());
        if (ship != null) position = ship.logicalPose().transformPosition(position);
        var pose = new ProjectileVisualS2CPacket(level.dimension().location(), entity.getUUID(), level.getServer().getTickCount(),
                stopped, position, stopped ? Vec3.ZERO : entity.getDeltaMovement(), entity.getYRot(), entity.getXRot(), entity.tickCount);
        var packet = new EnemyCannonVisualS2CPacket(pose);
        if (only != null) PacketDistributor.sendToPlayer(only, packet);
        else for (var player : level.players()) PacketDistributor.sendToPlayer(player, packet);
    }

    public static void handle(EnemyCannonVisualS2CPacket packet, IPayloadContext context) { ClientHandler.handle(packet, context); }
    private static final class ClientHandler {
        static void handle(EnemyCannonVisualS2CPacket packet, IPayloadContext context) {
            context.enqueueWork(() -> com.kodu16.vsie.foundation.client.ProjectileVisualClient.acceptCbc(packet.pose));
        }
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
