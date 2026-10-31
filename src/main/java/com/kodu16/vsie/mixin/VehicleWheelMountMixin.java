package com.kodu16.vsie.mixin;

import com.kodu16.vsie.content.controlseat.vehicle.VehicleWheelControl;
import com.kodu16.vsie.foundation.RelativeBlockPosNbt;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Override only native RPM and steering inputs; tire friction, suspension and contacts stay in Offroad. */
@Pseudo
@Mixin(targets = "dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity", remap = false)
public abstract class VehicleWheelMountMixin extends KineticBlockEntity implements VehicleWheelControl {
    @Unique private BlockPos vsie$seatOffset;
    @Unique private volatile float vsie$rpm;
    @Unique private volatile int vsie$steering;
    @Unique private long vsie$lastCommand = Long.MIN_VALUE;

    protected VehicleWheelMountMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }

    @Override public BlockPos vsie$getVehicleSeat() {
        return vsie$seatOffset == null ? null : getBlockPos().offset(vsie$seatOffset);
    }

    @Override public void vsie$setVehicleSeat(BlockPos pos) {
        vsie$seatOffset = pos == null ? null : pos.subtract(getBlockPos());
        vsie$rpm = 0;
        vsie$steering = 0;
        setChanged();
        sendData();
    }

    @Override public void vsie$drive(float rpm, int steeringSignal) {
        float safeRpm = Float.isFinite(rpm) ? Math.max(-256, Math.min(256, rpm)) : 0;
        int safeSteering = Math.max(-15, Math.min(15, steeringSignal));
        vsie$lastCommand = level == null ? Long.MIN_VALUE : level.getGameTime();
        if (vsie$rpm == safeRpm && vsie$steering == safeSteering) return;
        vsie$rpm = safeRpm;
        vsie$steering = safeSteering;
        // Sync changes only, rather than sending one update per wheel on every server tick.
        sendData();
    }

    @Override public float getSpeed() {
        return vsie$seatOffset == null ? super.getSpeed() : vsie$rpm;
    }

    @Inject(method = "getSteeringSignal", at = @At("HEAD"), cancellable = true)
    private void vsie$steeringInput(CallbackInfoReturnable<Integer> cir) {
        if (vsie$seatOffset != null) cir.setReturnValue(vsie$steering);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void vsie$expireCommand(CallbackInfo ci) {
        if (level == null || level.isClientSide || vsie$seatOffset == null) return;
        long now = level.getGameTime();
        // Removal, unload and interrupted control must never leave a wheel running indefinitely.
        if (vsie$lastCommand == Long.MIN_VALUE || now < vsie$lastCommand || now-vsie$lastCommand>3)
            vsie$drive(0, 0);
    }

    @Inject(method = "write", at = @At("TAIL"))
    private void vsie$writeDrive(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        RelativeBlockPosNbt.write(tag, "AeroIEVehicleSeat", getBlockPos(), vsie$getVehicleSeat());
        if (clientPacket) {
            tag.putFloat("AeroIEWheelRPM", vsie$rpm);
            tag.putInt("AeroIEWheelSteering", vsie$steering);
        }
    }

    @Inject(method = "read", at = @At("TAIL"))
    private void vsie$readDrive(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        BlockPos seat = RelativeBlockPosNbt.read(tag, "AeroIEVehicleSeat", getBlockPos(), true);
        vsie$seatOffset = seat == null ? null : seat.subtract(getBlockPos());
        // Saved physical key holds never survive a server reload.
        vsie$rpm = clientPacket ? tag.getFloat("AeroIEWheelRPM") : 0;
        vsie$steering = clientPacket ? tag.getInt("AeroIEWheelSteering") : 0;
    }
}
