package com.kodu16.vsie.network.aeroie_custom;

import com.kodu16.vsie.content.aeroie_custom.export.RegionExportSelection;
import com.kodu16.vsie.content.aeroie_custom.export.RegionObjExportToolItem;
import com.kodu16.vsie.vsie;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** A successful client file export clears only its matching server-side tool selection. */
public record ClearRegionExportSelectionC2SPacket(int slot, ResourceLocation dimension, BlockPos first, BlockPos second)
        implements CustomPacketPayload {
    public static final Type<ClearRegionExportSelectionC2SPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(vsie.ID, "clear_region_export_selection"));
    public static final StreamCodec<FriendlyByteBuf, ClearRegionExportSelectionC2SPacket> CODEC = CustomPacketPayload.codec(
            (packet, buffer) -> {
                buffer.writeVarInt(packet.slot); buffer.writeResourceLocation(packet.dimension);
                buffer.writeBlockPos(packet.first); buffer.writeBlockPos(packet.second);
            }, buffer -> new ClearRegionExportSelectionC2SPacket(buffer.readVarInt(), buffer.readResourceLocation(),
                    buffer.readBlockPos(), buffer.readBlockPos()));

    public static void handle(ClearRegionExportSelectionC2SPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)
                    || !((packet.slot >= 0 && packet.slot <= 8) || packet.slot == 40)) return;
            var stack = player.getInventory().getItem(packet.slot);
            // Delayed completion must never erase a different item or a newly selected region.
            if (!(stack.getItem() instanceof RegionObjExportToolItem)) return;
            var expected = new RegionExportSelection(packet.dimension, packet.first, packet.second);
            if (RegionExportSelection.complete(stack).filter(expected::equals).isEmpty()) return;
            RegionExportSelection.clear(stack);
            player.inventoryMenu.broadcastChanges();
        });
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
