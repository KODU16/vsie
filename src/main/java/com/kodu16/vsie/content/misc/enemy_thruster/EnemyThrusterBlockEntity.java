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
    private double trailRetentionSeconds = com.kodu16.vsie.content.thruster.client.trailflame.TrailRetention.DEFAULT_SECONDS;
    private final com.kodu16.vsie.content.thruster.client.trailflame.TrailRetention<Vec3> retainedTrail =
            new com.kodu16.vsie.content.thruster.client.trailflame.TrailRetention<>();
    private double trailFrameTime;
    private boolean fixedTrailLength;
    private BlockPos linkedEnemyCorePos = BlockPos.ZERO;
    private float flameDistance;
    private boolean enemyWreck;

    public EnemyThrusterBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }
    @Override public void tick() {
        if (level == null) return;
        if (level.isClientSide) { tickClientTrail(level); return; }
        var ownShip = ServerShipUtils.getSubLevelAtBlockPos(level, worldPosition);
        if (ownShip instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel serverShip
                && com.kodu16.vsie.foundation.EnemyWreckState.isWreck(serverShip.getUserDataTag())) {
            markEnemyWreck();
            return;
        }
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
    public void markEnemyWreck() {
        if (enemyWreck) return;
        enemyWreck = true;
        // The synchronized flag stops new world-history samples independently of throttle.
        setVisualActive(false);
        flameDistance = 0;
        retainedTrail.endEmission();
        syncVisualSettings();
    }
    public double getMaxTrailLength() { return maxTrailLength; }
    public double getTrailRetentionSeconds() { return trailRetentionSeconds; }
    public void setTrailRetentionSeconds(double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0) return;
        trailRetentionSeconds = seconds;
        syncVisualSettings();
    }

    @Override protected void tickClientTrail(net.minecraft.world.level.Level level) {
        if (maxTrailLength <= 0) retainedTrail.clear();
    }
    /** Sample the exact interpolated nozzle pose used by this frame, never the ahead-of-render logic pose. */
    void sampleClientTrailFrame(double now) {
        ageClientTrail(now);
        if (maxTrailLength <= 0) { retainedTrail.clear(); return; }
        // Only the ship-rear-facing nozzle owns a retained wake; side/forward mounts must not multiply trail cost.
        if (!isRearFacingThruster()) { retainedTrail.clear(); return; }
        if (!enemyWreck && level != null) {
            var ship = ServerShipUtils.getSubLevelAtBlockPos(level, worldPosition);
            if (ship != null && com.kodu16.vsie.foundation.client.EnemyWreckClientState.isWreck(ship.getUniqueId()))
                enemyWreck = true;
        }
        if (!com.kodu16.vsie.content.thruster.client.trailflame.EnemyTrailVisibility.mayEmit(enemyWreck, maxTrailLength)) {
            retainedTrail.endEmission();
            return;
        }
        // Wake emission is independent of throttle, including coasting with zero engine demand.
        retainedTrail.recordFrame(getTrailRenderWorldPosition(), now, 1, trailRetentionSeconds);
    }
    @Override public java.util.List<Vec3> getTrailVerticesSnapshot() { return retainedTrail.points(); }
    @Override public java.util.List<Float> getTrailVertexAlphas(float partialTick) {
        return retainedTrail.alphas(trailFrameTime, trailRetentionSeconds);
    }
    @Override public java.util.List<Integer> getTrailVertexSegments() { return retainedTrail.segments(); }
    @Override public boolean hasLiveTrailHead() {
        return isRearFacingThruster()
                && com.kodu16.vsie.content.thruster.client.trailflame.EnemyTrailVisibility.mayEmit(enemyWreck, maxTrailLength);
    }
    @Override public boolean shouldRenderTrail() { return maxTrailLength > 0 && !retainedTrail.isEmpty() && isRearFacingThruster(); }

    /** Returns true when this linked exhaust points aft relative to its own ship's enemy-core heading. */
    public boolean isRearFacingThruster() {
        if (level==null || linkedEnemyCorePos.equals(BlockPos.ZERO)
                || !(level.getBlockEntity(linkedEnemyCorePos) instanceof EnemyCoreBlockEntity core)
                || core.isSpawnerDestroyed()
                || !core.hasLinkedPeripheral(Vec3.atLowerCornerOf(worldPosition),AbstractControlSeatBlockEntity.ENEMY_THRUSTER_PERIPHERAL_TYPE))
            return false;
        var ship=ServerShipUtils.getSubLevelAtBlockPos(level,worldPosition);
        if (ship==null || ship!=ServerShipUtils.getSubLevelAtBlockPos(level,linkedEnemyCorePos)) return false;
        var facing=core.getBlockState().getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
        var forward=new org.joml.Vector3d(facing.getStepX(),0,facing.getStepZ());
        if (ship instanceof dev.ryanhcode.sable.sublevel.ClientSubLevel clientShip)
            clientShip.renderPose().transformNormal(forward);
        else ship.logicalPose().transformNormal(forward);
        if (forward.lengthSquared()<1.0E-12D) return false;
        forward.normalize().negate();
        Vec3 exhaust=getTrailWorldDirection();
        // Require a true aft-aligned nozzle; broad angular tolerance admits side thrusters and multiplies wake cost.
        return exhaust.lengthSqr()>1.0E-12D && exhaust.dot(new Vec3(forward.x,forward.y,forward.z))>=0.999D;
    }

    // The renderer ages detached wakes without sampling a nozzle that is no longer available.
    void ageClientTrail(double now) {
        if (now < trailFrameTime) retainedTrail.clear();
        trailFrameTime = now;
        retainedTrail.prune(now, trailRetentionSeconds);
    }
    void ageDetachedTrail(double now) { ageClientTrail(now); retainedTrail.endEmission(); }

    public double getRetainedTrailReach() {
        double reach = maxTrailLength;
        Vec3 origin = getTrailRenderWorldPosition();
        for (Vec3 point : retainedTrail.points()) reach = Math.max(reach, point.distanceTo(origin));
        return reach;
    }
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
        if (enemyWreck) demand = 0;
        int previousThrottle = throttle;
        float previousLength = flameDistance;
        double effective = applyThrottleDemand(demand);
        // Flagged mounts use full nozzle length at any active throttle, without changing thrust.
        flameDistance = fixedTrailLength ? (effective > 0 ? getMaxFlameDistance() : 0.0F)
                : com.kodu16.vsie.content.thruster.ThrusterVisualDemand.flameLength(
                        flameDistance, (float) effective * getMaxFlameDistance(), getFlameLengthChangeSpeedLimit());
        if (previousThrottle != throttle || Math.abs(previousLength - flameDistance) > 1E-6F) syncVisualSettings();
    }
    private void syncVisualSettings() {
        // Steady throttle and flame length need no repeated block-entity synchronization.
        setChanged();
        if (level != null && !level.isClientSide) sendData();
    }
    @Override public float getRaycastDistance() { return flameDistance; }
    @Override public float getTrailAlpha() { return shouldRenderTrail() ? 1 : 0; }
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
    @Override public boolean shouldRenderFlame() { return !enemyWreck && maxTrailLength > 0 && super.shouldRenderFlame(); }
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
        tag.putDouble("TrailRetentionSeconds", trailRetentionSeconds);
        tag.putBoolean("FixedTrailLength", fixedTrailLength);
        tag.putFloat("EnemyFlameDistance", flameDistance);
        tag.putBoolean("EnemyWreck", enemyWreck);
    }
    @Override public void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        linkedEnemyCorePos = RelativeBlockPosNbt.read(tag, "LinkedEnemyCorePos", worldPosition, false);
        double length = tag.contains("MaxTrailLength") ? tag.getDouble("MaxTrailLength") : 10;
        maxTrailLength = Double.isFinite(length) ? Math.max(0, Math.min(MAX_TRAIL_LENGTH, length)) : 10;
        double retention = tag.contains("TrailRetentionSeconds") ? tag.getDouble("TrailRetentionSeconds") : 6;
        trailRetentionSeconds = Double.isFinite(retention) && retention >= 0 ? retention : 6;
        fixedTrailLength = tag.getBoolean("FixedTrailLength");
        enemyWreck = tag.getBoolean("EnemyWreck");
        if (enemyWreck) retainedTrail.endEmission();
        // Chunk snapshots and live packets share the same bounded visual state.
        float savedLength = tag.getFloat("EnemyFlameDistance");
        flameDistance = Float.isFinite(savedLength) ? Math.max(0, Math.min(getMaxFlameDistance(), savedLength)) : 0;
    }
    @Override public Component getDisplayName() { return Component.translatable("block.vsie.enemy_thruster"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new EnemyThrusterContainerMenu(id, inventory, worldPosition, maxTrailLength, trailRetentionSeconds);
    }
}
