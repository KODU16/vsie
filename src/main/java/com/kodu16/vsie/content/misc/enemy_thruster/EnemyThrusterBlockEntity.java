package com.kodu16.vsie.content.misc.enemy_thruster;

import com.kodu16.vsie.content.controlseat.AbstractControlSeatBlockEntity;
import com.kodu16.vsie.content.misc.enemy_core.EnemyCoreBlockEntity;
import com.kodu16.vsie.content.thruster.AbstractThrusterBlockEntity;
import com.kodu16.vsie.foundation.RelativeBlockPosNbt;
import com.kodu16.vsie.foundation.ServerShipUtils;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Reuses small-thruster world-history trails without fuel, control-seat forces or torque settings. */
public class EnemyThrusterBlockEntity extends AbstractThrusterBlockEntity implements MenuProvider {
    public static final float NOZZLE_SIDE = 12.0F / 16.0F;
    public static final double MAX_TRAIL_LENGTH = Double.MAX_VALUE;
    private double maxTrailLength = 10;
    private BlockPos linkedEnemyCorePos = BlockPos.ZERO;
    private float flameDistance;

    public EnemyThrusterBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }
    @Override public void tick() {
        if (level == null) return;
        if (level.isClientSide) { tickClientTrail(level); return; }
        var ownShip = ServerShipUtils.getSubLevelAtBlockPos(level, worldPosition);
        if (!(level.getBlockEntity(linkedEnemyCorePos) instanceof EnemyCoreBlockEntity core)
                // A wreck's thruster remains inert after save/load even if its core backlink is intact.
                || core.isSpawnerDestroyed()
                || !core.hasLinkedPeripheral(Vec3.atLowerCornerOf(worldPosition), AbstractControlSeatBlockEntity.ENEMY_THRUSTER_PERIPHERAL_TYPE)
                || ownShip == null || ownShip != ServerShipUtils.getSubLevelAtBlockPos(level, linkedEnemyCorePos)) {
            setVisualActive(false);
        }
    }
    public BlockPos getLinkedEnemyCorePos() { return linkedEnemyCorePos; }
    public void setLinkedEnemyCorePos(BlockPos pos) {
        linkedEnemyCorePos = pos == null ? BlockPos.ZERO : pos.immutable();
        setChanged();
    }
    public double getMaxTrailLength() { return maxTrailLength; }
    public void setMaxTrailLength(double length) {
        if (!Double.isFinite(length)) return;
        maxTrailLength = Math.max(0, Math.min(MAX_TRAIL_LENGTH, length));
        flameDistance = Math.min(flameDistance, getMaxFlameDistance());
        syncVisualSettings();
    }
    public void setVisualActive(boolean active) { updateVisualThrottle(active ? 1 : 0); }

    public void updateCoreDemand(dev.ryanhcode.sable.sublevel.ServerSubLevel ship,
                                 org.joml.Vector3dc force, org.joml.Vector3dc torque,
                                 double capacity, double sameFacingCapacity) {
        Vec3 center = ServerShipUtils.getCenterOfMassWorld(ship);
        if (center == null) { updateVisualThrottle(0); return; }
        Vec3 position = ServerShipUtils.getBlockCenterWorld(ship, worldPosition);
        var facing = getBlockState().getValue(EnemyThrusterBlock.FACING);
        // The vanilla enemy model emits opposite FACING; convert its actual thrust axis to world space.
        var axis = ship.logicalPose().transformNormal(new org.joml.Vector3d(
                facing.getStepX(), facing.getStepY(), facing.getStepZ()), new org.joml.Vector3d()).normalize();
        var lever = new org.joml.Vector3d(position.x - center.x, position.y - center.y, position.z - center.z);
        updateVisualThrottle(com.kodu16.vsie.content.thruster.ThrusterVisualDemand.throttle(
                axis, lever, force, torque, capacity, capacity, sameFacingCapacity));
    }

    private void updateVisualThrottle(double demand) {
        int previousThrottle = throttle;
        float previousLength = flameDistance;
        double effective = applyThrottleDemand(demand);
        // Use the ordinary thruster's percent floor and length slew; send only changed visual state.
        flameDistance = com.kodu16.vsie.content.thruster.ThrusterVisualDemand.flameLength(
                flameDistance, (float) effective * getMaxFlameDistance(), getFlameLengthChangeSpeedLimit());
        if (previousThrottle != throttle || Math.abs(previousLength - flameDistance) > 1E-6F) syncVisualSettings();
    }
    private void syncVisualSettings() {
        // Steady throttle and flame length need no repeated block-entity synchronization.
        setChanged();
        if (level != null && !level.isClientSide) sendData();
    }
    @Override public float getRaycastDistance() { return flameDistance; }
    @Override public float getTrailAlpha() { return maxTrailLength > 0 ? super.getTrailAlpha() : 0; }
    @Override protected double getTrailOffsetLength() { return Math.min(maxTrailLength, flameDistance * 1.5); }
    @Override public Vec3 getTrailRenderWorldPosition() {
        return super.getTrailRenderWorldPosition().add(getTrailWorldDirection().scale(0.5));
    }
    @Override protected Vec3 getTrailSampleWorldPosition() {
        Vec3 center = super.getTrailSampleWorldPosition();
        var facing = getBlockState().getValue(EnemyThrusterBlock.FACING).getOpposite();
        var direction = new org.joml.Vector3d(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        var ship = ServerShipUtils.getSubLevelAtBlockPos(level, worldPosition);
        if (ship != null) ship.logicalPose().transformNormal(direction);
        return center.add(direction.x * 0.5, direction.y * 0.5, direction.z * 0.5);
    }
    @Override public boolean shouldRenderFlame() { return maxTrailLength > 0 && super.shouldRenderFlame(); }
    @Override public float getMaxFlameDistance() { return (float) Math.min(Float.MAX_VALUE, maxTrailLength / 1.5); }
    @Override public float getZAxisOffset() { return 0; }
    @Override public float getMaxThrust() { return 0; }
    @Override public float getflamewidth() { return NOZZLE_SIDE * 0.5F; }
    @Override public int fuelconsumptionperthrottle() { return 0; }
    @Override protected boolean isWorking() { return thrusterData.getThrottle() > THROTTLE_EPSILON; }
    @Override public String getthrustertype() { return "enemy"; }
    @Override protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        RelativeBlockPosNbt.write(tag, "LinkedEnemyCorePos", worldPosition, linkedEnemyCorePos);
        tag.putDouble("MaxTrailLength", maxTrailLength);
        tag.putFloat("EnemyFlameDistance", flameDistance);
    }
    @Override public void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        linkedEnemyCorePos = RelativeBlockPosNbt.read(tag, "LinkedEnemyCorePos", worldPosition, false);
        double length = tag.contains("MaxTrailLength") ? tag.getDouble("MaxTrailLength") : 10;
        maxTrailLength = Double.isFinite(length) ? Math.max(0, Math.min(MAX_TRAIL_LENGTH, length)) : 10;
        // Chunk snapshots and live packets share the same bounded visual state.
        float savedLength = tag.getFloat("EnemyFlameDistance");
        flameDistance = Float.isFinite(savedLength) ? Math.max(0, Math.min(getMaxFlameDistance(), savedLength)) : 0;
    }
    @Override public Component getDisplayName() { return Component.translatable("block.vsie.enemy_thruster"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new EnemyThrusterContainerMenu(id, inventory, worldPosition, maxTrailLength);
    }
}
