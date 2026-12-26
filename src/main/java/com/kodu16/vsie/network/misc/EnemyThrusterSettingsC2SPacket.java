package com.kodu16.vsie.network.misc;

import com.kodu16.vsie.content.misc.enemy_thruster.EnemyThrusterBlockEntity;
import com.kodu16.vsie.content.misc.enemy_thruster.EnemyThrusterContainerMenu;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.vsie;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record EnemyThrusterSettingsC2SPacket(
        BlockPos pos, double maxTrailLength, double retentionSeconds
) implements CustomPacketPayload {
    public static final Type<EnemyThrusterSettingsC2SPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(vsie.ID, "enemy_thruster_settings")
    );
    public static final StreamCodec<FriendlyByteBuf, EnemyThrusterSettingsC2SPacket> STREAM_CODEC =
            CustomPacketPayload.codec(EnemyThrusterSettingsC2SPacket::encode, EnemyThrusterSettingsC2SPacket::decode);

    private static void encode(EnemyThrusterSettingsC2SPacket packet, FriendlyByteBuf buffer) {
        buffer.writeBlockPos(packet.pos);
        buffer.writeDouble(packet.maxTrailLength);
        buffer.writeDouble(packet.retentionSeconds);
    }

    private static EnemyThrusterSettingsC2SPacket decode(FriendlyByteBuf buffer) {
        return new EnemyThrusterSettingsC2SPacket(
                buffer.readBlockPos(), buffer.readDouble(), buffer.readDouble()
        );
    }

    public static void handle(EnemyThrusterSettingsC2SPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)
                    || !(player.containerMenu instanceof EnemyThrusterContainerMenu menu)
                    || !menu.getBlockPosition().equals(packet.pos)
                    || !Double.isFinite(packet.maxTrailLength)
                    || !Double.isFinite(packet.retentionSeconds) || packet.retentionSeconds < 0) {
                return;
            }
            BlockEntity blockEntity = player.serverLevel().getBlockEntity(packet.pos);
            if (!(blockEntity instanceof EnemyThrusterBlockEntity thruster)) {
                return;
            }
            SubLevel subLevel = ServerShipUtils.getSubLevelAtBlockPos(player.serverLevel(), packet.pos);
            if (player.position().distanceToSqr(ServerShipUtils.getBlockCenterWorld(subLevel, packet.pos)) > 64.0D) {
                return;
            }
            // Function: server-side clamping rejects numeric abuse while permitting valid GUI settings.
            thruster.setMaxTrailLength(packet.maxTrailLength);
            thruster.setTrailRetentionSeconds(packet.retentionSeconds);
        });
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
