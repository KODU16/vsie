package com.kodu16.vsie.content.vectorthruster;

import com.kodu16.vsie.content.thruster.AbstractThrusterBlockEntity;
import com.kodu16.vsie.content.thruster.Initialize;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animatable.instance.SingletonAnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.constant.dataticket.SerializableDataTicket;

import java.util.List;

public abstract class AbstractVectorThrusterBlockEntity extends AbstractThrusterBlockEntity implements GeoBlockEntity {
    private static final double EPSILON = 1.0E-6D;
    // Preserve visibility at low throttle without artificially multiplying flame length.
    private static final float MIN_VISIBLE_FLAME_DISTANCE = 0.06F;

    private final AnimatableInstanceCache cache = new SingletonAnimatableInstanceCache(this);
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static SerializableDataTicket<Double> VECTOR_THRUSTER_YAW;
    public static SerializableDataTicket<Double> VECTOR_THRUSTER_PITCH;
    public static SerializableDataTicket<Boolean> VECTOR_THRUSTER_IS_SPINNING;
    public double spinrad = 0.0D;
    public double pitchrad = 0.0D;
    // A wrench can change FACING after the initial coordinate basis was computed.
    private Direction initializedFacing;
    // Client interpolation belongs to the block entity, not a renderer-wide position/id map.
    private VectorThrusterPose renderedPose;
    private Direction renderedFacing;
    private Level renderedLevel;
    public static final float MAX_GIMBAL_ANGLE = VectorThrusterLimits.MAX_ANGLE_DEGREES;

    public static long attachedShipId;

