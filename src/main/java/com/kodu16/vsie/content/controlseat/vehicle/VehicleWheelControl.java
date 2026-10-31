package com.kodu16.vsie.content.controlseat.vehicle;

import net.minecraft.core.BlockPos;
import javax.annotation.Nullable;

/** Optional wheel bridge: ordinary seats and unrelated kinetic blocks remain unchanged. */
public interface VehicleWheelControl {
    @Nullable BlockPos vsie$getVehicleSeat();
    void vsie$setVehicleSeat(@Nullable BlockPos pos);
    void vsie$drive(float rpm, int steeringSignal);
}
