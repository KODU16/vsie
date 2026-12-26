package com.kodu16.vsie.network.fx;

import com.kodu16.vsie.vsie;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.UUID;

/** The one-shot destruction flash is independent of ship/entity tracking distance. */
public record EnemyDestructionS2CPacket(ResourceLocation dimension, UUID ship, Vec3 center, double radius, boolean retainWreck)
        implements CustomPacketPayload {
    public static final Type<EnemyDestructionS2CPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(vsie.ID, "enemy_destruction"));
    public static final StreamCodec<FriendlyByteBuf, EnemyDestructionS2CPacket> CODEC = CustomPacketPayload.codec(
            (packet, buffer) -> {
                buffer.writeResourceLocation(packet.dimension); buffer.writeUUID(packet.ship);
                buffer.writeDouble(packet.center.x); buffer.writeDouble(packet.center.y); buffer.writeDouble(packet.center.z);
                buffer.writeDouble(packet.radius); buffer.writeBoolean(packet.retainWreck);
            },
            buffer -> new EnemyDestructionS2CPacket(buffer.readResourceLocation(), buffer.readUUID(),
                    new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()), buffer.readDouble(),buffer.readBoolean()));

    public static void send(ServerSubLevel ship) { send(ship,true); }

    /** Destruction flashes can be played without classifying a vanished friendly ship as a wreck. */
    public static void send(ServerSubLevel ship,boolean retainWreck) {
        var bounds = ship.boundingBox();
        var center = bounds.center();
        double radius = Math.max(bounds.width(), Math.max(bounds.height(), bounds.length())) * .5;
        if (!(radius > 0) || !Double.isFinite(radius) || !center.isFinite()) return;
        var packet = new EnemyDestructionS2CPacket(ship.getLevel().dimension().location(), ship.getUniqueId(),
                new Vec3(center.x, center.y, center.z), radius,retainWreck);
        for (var player : ship.getLevel().players()) PacketDistributor.sendToPlayer(player, packet);
    }

    public static void handle(EnemyDestructionS2CPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientHandler.accept(packet));
    }

    private static final class ClientHandler {
        static void accept(EnemyDestructionS2CPacket packet) {
            com.kodu16.vsie.content.misc.enemy_core.client.EnemyDestructionEffects.accept(packet);
        }
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
