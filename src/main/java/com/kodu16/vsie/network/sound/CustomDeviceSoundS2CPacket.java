package com.kodu16.vsie.network.sound;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** A single actual muzzle discharge, scoped to recipients in the firing dimension. */
public record CustomDeviceSoundS2CPacket(String path, double x, double y, double z) implements CustomPacketPayload {
    public static final Type<CustomDeviceSoundS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("vsie", "custom_device_sound"));
    public static final StreamCodec<FriendlyByteBuf, CustomDeviceSoundS2CPacket> CODEC =
            CustomPacketPayload.codec(CustomDeviceSoundS2CPacket::write, CustomDeviceSoundS2CPacket::read);
    private void write(FriendlyByteBuf buf) { buf.writeUtf(path, 512); buf.writeDouble(x); buf.writeDouble(y); buf.writeDouble(z); }
    private static CustomDeviceSoundS2CPacket read(FriendlyByteBuf buf) {
        return new CustomDeviceSoundS2CPacket(buf.readUtf(512), buf.readDouble(), buf.readDouble(), buf.readDouble());
    }
    public static void handle(CustomDeviceSoundS2CPacket packet, IPayloadContext context) { Client.handle(packet, context); }
    // Keep audio engine types out of dedicated-server class initialization.
    private static final class Client {
        static void handle(CustomDeviceSoundS2CPacket packet, IPayloadContext context) {
            context.enqueueWork(() -> com.kodu16.vsie.content.aeroie_custom.client.CustomDeviceAudio.playShot(packet));
        }
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
