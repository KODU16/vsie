package com.kodu16.vsie.content.controlseat.automatic;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server validates the open menu, distance and all bounds before applying editable IFF/shield settings. */
public record AutomaticSeatSettingsPacket(BlockPos pos,String enemy,String ally,int hits,int recoverySeconds,double weaponStrength)
        implements CustomPacketPayload {
    public static final Type<AutomaticSeatSettingsPacket> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("vsie","automatic_seat_settings"));
    public static final StreamCodec<FriendlyByteBuf,AutomaticSeatSettingsPacket> CODEC=CustomPacketPayload.codec(
            (packet,buf) -> {buf.writeBlockPos(packet.pos);buf.writeUtf(packet.enemy,64);buf.writeUtf(packet.ally,64);
                buf.writeVarInt(packet.hits);buf.writeVarInt(packet.recoverySeconds);buf.writeDouble(packet.weaponStrength);},
            buf -> new AutomaticSeatSettingsPacket(buf.readBlockPos(),buf.readUtf(64),buf.readUtf(64),buf.readVarInt(),buf.readVarInt(),buf.readDouble()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    public static void handle(AutomaticSeatSettingsPacket packet,IPayloadContext context) {
        context.enqueueWork(() -> {
            var player=context.player();
            if (!(player.containerMenu instanceof AutomaticControlSeatMenu menu) || !menu.pos.equals(packet.pos)
                    || !menu.stillValid(player) || packet.hits < 1 || packet.hits > 100000
                    || packet.recoverySeconds < 1 || packet.recoverySeconds > 3600
                    || !Double.isFinite(packet.weaponStrength) || packet.weaponStrength <= 0.0D
                    || packet.weaponStrength > 1000.0D) return;
            if (player.level().getBlockEntity(packet.pos) instanceof AutomaticControlSeatBlockEntity seat)
                seat.configure(packet.enemy,packet.ally,packet.hits,packet.recoverySeconds,packet.weaponStrength);
        });
    }
}

