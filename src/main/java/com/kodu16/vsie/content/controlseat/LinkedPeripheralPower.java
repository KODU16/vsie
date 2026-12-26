package com.kodu16.vsie.content.controlseat;

import com.kodu16.vsie.content.controlseat.block.ControlSeatBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** Resolves reciprocal seat ownership without loading chunks or trusting stale peripheral NBT. */
public final class LinkedPeripheralPower {
    public enum Mode { STANDALONE, UNPOWERED, POWERED }
    private LinkedPeripheralPower() { }

    public static Mode mode(BlockEntity peripheral, BlockPos seatPos, int type) {
        var level = peripheral.getLevel();
        if (level == null || seatPos == null) return Mode.STANDALONE;
        // Keep a saved remote link isolated while its seat chunk is unavailable.
        if (!level.isLoaded(seatPos)) return BlockPos.ZERO.equals(seatPos) ? Mode.STANDALONE : Mode.UNPOWERED;
        // Autonomous reciprocal links have an unlimited power source.
        if (com.kodu16.vsie.content.controlseat.automatic.AutomaticControlSeatBlockEntity.owner(peripheral,seatPos,type) != null)
            return Mode.POWERED;
        if (!(level.getBlockEntity(seatPos) instanceof ControlSeatBlockEntity seat) || seat.isRemoved()
                || !seat.hasLinkedPeripheral(Vec3.atLowerCornerOf(peripheral.getBlockPos()), type)) return Mode.STANDALONE;
        return seat.linkedBatteryPowerAvailableThisTick ? Mode.POWERED : Mode.UNPOWERED;
    }
}
