package com.kodu16.vsie.network.controlseat.S2C;

import com.kodu16.vsie.content.controlseat.client.ControlSeatClientData;
import com.kodu16.vsie.content.controlseat.client.Input.ClientDataManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public class NearbyShipsS2CPacket implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<NearbyShipsS2CPacket> TYPE = new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("vsie", "controlseat_s2c_nearbyshipss2cpacket"));
    public static final StreamCodec<FriendlyByteBuf, NearbyShipsS2CPacket> STREAM_CODEC = CustomPacketPayload.codec(NearbyShipsS2CPacket::encode, NearbyShipsS2CPacket::decode);

    private final BlockPos pos;
    private final UUID seatEntityId;
    private final Map<String, Object> shipsData;

    public NearbyShipsS2CPacket(BlockPos pos, UUID seatEntityId, Map<String, Object> shipsData) {
        this.pos = pos;
        this.seatEntityId = seatEntityId;
        this.shipsData = shipsData;
    }

    public void encode(FriendlyByteBuf buf) {
        // Function: seat position lets the client reject radar packets from a previously ridden chair.
        buf.writeBlockPos(pos);
        buf.writeUUID(seatEntityId);
        buf.writeVarInt(shipsData.size());

        for (Map.Entry<String, Object> entry : shipsData.entrySet()) {
            String shipIdStr = entry.getKey();
            @SuppressWarnings("unchecked")
            Map<String, Object> attr = (Map<String, Object>) entry.getValue();

            buf.writeUtf(shipIdStr);
            buf.writeVarLong((long) attr.get("id"));
            buf.writeUtf((String) attr.get("slug"));
            buf.writeUtf((String) attr.get("dimension"));
            buf.writeDouble((double) attr.get("x"));
            buf.writeDouble((double) attr.get("y"));
            buf.writeDouble((double) attr.get("z"));
            // Carry the server's measured speed instead of letting marker labels fall back to zero.
            buf.writeDouble(toSpeed(attr.get("speed")));
            buf.writeVarInt(toInt(attr.get("targetIndex")));
            // Contact classification must reach the HUD independently of the unchanged IFF/display name.
            buf.writeUtf(com.kodu16.vsie.integration.spawner.SpawnerShipLabel.text(attr.get("contactType")));
            // Structured labels are optional; ordinary ships carry no extra strings.
            boolean spawnerShip = Boolean.TRUE.equals(attr.get("spawnerShip"));
            buf.writeBoolean(spawnerShip);
            if (spawnerShip) {
                buf.writeUtf(com.kodu16.vsie.integration.spawner.SpawnerShipLabel.text(attr.get("shipName")));
                buf.writeUtf(com.kodu16.vsie.integration.spawner.SpawnerShipLabel.text(attr.get("shipModel")));
            }
        }
    }

    public static NearbyShipsS2CPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        UUID seatEntityId = buf.readUUID();
        Map<String, Object> data = new LinkedHashMap<>();

        int size = buf.readVarInt();
        for (int i = 0; i < size; i++) {
            String key = buf.readUtf();

            Map<String, Object> attr = new HashMap<>();
            attr.put("id", buf.readVarLong());
            attr.put("slug", buf.readUtf());
            attr.put("dimension", buf.readUtf());
            attr.put("x", buf.readDouble());
            attr.put("y", buf.readDouble());
            attr.put("z", buf.readDouble());
            // Keep this field in the same order as encode, ahead of target indexes and optional labels.
            attr.put("speed", buf.readDouble());
            attr.put("targetIndex", buf.readVarInt());
            attr.put("contactType", buf.readUtf());
            // Read the same optional fields so clients never infer blueprint identity from a name.
            if (buf.readBoolean()) {
                attr.put("spawnerShip", true);
                attr.put("shipName", buf.readUtf());
                attr.put("shipModel", buf.readUtf());
            }

            data.put(key, attr);
        }

        return new NearbyShipsS2CPacket(pos, seatEntityId, data);
    }

    public static void handle(NearbyShipsS2CPacket pkt, IPayloadContext context) {
        ClientHandler.handle(pkt, context);
    }

    // Keep client-only classes in a separate class file so dedicated servers can load the payload.
    private static final class ClientHandler {
        private static void handle(NearbyShipsS2CPacket pkt, IPayloadContext context) {
            context.enqueueWork(() -> {
                Minecraft mc = Minecraft.getInstance();
                Player player = mc.player;
                if (player == null) {
                    return;
                }

                ControlSeatClientData clientData =
                        ClientDataManager.getClientDataForSeat(player, pkt.pos, pkt.seatEntityId);
                if (clientData == null) {
                    return;
                }

                clientData.shipsData = pkt.shipsData;
                com.kodu16.vsie.foundation.client.EnemyWreckClientState.accept(pkt.shipsData);
            });
        }
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static double toSpeed(Object value) {
        // Older/incomplete scan entries may omit telemetry; never send NaN or a negative magnitude.
        double speed = value instanceof Number number ? number.doubleValue() : 0.0D;
        return Double.isFinite(speed) && speed >= 0.0D ? speed : 0.0D;
    }

    private static int toInt(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }
}
