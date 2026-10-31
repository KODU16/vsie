package com.kodu16.vsie.content.controlseat.vehicle;

import com.kodu16.vsie.content.controlseat.block.ControlSeatBlockEntity;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.content.controlseat.server.WarpUtils;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import org.joml.Vector3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/** Ground controller shares seat occupancy, peripherals, HUD and duplicate-seat protection. */
public class VehicleControlSeatBlockEntity extends ControlSeatBlockEntity {
    private boolean throttleOverride;
    private int restoredThrottle;
    private int steering;
    // Visual motion lives on the client; only the -1/0/1 target crosses the network.
    private float previousWheelDegrees;
    private float wheelDegrees;
    private long lastDriveInput = Long.MIN_VALUE;
    private long throttleRestoredTick = Long.MIN_VALUE;

    public VehicleControlSeatBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        disableFlightControls();
    }

    @Override public boolean allowsDirectBodyControl() { return false; }
    @Override public boolean supportsLinkedPeripheralType(int type) {
        return super.supportsLinkedPeripheralType(type) || type == WHEEL_SUSPENSION_PERIPHERAL_TYPE;
    }

    @Override
    protected void tickWithoutDirectForce(ServerSubLevel ship, RigidBodyHandle handle) {
        super.tickWithoutDirectForce(ship, handle);
        if (!controlseatData.isWarpPreparing || handle == null || !handle.isValid()) return;
        // Retain warp launch when already aligned, without adding the normal seat's alignment torque.
        Direction facing = getBlockState().getValue(BlockStateProperties.FACING).getOpposite();
        Vector3d forward = new Vector3d(facing.getStepX(), 0, facing.getStepZ());
        Vector3d up = new Vector3d(0, 1, 0);
        Vector3d right = new Vector3d(forward).cross(up);
        ship.logicalPose().orientation().transform(forward);
        ship.logicalPose().orientation().transform(up);
        ship.logicalPose().orientation().transform(right);
        WarpUtils.tryLaunchWarpProjectile(controlseatData, ship, handle.getAngularVelocity(new Vector3d()),
                new Vec3(forward.x,forward.y,forward.z), new Vec3(up.x,up.y,up.z), new Vec3(right.x,right.y,right.z));
    }

    @Override
    public boolean applyGroundDriveInput(boolean forward, boolean reverse, boolean left, boolean right,
                                         int requestedThrottle, long tick) {
        // Snapshot once per hold, including W-to-S transitions; release restores the original setting exactly.
        boolean held = forward || reverse;
        if (held && !throttleOverride) restoredThrottle = controlseatData.getThrottle();
        int throttle = held ? (forward == reverse ? 0 : forward ? 100 : -100)
                : throttleOverride ? restoredThrottle : requestedThrottle;
        if (!held && throttleOverride) throttleRestoredTick = tick;
        throttleOverride = held;
        int requestedSteering = (left ? 1 : 0) - (right ? 1 : 0);
        lastDriveInput = tick;
        controlseatData.setThrottle(throttle);
        if (controlseatData.isWarpPreparing || controlseatData.hasPendingWarpTeleport) {
            controlseatData.setThrottle(0);
            requestedSteering = 0;
        }
        setSteering(requestedSteering);
        disableFlightControls();
        return true;
    }

    @Override
    protected void tickPilotControls(long tick) {
        // Lost input releases a temporary hold; an empty seat always stops its wheels.
        if (lastDriveInput == Long.MIN_VALUE || tick < lastDriveInput || tick-lastDriveInput > 10
                || controlseatData.getPlayer() == null) {
            if (throttleOverride) {
                controlseatData.setThrottle(restoredThrottle);
                throttleRestoredTick = tick;
            }
            throttleOverride = false;
            setSteering(0);
        }
        // Coupling must not change the exact saved setting on the release tick.
        if (!throttleOverride && tick != throttleRestoredTick) super.tickPilotControls(tick);
        disableFlightControls();
    }

    private void setSteering(int direction) {
        int next = Mth.clamp(direction, -1, 1);
        if (steering == next) return;
        steering = next;
        if (level != null && !level.isClientSide) sendData();
    }

    @Override
    public void clientTick() {
        super.clientTick();
        previousWheelDegrees = wheelDegrees;
        float target = steering * 180.0F;
        // Tick smoothing plus render interpolation stays independent of FPS and never wraps +180 to -180.
        wheelDegrees = Mth.lerp(0.32F, wheelDegrees, target);
        if (Math.abs(wheelDegrees-target) < 0.05F) wheelDegrees = target;
    }

    public float getRenderedWheelRadians(float partialTick) {
        return Mth.lerp(Mth.clamp(partialTick, 0, 1), previousWheelDegrees, wheelDegrees) * Mth.DEG_TO_RAD;
    }

    private void disableFlightControls() {
        controlseatData.isforceassiston = false;
        controlseatData.istorqueassiston = false;
        controlseatData.isantigravityon = false;
        controlseatData.isAutoLevelOn = false;
        controlseatData.setForce(Vec3.ZERO);
        controlseatData.setTorque(Vec3.ZERO);
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide || isRemoved()) return;
        boolean driving = controlseatData.getPlayer() != null
                && !controlseatData.isWarpPreparing && !controlseatData.hasPendingWarpTeleport;
        var ship = ServerShipUtils.getSubLevelAtBlockPos(level, getBlockPos());
        if (!(ship instanceof ServerSubLevel)) return;
        var bounds = ship.getPlot().getBoundingBox();
        if (bounds == null || bounds.volume() <= 0) return;
        double centerX = (bounds.minX()+bounds.maxX()+1.0)*0.5;
        double centerZ = (bounds.minZ()+bounds.maxZ()+1.0)*0.5;
        // FACING points toward the seat back, so forward follows the seated player's opposite direction.
        Direction forward = getBlockState().getValue(BlockStateProperties.FACING).getOpposite();
        forEachLinkedPeripheral(position -> {
            BlockPos pos = BlockPos.containing(position);
            if (!level.hasChunkAt(pos)) return;
            var be = level.getBlockEntity(pos);
            if (!(be instanceof VehicleWheelControl wheel)) {
                removeLinkedPeripheral(position, WHEEL_SUSPENSION_PERIPHERAL_TYPE);
                return;
            }
            if (!getBlockPos().equals(wheel.vsie$getVehicleSeat())) {
                removeLinkedPeripheralImmediately(position, WHEEL_SUSPENSION_PERIPHERAL_TYPE);
                return;
            }
            if (ServerShipUtils.getSubLevelAtBlockPos(level, pos) != ship) {
                wheel.vsie$drive(0, 0);
                return;
            }
            confirmLinkedPeripheralPresent(position, WHEEL_SUSPENSION_PERIPHERAL_TYPE);
            BlockState state = be.getBlockState();
            if (!state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return;
            Direction.Axis axle = state.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis();
            // Native Offroad positive RPM moves +Z for an X axle and -X for a Z axle.
            int direction = axle == Direction.Axis.X ? forward.getStepZ() : -forward.getStepX();
            double longitudinal = (pos.getX()+0.5-centerX)*forward.getStepX()
                    + (pos.getZ()+0.5-centerZ)*forward.getStepZ();
            int signal = !driving || Math.abs(longitudinal)<0.05 ? 0 : (longitudinal>0 ? -15 : 15)*steering;
            float rpm = driving ? controlseatData.getThrottle()*2.56F*direction : 0;
            wheel.vsie$drive(rpm, signal);
        }, WHEEL_SUSPENSION_PERIPHERAL_TYPE);
    }

    @Override public void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        // A save made while W/S is held must persist the underlying throttle, not the temporary override.
        if (!clientPacket && throttleOverride) tag.putInt("Throttle", restoredThrottle);
        if (clientPacket) tag.putInt("VehicleSteering", steering);
    }

    @Override public void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        // Reloads start centered; tracking clients receive the current server-authorized input target.
        if (clientPacket && tag.contains("VehicleSteering")) steering = Mth.clamp(tag.getInt("VehicleSteering"), -1, 1);
        else if (!clientPacket) steering = 0;
    }

    @Override public void clearControlInput() {
        int throttle = throttleOverride ? restoredThrottle : controlseatData.getThrottle();
        throttleOverride = false;
        setSteering(0);
        lastDriveInput = Long.MIN_VALUE;
        super.clearControlInput();
        controlseatData.setThrottle(throttle);
        stopWheels();
    }

    private void stopWheels() {
        if (level == null || level.isClientSide) return;
        forEachLinkedPeripheral(position -> {
            BlockPos pos = BlockPos.containing(position);
            if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof VehicleWheelControl wheel
                    && getBlockPos().equals(wheel.vsie$getVehicleSeat())) wheel.vsie$drive(0, 0);
        }, WHEEL_SUSPENSION_PERIPHERAL_TYPE);
    }

    @Override public void onRemove() {
        stopWheels();
        super.onRemove();
    }
}
