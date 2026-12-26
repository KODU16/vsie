package com.kodu16.vsie.network.aeroie_custom;

import com.kodu16.vsie.content.aeroie_custom.*;
import com.kodu16.vsie.content.aeroie_custom.crafting.*;
import com.kodu16.vsie.vsie;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.*;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Authoring publishes operator-only snapshots; menu entries always flow from server to client. */
public final class CustomCraftingPackets {
    private CustomCraftingPackets() { }
    public record Publish(String json) implements CustomPacketPayload {
        public static final Type<Publish> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(vsie.ID, "publish_custom_recipe"));
        public static final StreamCodec<FriendlyByteBuf, Publish> CODEC = CustomPacketPayload.codec(
                (packet, buffer) -> buffer.writeUtf(packet.json, CustomDeviceDefinition.MAX_JSON_LENGTH),
                buffer -> new Publish(buffer.readUtf(CustomDeviceDefinition.MAX_JSON_LENGTH)));
        public static void handle(Publish packet, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player) || !CustomTerminalPermissions.allowed(player)) return;
                try {
                    var definition = CustomDeviceDefinition.fromJson(packet.json);
                    CustomCraftingCatalog.get(player.serverLevel()).publish(definition);
                    com.kodu16.vsie.content.aeroie_custom.sync.ServerLibrarySync.refresh(player.server);
                    // Confirm server acceptance separately from the subsequent resource distribution.
                    player.displayClientMessage(Component.translatable("message.vsie.server_library.published",
                            definition.name).withStyle(net.minecraft.ChatFormatting.AQUA), false);
                }
                catch (IllegalArgumentException e) {
                    player.displayClientMessage(Component.translatable("screen.vsie.custom_crafting.publish_failed", e.getMessage()).withStyle(net.minecraft.ChatFormatting.AQUA), false);
                }
            });
        }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Entry(int menuId, int index, String json) implements CustomPacketPayload {
        public static final Type<Entry> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(vsie.ID, "custom_recipe_entry"));
        public static final StreamCodec<FriendlyByteBuf, Entry> CODEC = CustomPacketPayload.codec(
                (packet, buffer) -> { buffer.writeVarInt(packet.menuId); buffer.writeVarInt(packet.index);
                    buffer.writeUtf(packet.json, CustomDeviceDefinition.MAX_JSON_LENGTH); },
                buffer -> new Entry(buffer.readVarInt(), buffer.readVarInt(), buffer.readUtf(CustomDeviceDefinition.MAX_JSON_LENGTH)));
        public static void handle(Entry packet, IPayloadContext context) { context.enqueueWork(() -> ClientAccess.receive(packet)); }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    @OnlyIn(Dist.CLIENT)
    private static final class ClientAccess {
        static void receive(Entry packet) {
            var player = net.minecraft.client.Minecraft.getInstance().player;
            if (player == null || !(player.containerMenu instanceof CustomCraftingMenu menu) || menu.containerId != packet.menuId) return;
            try { menu.receiveEntry(packet.index, CustomDeviceDefinition.fromJson(packet.json)); }
            catch (IllegalArgumentException ignored) { }
        }
    }
}
