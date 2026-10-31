package com.kodu16.vsie.network.aeroie_custom;

import com.kodu16.vsie.content.aeroie_custom.CustomToolModes;
import com.kodu16.vsie.vsie;
import com.kodu16.vsie.content.aeroie_custom.CustomTerminalPermissions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server-authoritative cycling never trusts a client-supplied item, stack count or saved tool state. */
public record SwitchCustomToolC2SPacket(InteractionHand hand, int slot, int sourceMode, int targetMode) implements CustomPacketPayload {
    public static final Type<SwitchCustomToolC2SPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(vsie.ID, "switch_custom_tool"));
    public static final StreamCodec<FriendlyByteBuf, SwitchCustomToolC2SPacket> CODEC = CustomPacketPayload.codec(
            (packet, buffer) -> { buffer.writeEnum(packet.hand); buffer.writeVarInt(packet.slot); buffer.writeVarInt(packet.sourceMode); buffer.writeVarInt(packet.targetMode); },
            buffer -> new SwitchCustomToolC2SPacket(buffer.readEnum(InteractionHand.class), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt()));
    public static void handle(SwitchCustomToolC2SPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player) || player.isSpectator() || !player.isAlive()
                    || packet.slot < 0 || packet.slot > 8 || player.getInventory().selected != packet.slot
                    || packet.targetMode < 0 || packet.targetMode >= CustomToolModes.COUNT) return;
            // The server rejects restricted target modes even for crafted client packets.
            if (!CustomTerminalPermissions.allowsMode(player, packet.targetMode)) return;
            var stack = player.getItemInHand(packet.hand);
            if (stack.getCount() != 1 || CustomToolModes.index(stack) != packet.sourceMode || packet.sourceMode < 0) return;
            // Checking the opening slot/mode prevents a delayed menu choice from replacing another held item.
            player.setItemInHand(packet.hand, CustomToolModes.switchTo(stack, packet.targetMode));
            player.inventoryMenu.broadcastChanges();
        });
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
