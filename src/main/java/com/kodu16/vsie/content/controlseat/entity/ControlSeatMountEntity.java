package com.kodu16.vsie.content.controlseat.entity;

import com.kodu16.vsie.content.controlseat.block.ControlSeatBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.entity.EntitySubLevelUtil;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

public class ControlSeatMountEntity extends Entity {
    private static final EntityDataAccessor<BlockPos> BOUND_BLOCK_POS = SynchedEntityData.defineId(ControlSeatMountEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final double SEAT_MOUNT_Y_OFFSET = -0.15D;
    private static final double DEFAULT_MOUNT_Y_OFFSET = -0.25D;

    public ControlSeatMountEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(BOUND_BLOCK_POS, BlockPos.ZERO);
    }

    public void setBoundBlockPos(BlockPos pos) {
        this.entityData.set(BOUND_BLOCK_POS, pos.immutable());
    }

    public BlockPos getBoundBlockPos() {
        return this.entityData.get(BOUND_BLOCK_POS);
    }

    /**
     * Lets DeepSpace commit the VSIE seat state after rebuilding a cross-dimension passenger graph.
     */
    public boolean confirmExternalPassengerRestore(Entity passenger) {
        if (this.level().isClientSide || !(passenger instanceof Player player) || player.getVehicle() != this) {
            return false;
        }
        if (this.level().getBlockEntity(this.getBoundBlockPos()) instanceof ControlSeatBlockEntity controlSeat) {
            return controlSeat.confirmExternalPassengerRestore(player, this);
        }
        return false;
    }

    /**
     * Opens the VSIE restore guard before an external transfer recreates the riding link.
     */
    public void beginExternalPassengerRestore(Player player) {
        if (this.level().isClientSide || player == null) {
            return;
        }
        if (this.level().getBlockEntity(this.getBoundBlockPos()) instanceof ControlSeatBlockEntity controlSeat) {
            controlSeat.beginExternalPassengerRestore(player);
        }
    }

    public static Vec3 getSeatMountPosition(BlockPos pos, BlockState state) {
        Direction facing = getFacing(state);
        return switch (facing) {
            case NORTH -> new Vec3(pos.getX() + 0.5D, pos.getY() + SEAT_MOUNT_Y_OFFSET, pos.getZ());
            case SOUTH -> new Vec3(pos.getX() + 0.5D, pos.getY() + SEAT_MOUNT_Y_OFFSET, pos.getZ() + 1.0D);
            case EAST -> new Vec3(pos.getX() + 1.0D, pos.getY() + SEAT_MOUNT_Y_OFFSET, pos.getZ() + 0.5D);
            case WEST -> new Vec3(pos.getX(), pos.getY() + SEAT_MOUNT_Y_OFFSET, pos.getZ() + 0.5D);
            // Function: keep the fallback mount point aligned with the normal seat lift when facing data is unavailable.
            default -> Vec3.atCenterOf(pos).add(0.0D, DEFAULT_MOUNT_Y_OFFSET, 0.0D);
        };
    }

    public static float getSeatYaw(BlockState state) {
        Direction facing = getFacing(state);
        return switch (facing) {
            case NORTH -> 0.0F;
            case SOUTH -> 180.0F;
            case EAST -> 90.0F;
            case WEST -> 270.0F;
            default -> 0.0F;
        };
    }

    private static Direction getFacing(BlockState state) {
        return state.hasProperty(BlockStateProperties.FACING) ? state.getValue(BlockStateProperties.FACING) : Direction.NORTH;
    }

    @Override
    public void tick() {
        super.tick();

        this.noPhysics = true;
        this.setNoGravity(true);
        this.setDeltaMovement(Vec3.ZERO);

        BlockPos boundPos = this.getBoundBlockPos();
        SubLevel subLevel = Sable.HELPER.getContaining(this.level(),boundPos);
        if (!level().isClientSide && !getPassengers().isEmpty()
                && subLevel instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel server)
            com.kodu16.vsie.foundation.ControllerSubLevelPolicy.ensureForceLoaded(server);
        // Plot storage and empty host-world terrain have different readiness; inspect the actual owning chunk.
        BlockState state=loadedBoundState(boundPos,subLevel);
        if (state==null) return;

        if (!this.level().isClientSide) {
            if (state.isAir() || subLevel != null && subLevel.isRemoved()) {
                this.discard();
                return;
            }
            // Reconcile restored passengers after the seat block entity becomes available.
            if (!this.getPassengers().isEmpty()) {
                this.confirmExternalPassengerRestore(this.getPassengers().get(0));
            }
        }

        Vec3 seatPos = getSeatMountPosition(boundPos, state);
        float yaw = getSeatYaw(state);
        this.setPos(seatPos);
        this.setYRot(yaw);
        this.yRotO = yaw;
        this.setXRot(0.0F);
        this.xRotO = 0.0F;
        EntitySubLevelUtil.setOldPosNoMovement(this);
    }

    private BlockState loadedBoundState(BlockPos pos,SubLevel ship) {
        if (ship!=null) {
            var holder=ship.getPlot().getChunkHolder(new net.minecraft.world.level.ChunkPos(pos));
            var chunk=holder==null ? null : holder.getChunk();
            return chunk==null ? null : chunk.getBlockState(pos);
        }
        return level().hasChunkAt(pos) ? level().getBlockState(pos) : null;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide && getPassengers().stream().anyMatch(p -> p instanceof Player)) {
            var ship=Sable.HELPER.getContaining(level(),getBoundBlockPos());
            Object state=loadedBoundState(getBoundBlockPos(),ship);
            if (state==null) state="SHIP_STORAGE_CHUNK_UNAVAILABLE";
            com.mojang.logging.LogUtils.getLogger().warn(
                    "[AeroIE Seat] event=MOUNT_REMOVED mount={} ship={} reason={} bound={} state={} passengers={}",
                    getUUID(),ship==null ? null : ship.getUniqueId(),reason,getBoundBlockPos(),state,
                    getPassengers().stream().map(Entity::getUUID).toList(),
                    new IllegalStateException("Occupied seat mount removal callsite"));
        }
        super.remove(reason);
    }

    @Override protected void removePassenger(Entity passenger) {
        if (passenger instanceof Player)
            com.mojang.logging.LogUtils.getLogger().info(
                    "[AeroIE Seat] event=PASSENGER_DETACHED side={} passenger={} mount={} mountRemoved={} shift={} bound={}",
                    level().isClientSide ? "client" : "server",passenger.getUUID(),getUUID(),isRemoved(),
                    passenger.isShiftKeyDown(),getBoundBlockPos());
        super.removePassenger(passenger);
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction moveFunction) {
        if (!this.hasPassenger(passenger)) {
            return;
        }

        moveFunction.accept(passenger, this.getX(), this.getY() + 0.25D, this.getZ());
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return this.getPassengers().isEmpty();
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("BoundBlockPos")) {
            this.setBoundBlockPos(BlockPos.of(tag.getLong("BoundBlockPos")));
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putLong("BoundBlockPos", this.getBoundBlockPos().asLong());
    }
}