    public AbstractVectorThrusterBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> list) {
    }

    @Override
    public void tick() {
        Level level = this.getLevel();
        if (level == null) {
            return;
        }
        if (level.isClientSide()) {
            tickClientAudio();
            tickClientTrail(level);
            return;
        }

        BlockState state = this.getBlockState();
        Direction facing = state.hasProperty(FACING) ? state.getValue(FACING) : Direction.NORTH;
        if (!hasInitialized || initializedFacing != facing) {
            Initialize.initialize(level, getBlockPos(), state);
            initializedFacing = facing;
            hasInitialized = true;
        }
        if (tickAutomaticVisual()) return;
        SubLevel subLevel = ServerShipUtils.getSubLevelAtBlockPos(level, this.getBlockPos());
        if (!(subLevel instanceof ServerSubLevel serverSubLevel)) {
            applyVisualState(level, state, 0.0D, 0.0D, 0.0D);
            return;
        }

        var mass = serverSubLevel.getMassTracker();
        if (mass == null || mass.isInvalid() || mass.getCenterOfMass() == null) {
            applyVisualState(level, state, 0.0D, 0.0D, 0.0D);
            return;
        }

        BlockPos pos = this.getBlockPos();
        // Subtract in plot space before rotation: large world/plot coordinates and changing ship poses cancel out.
        Vector3d leverShip = new Vector3d(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5).sub(mass.getCenterOfMass());
        var pose = serverSubLevel.logicalPose();
        // AeroIE's incoming visual force is an exhaust demand; convert its sign once at this boundary.
        var aim = VectorThrusterAim.solve(copyOrZero(thrusterData.getInputforce()).negate(),
                thrusterData.getInputtorque(),leverShip,new Quaterniond(pose.orientation()),new Vector3d(pose.scale()),
                thrusterData.getCoordAxis());
        // Pose projection mixes force and angular impulse; it must not drive throttle or fuel usage.
        double throttle = VectorThrusterThrottle.calculate(copyOrZero(thrusterData.getInputforce()).negate(),
                thrusterData.getInputtorque(),leverShip,new Quaterniond(pose.orientation()),new Vector3d(pose.scale()),
                thrusterData.getCoordAxis(),getForceCoefficient(),thrusterData.getSameFacingMaxThrustSum(),
                getMaxThrust() > EPSILON ? getTorqueCoefficient()/getMaxThrust() : 0);
        // The shared jet-frame solver already includes the model-axis signs; do not invert them again.
        applyVisualState(level,state,aim.angles().roll(),aim.angles().pitch(),throttle);
    }

    private void applyVisualState(Level level, BlockState state, double yaw, double pitch, double throttle) {
        double safeThrottle = clamp(throttle, 0.0D, 1.0D);
        // Limit both mechanical axes, not just the nozzle's combined aiming cone.
        this.spinrad = VectorThrusterLimits.clampAngle(yaw);
        this.pitchrad = VectorThrusterLimits.clampAngle(pitch);
        double effectiveThrottle = applyThrottleDemand(safeThrottle);
        float flameDistance = (float) (effectiveThrottle * getMaxFlameDistance());
        // Function: the vector flame renderer ignores sub-0.05 lengths, so preserve visible output for any nonzero throttle.
        if (effectiveThrottle > 0.0D) {
            flameDistance = Math.max(flameDistance, MIN_VISIBLE_FLAME_DISTANCE);
        }
        updateRaycastDistance(level, state, flameDistance);
        // The existing block-entity update contains both angles and flame length; no competing Gecko pose stream.
    }

    private static Vector3d copyOrZero(Vector3d vector) {
        return vector == null ? new Vector3d() : new Vector3d(vector);
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) return min;
        return Math.max(min, Math.min(max, value));
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllerRegistrar) {
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return super.getUpdateTag(registries);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider registries) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) {
            handleUpdateTag(tag, registries);
        }
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        read(tag, registries, true);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putDouble("rotx", this.pitchrad);
        tag.putDouble("roty", this.spinrad);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("rotx")) {
            // Old saves may contain unrestricted angles; clamp them before synchronizing or rendering.
            this.pitchrad = VectorThrusterLimits.clampAngle(tag.getDouble("rotx"));
        }
        if (tag.contains("roty")) {
            this.spinrad = VectorThrusterLimits.clampAngle(tag.getDouble("roty"));
        }
    }

    public double getSpinrad() {
        return this.spinrad;
    }

    public double getPitchrad() {
        return this.pitchrad;
    }

    public VectorThrusterAim.Angles getRenderedNozzleAngles(float partialTick) {
        Direction facing = getBlockState().hasProperty(FACING) ? getBlockState().getValue(FACING) : Direction.NORTH;
        if (renderedPose == null) renderedPose = new VectorThrusterPose();
        if (renderedFacing != facing || renderedLevel != getLevel()) {
            renderedPose.reset(); renderedFacing = facing; renderedLevel = getLevel();
        }
        // Game time naturally freezes when paused; repeated render passes sample the same timestamp.
        double time = getLevel() == null ? 0 : getLevel().getGameTime()+partialTick;
        return renderedPose.sample(spinrad,pitchrad,time);
    }

    @Override protected Vector3d getTrailNozzleDirectionWorld() {
        // The flame bone and world-space trail use the same smoothed nozzle, never fixed-thruster's opposite axis.
        var angles = renderedPose == null ? new VectorThrusterAim.Angles(spinrad,pitchrad) : renderedPose.angles();
        Direction facing = getBlockState().hasProperty(FACING) ? getBlockState().getValue(FACING) : Direction.NORTH;
        Vector3d nozzle = VectorThrusterAim.installationBasis(facing.getStepX(),facing.getStepY(),facing.getStepZ())
                .transform(VectorThrusterAim.nozzleDirection(angles.roll(),angles.pitch()));
        if (getLevel() != null) {
            SubLevel ship = ServerShipUtils.getSubLevelAtBlockPos(getLevel(),getBlockPos());
            if (ship instanceof ClientSubLevel client) client.renderPose().transformNormal(nozzle);
            else if (ship != null) ship.logicalPose().transformNormal(nozzle);
        }
        return nozzle;
    }

    /** Keep retained trail samples and the live render head at the moving exhaust mouth, not block center. */
    private Vec3 nozzlePosition(boolean renderPose) {
        var angles = renderedPose == null ? new VectorThrusterAim.Angles(spinrad, pitchrad) : renderedPose.angles();
        Direction facing = getBlockState().hasProperty(FACING) ? getBlockState().getValue(FACING) : Direction.NORTH;
        Vector3d offset = VectorThrusterAim.installationBasis(facing.getStepX(), facing.getStepY(), facing.getStepZ())
                .transform(VectorThrusterAim.nozzleOrigin(angles.roll(), angles.pitch()));
        Vec3 local = Vec3.atCenterOf(getBlockPos()).add(offset.x, offset.y, offset.z);
        SubLevel ship = getLevel() == null ? null : ServerShipUtils.getSubLevelAtBlockPos(getLevel(), getBlockPos());
        if (renderPose && ship instanceof ClientSubLevel client) return client.renderPose().transformPosition(local);
        return ship == null ? local : ship.logicalPose().transformPosition(local);
    }

    @Override protected Vec3 getTrailSampleWorldPosition() { return nozzlePosition(false); }
    @Override public Vec3 getTrailRenderWorldPosition() { return nozzlePosition(true); }

    @Override public Vec3 getTrailWorldOffset() {
        // Preserve Sable scale: the guide should have the same world-space length as the rendered flame bone.
        Vector3d offset = getTrailNozzleDirectionWorld().mul(getTrailOffsetLength());
        return new Vec3(offset.x,offset.y,offset.z);
    }

    @Override
    protected double getTrailOffsetLength() {
        return getTrailVisualLength();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        markUpdated();
    }

    public double[] forceTransform(
            Vector3d forceInWorld,
            SubLevel subLevel,
            Matrix3d modelCoordAxis
    ) {
        Vector3d forceInShip = subLevel.logicalPose().transformNormalInverse(forceInWorld);
        // Function: coordAxis stores model axes in ship space, so transpose it to read a ship vector in model space.
        Vector3d forceInModel = new Matrix3d(modelCoordAxis).transpose().transform(forceInShip, new Vector3d());
        // Use the signed -Y nozzle inverse shared with the two-axis renderer.
        return VectorThrusterAim.nozzleAngles(forceInModel);
    }
}
