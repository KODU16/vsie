package com.kodu16.vsie.network.controlseat.C2S;

import com.kodu16.vsie.content.controlseat.block.ControlSeatBlockEntity;
import com.kodu16.vsie.content.controlseat.entity.ControlSeatMountEntity;
import com.kodu16.vsie.content.controlseat.server.ControlSeatServerData;
import com.kodu16.vsie.content.controlseat.ControlSeatCoupling;
import com.kodu16.vsie.content.controlseat.SeatSteeringSettings;
import com.kodu16.vsie.content.controlseat.server.ServerShipHandler;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.minecraftforge.network.NetworkEvent;
import org.joml.Vector3d;
import org.slf4j.Logger;

import java.util.UUID;
import java.util.function.Supplier;

public class ControlSeatC2SPacket implements CustomPacketPayload {
    // Function: NeoForge 1.21.1 payload id and stream codec registration entry.
    public static final CustomPacketPayload.Type<ControlSeatC2SPacket> TYPE = new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("vsie", "controlseat_c2s_controlseatc2spacket"));
    public static final StreamCodec<FriendlyByteBuf, ControlSeatC2SPacket> STREAM_CODEC = CustomPacketPayload.codec(ControlSeatC2SPacket::encode, ControlSeatC2SPacket::decode);
    private static final float CONTROL_DEADZONE = 0.025F;

    public static final Logger LOGGER = LogUtils.getLogger();
    public final BlockPos pos;
    public final UUID seatEntityId;
    public final float mousex;
    public final float mousey;
    public final float roll;
    public final int keys;
    public final boolean mouseLpress;
    public final boolean isViewLocked;
    public final SeatSteeringSettings steeringSettings;

    public ControlSeatC2SPacket(BlockPos pos, UUID seatEntityId, float mousex, float mousey, float roll, int keys,
                                boolean mouseLpress, boolean isViewLocked, SeatSteeringSettings steeringSettings) {
        this.pos = pos;
        this.seatEntityId = seatEntityId;
        this.mousex = mousex;
        this.mousey = mousey;
        this.roll = roll;
        this.keys = keys;
        this.mouseLpress = mouseLpress;
        this.isViewLocked = isViewLocked;
        this.steeringSettings = steeringSettings;
    }

    public static void encode(ControlSeatC2SPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeUUID(pkt.seatEntityId);
        buf.writeFloat(pkt.mousex);
        buf.writeFloat(pkt.mousey);
        buf.writeFloat(pkt.roll);
        buf.writeVarInt(pkt.keys);
        buf.writeBoolean(pkt.mouseLpress);
        buf.writeBoolean(pkt.isViewLocked);
        // Rate preferences accompany the pilot input; the shared record enforces server-side bounds.
        buf.writeFloat(pkt.steeringSettings.yawDegrees());
        buf.writeFloat(pkt.steeringSettings.pitchDegrees());
        buf.writeFloat(pkt.steeringSettings.rollDegrees());
        buf.writeFloat(pkt.steeringSettings.response());
    }

    public static ControlSeatC2SPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        UUID seatEntityId = buf.readUUID();
        float mousex = buf.readFloat();
        float mousey = buf.readFloat();
        float roll = buf.readFloat();
        int keys = buf.readVarInt();
        boolean mouseLpress = buf.readBoolean();
        boolean isViewLocked = buf.readBoolean();
        var settings = new SeatSteeringSettings(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat());
        return new ControlSeatC2SPacket(pos, seatEntityId, mousex, mousey, roll, keys, mouseLpress, isViewLocked, settings);
    }

    // Function: NeoForge handler entry that reuses the existing Supplier<NetworkEvent.Context> path.
    public static void handle(ControlSeatC2SPacket pkt, IPayloadContext context) {
        handle(pkt, () -> new NetworkEvent.Context(context));
    }

    public static void handle(ControlSeatC2SPacket pkt, Supplier<NetworkEvent.Context> ctxSup) {
        NetworkEvent.Context ctx = ctxSup.get();
        ctx.enqueueWork(() -> {
            ServerPlayer sender = ctx.getSender();
            if (sender == null) return;

            ServerLevel level = sender.serverLevel();
            BlockPos pos = pkt.pos;
            int keys = pkt.keys;
            ControlSeatBlockEntity controlSeat = ControlSeatPacketResolver.resolve(sender, pos, pkt.seatEntityId);
            if (controlSeat == null) {
                return;
            }
            if (!(sender.getVehicle() instanceof ControlSeatMountEntity mount) || !mount.getBoundBlockPos().equals(pos)) {
                PlayerMayClearInput(sender, controlSeat);
                return;
            }

            boolean isThrottlePressed = (keys & Keys.THROTTLE) != 0;
            boolean isBrakePressed = (keys & Keys.BRAKE) != 0;
            boolean isRollLeftPressed = (keys & Keys.ROLLL) != 0;
            boolean isRollRightPressed = (keys & Keys.ROLLR) != 0;
            boolean isWPressed = (keys & Keys.KEY_W) != 0;
            boolean isSPressed = (keys & Keys.KEY_S) != 0;
            boolean isControlLeftPressed = (keys & Keys.KEY_CONTROL_LEFT) != 0;
            boolean isControlRightPressed = (keys & Keys.KEY_CONTROL_RIGHT) != 0;
            int finalthrottledelta = isThrottlePressed ? 1 : (isBrakePressed ? -1 : 0);
            float yawInput = sanitizeMouseTorqueAxis(pkt.mousex);
            float pitchInput = sanitizeMouseTorqueAxis(pkt.mousey);
            float keyboardTorqueAxisScale = pkt.isViewLocked ? 1.0F : ServerShipHandler.getKeyboardTorqueAxisScale();
            // Function: invert the A/D roll sign so keyboard roll direction matches the HUD-facing pilot expectation.
            float rollInput = clampControlAxis(((isRollLeftPressed ? 1.0F : 0.0F) - (isRollRightPressed ? 1.0F : 0.0F)) * keyboardTorqueAxisScale + sanitizeControlAxis(pkt.roll));

            if (!Float.isFinite(pkt.mousex) || !Float.isFinite(pkt.mousey) || !Float.isFinite(pkt.roll)) {
                sender.sendSystemMessage(Component.translatable("message.vsie.network.invalid_torque_input"));
                return;
            }

            ControlSeatServerData serverData = controlSeat.getServerData();
            serverData.steeringSettings = pkt.steeringSettings;
            serverData.coupling.input(isThrottlePressed,isBrakePressed,(keys & Keys.HOLD_FORCE_ASSIST)!=0,
                    (keys & Keys.HOLD_TORQUE_ASSIST)!=0,level.getGameTime());
            serverData.applyCoupledAssists();
            serverData.isviewlocked = pkt.isViewLocked;
            int previousThrottle = serverData.getThrottle();
            // Decay belongs to the server tick; a held direction takes effect immediately on receipt.
            int requestedThrottle=serverData.coupling.enabled(ControlSeatCoupling.THROTTLE)
                    ? (serverData.coupling.pressedThrottle()!=0 ? serverData.coupling.pressedThrottle() : previousThrottle)
                    : Math.max(-100,Math.min(previousThrottle+finalthrottledelta,100));
            int appliedThrottle = previousThrottle;
            if (serverData.isAutoLevelOn) {
                // Function: auto-level owns roll and pitch while leaving yaw and throttle inputs available.
                rollInput = 0.0F;
                pitchInput = 0.0F;
            }
            // Vehicle W/S override throttle independently of view lock and mouse flight inputs.
            if (controlSeat.applyGroundDriveInput(isWPressed, isSPressed, isRollLeftPressed, isRollRightPressed,
                    requestedThrottle, level.getGameTime())) {
                appliedThrottle = serverData.getThrottle();
            } else if (serverData.isWarpPreparing || serverData.hasPendingWarpTeleport) {
                serverData.setTorque(new Vector3d(0, 0, 0));
                serverData.setForce(new Vector3d(0, 0, 0));
                serverData.setThrottle(0);
                appliedThrottle = 0;
            } else if (pkt.isViewLocked) {
                int finalthrottle = requestedThrottle;
                // Function: locked view uses W/S and Z/C for translation; A/D always stays roll.
                double verticalInput = (isWPressed ? 1.0D : 0.0D) - (isSPressed ? 1.0D : 0.0D);
                double lateralInput = (isControlRightPressed ? 1.0D : 0.0D) - (isControlLeftPressed ? 1.0D : 0.0D);
                serverData.setForce(normalizeFlatTranslationInput(verticalInput, lateralInput));
                serverData.setTorque(new Vector3d(rollInput, -yawInput, pitchInput));
                serverData.setThrottle(finalthrottle);
                appliedThrottle = finalthrottle;
            } else {
                // Function: unlocked view maps W/S to pitch, A/D to roll, and Z/C to yaw.
                float pitchKeyInput = serverData.isAutoLevelOn
                        ? 0.0F
                        // Function: unlocked W pitches up and S pitches down in the seat-local torque coordinates.
                        : clampControlAxis(((isSPressed ? 1.0F : 0.0F) - (isWPressed ? 1.0F : 0.0F)) * keyboardTorqueAxisScale);
                float yawKeyInput = clampControlAxis((isControlRightPressed ? 1.0F : 0.0F) - (isControlLeftPressed ? 1.0F : 0.0F));
                int finalthrottle = requestedThrottle;
                serverData.setForce(new Vector3d(0, 0, 0));
                serverData.setTorque(new Vector3d(rollInput, -yawKeyInput, pitchKeyInput));
                serverData.setThrottle(finalthrottle);
                appliedThrottle = finalthrottle;
            }

            if (previousThrottle == 0 && appliedThrottle != 0) {
                // Function: boost is a one-shot control-seat edge sound, so both forward and reverse throttle starts trigger it.
                controlSeat.playThrottleStartBoostSounds();
            }

            serverData.isfiring = pkt.mouseLpress;
            controlSeat.setChanged();
        });
        ctx.setPacketHandled(true);
    }

    private static void PlayerMayClearInput(ServerPlayer sender, ControlSeatBlockEntity controlSeat) {
        net.minecraft.world.entity.player.Player currentPlayer = controlSeat.getServerData().getPlayer();
        if (currentPlayer == null || currentPlayer.getUUID().equals(sender.getUUID())) {
            controlSeat.clearControlInput();
        }
    }

    private static float sanitizeControlAxis(float value) {
        if (!Float.isFinite(value)) {
            return 0.0F;
        }
        float clamped = clampControlAxis(value);
        return Math.abs(clamped) < CONTROL_DEADZONE ? 0.0F : clamped;
    }

    private static float sanitizeMouseTorqueAxis(float value) {
        // Mouse deadzone and curve are applied once on the client; do not square an already mapped command again.
        return Float.isFinite(value) ? clampControlAxis(value) : 0.0F;
    }


    private static float clampControlAxis(float value) {
        return Math.max(-1.0F, Math.min(1.0F, value));
    }

    private static Vector3d normalizeFlatTranslationInput(double verticalInput, double lateralInput) {
        Vector3d input = new Vector3d(0.0D, verticalInput, lateralInput);
        // Function: diagonal translation keeps the same 10-percent-throttle authority as a single axis.
        if (input.lengthSquared() > 1.0D) {
            input.normalize();
        }
        return input;
    }

    public static final class Keys {
        public static final int THROTTLE = 1 << 0;
        public static final int BRAKE = 1 << 1;
        public static final int SCAN_PERIPHERAL = 1 << 2;
        public static final int ROLLL = 1 << 3;
        public static final int ROLLR = 1 << 4;
        public static final int SPACE = 1 << 5;
        public static final int SHIFT = 1 << 6;
        public static final int CTRL = 1 << 7;
        public static final int MOUSEL = 1 << 8;
        public static final int MOUSER = 1 << 9;
        public static final int KEY_W = 1 << 10;
        public static final int KEY_S = 1 << 11;
        public static final int KEY_CONTROL_LEFT = 1 << 12;
        public static final int KEY_CONTROL_RIGHT = 1 << 13;
        public static final int HOLD_FORCE_ASSIST = 1 << 14;
        public static final int HOLD_TORQUE_ASSIST = 1 << 15;
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
