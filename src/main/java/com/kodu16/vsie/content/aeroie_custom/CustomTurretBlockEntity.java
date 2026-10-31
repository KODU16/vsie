package com.kodu16.vsie.content.aeroie_custom;

import com.kodu16.vsie.content.turret.AbstractTurretBlockEntity;
import com.kodu16.vsie.foundation.LoadedChunkRaycast;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.network.fx.FxPositionS2CPacket;
import com.kodu16.vsie.registries.ModNetworking;
import com.kodu16.vsie.registries.vsieEntities;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Definition-driven turret using AeroIE's shared targeting, menu and binding lifecycle. */
public final class CustomTurretBlockEntity extends AbstractTurretBlockEntity implements CustomDeviceBlockEntity {
    private static final String DEFINITION_TAG = "CustomDeviceDefinition";
    private static final String LASER_DISTANCE_PREFIX = "CustomLaserDistance";
    private static final String FIRE_ANIMATION_SEQUENCE_TAG = "CustomFireAnimationSequence";
    private static final String ACTUAL_PITCH_TAG = "CustomActualPitchRadians";
    private static final String ACTUAL_YAW_TAG = "CustomActualYawRadians";
    private static final String ROTATION_TRACE_TAG = "CustomRotationTrace";
    private static final double MAX_SAMPLED_FIREPOINT_DISTANCE_SQR = 4096.0D * 4096.0D;

    private CustomDeviceDefinition definition = CustomDeviceDefinition.createNew("missing");
    private String definitionJson = definition.toJson();
    private final Map<Integer, Vector3d> sampledFirepoints = new HashMap<>();
    private final Map<Integer, Vector3d> sampledFirepointDirections = new HashMap<>();
    private double[] laserDistances = new double[]{0.0D};
    private int pendingVolleyIndex;
    private int pendingVolleyDelay;
    private boolean heavyAutomatic;
    private boolean heavyFireRequested;
    private int armedChannels;
    private int fireAnimationSequence;
    private int observedFireAnimationSequence;
    private final CustomTurretRuntimePose.RenderAxis renderedPitch = new CustomTurretRuntimePose.RenderAxis();
    private final CustomTurretRuntimePose.RenderAxis renderedYaw = new CustomTurretRuntimePose.RenderAxis();
    private boolean hasSyncedRotation;
    private long rotationTraceId, rotationTraceUntil, nextRotationTrace;

    public CustomTurretBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public CustomDeviceDefinition getDefinition() {
        return definition;
    }

    public String getDefinitionTurretType() {
        return definition.turretType;
    }

    public boolean usesHeavyControlSemantics() {
        return "heavyturret".equals(definition.turretType);
    }

    public boolean supportsManualHeavyControl() {
        // Function: energy-heavy custom turrets deliberately remain automatic-only.
        return usesHeavyControlSemantics() && !isEnergyTurret();
    }

    public boolean usesAutomaticHeavyTarget(boolean hasSeatedPlayer, boolean viewLocked) {
        if (isEnergyTurret()) {
            return true;
        }
        return getData().fireType == 1 || (getData().fireType == 2 && viewLocked);
    }

    public boolean usesManualHeavyTarget(boolean hasSeatedPlayer, boolean viewLocked) {
        return supportsManualHeavyControl() && hasSeatedPlayer && !viewLocked
                && (getData().fireType == 0 || getData().fireType == 2);
    }

    public void modifyHeavyFireType(int fireType) {
        if ((isEnergyTurret() && fireType == 1) || (!isEnergyTurret() && fireType >= 0 && fireType <= 2)) {
            getData().fireType = fireType;
            markUpdated();
        }
    }

    public void modifyHeavyChannel(int channelIndex) {
        int bit = switch (channelIndex) {
            case 1 -> getData().CHANNEL_1;
            case 2 -> getData().CHANNEL_2;
            case 3 -> getData().CHANNEL_3;
            case 4 -> getData().CHANNEL_4;
            default -> 0;
        };
        if (bit != 0) {
            getData().flip(bit);
            markUpdated();
        }
    }

    public void updateHeavyControl(@Nullable SubLevel automaticTarget, @Nullable Vec3 manualTarget,
                                   int armedChannels, boolean fireRequested) {
        if (!usesHeavyControlSemantics()) {
            return;
        }
        this.armedChannels = armedChannels;
        this.heavyFireRequested = fireRequested;
        if (automaticTarget != null) {
            heavyAutomatic = true;
            aimtype = 2;
            updateenemy(new java.util.ArrayList<>(List.of(automaticTarget)));
        } else if (supportsManualHeavyControl() && manualTarget != null) {
            heavyAutomatic = false;
            this.targetPos = manualTarget;
            this.aimtype = 0;
        } else {
            heavyAutomatic = false;
            clearControlSeatTargeting();
        }
    }

    public boolean isHeavyChannelArmed() {
        return (getData().getChannelStatus() & armedChannels) != 0;
    }

    public void setDefinitionJson(String json) {
        CustomDeviceDefinition parsed = CustomDeviceDefinition.fromJson(json);
        if (!"turret".equals(parsed.deviceType)) {
            throw new IllegalArgumentException("Custom turret block requires a turret definition");
        }
        restoreDefinition(parsed);
        setChanged();
        if (level != null && !level.isClientSide) {
            sendData();
        }
    }

    public void setFirePoint(int index, Vector3d firepoint) {
        setFirePoint(index, firepoint, new Vector3d(0.0D, 0.0D, 1.0D));
    }

    public void setFirePoint(int index, Vector3d firepoint, Vector3d direction) {
        if (index < 1 || index > definition.effectiveFirepointCount() || firepoint == null
                || !Double.isFinite(firepoint.x) || !Double.isFinite(firepoint.y) || !Double.isFinite(firepoint.z)) {
            return;
        }
        Vector3d blockOrigin = new Vector3d(getBlockPos().getX(), getBlockPos().getY(), getBlockPos().getZ());
        if (firepoint.distanceSquared(blockOrigin) > MAX_SAMPLED_FIREPOINT_DISTANCE_SQR) {
            return;
        }
        // Function: samples are authored in normal/sublevel block coordinates and promoted only when firing.
        sampledFirepoints.put(index, new Vector3d(firepoint));
        sampledFirepointDirections.put(index, sanitizedDirection(direction));
    }

    public double getLaserDistance(int index) {
        return index >= 1 && index <= laserDistances.length ? laserDistances[index - 1] : 0.0D;
    }

    /** Both native and OBJ renderers sample this one continuous pose, without advancing it per render pass. */
    public void updateRenderedRotation(float partialTick) {
        if (level == null) return;
        // Prefer authoritative pose carried by normal BE updates, including Sable reconstruction and chunk reload.
        float pitch = xRot0, yaw = yRot0;
        if (!hasSyncedRotation) {
            Float legacyPitch = getAnimData(XROT), legacyYaw = getAnimData(YROT);
            if (legacyPitch != null) pitch = legacyPitch;
            if (legacyYaw != null) yaw = legacyYaw;
        }
        // A monotonic render clock advances even if a storage/sublevel world exposes a stationary game time.
        double time = System.nanoTime() / 50_000_000.0D;
        float speed = getMaxSpinSpeed();
        prevxrot = renderedPitch.sample(pitch, speed, time);
        prevyrot = renderedYaw.sample(yaw, speed, time);
        traceRotation("client-render");
    }

    @Override public void modifydefaultspin(int pitch, int yaw) {
        super.modifydefaultspin(pitch, yaw);
        // A user changing defaults opens a five-second diagnostic window, without routine per-turret log spam.
        rotationTraceId = System.nanoTime(); rotationTraceUntil = rotationTraceId + 5_000_000_000L; nextRotationTrace = 0;
        com.mojang.logging.LogUtils.getLogger().info("[AeroIE Rotation] defaults accepted pos={} definition={} degrees=[{},{}] speedDeg={}",
                getBlockPos(), definition.id, defaultspinx, defaultspiny, definition.rotationSpeedDegreesPerTick);
    }

    private void traceRotation(String phase) {
        if (rotationTraceUntil == 0) return;
        long now = System.nanoTime();
        if (now >= rotationTraceUntil) { rotationTraceUntil = 0; return; }
        if (now < nextRotationTrace) return;
        nextRotationTrace = now + 1_000_000_000L;
        com.mojang.logging.LogUtils.getLogger().info(
                "[AeroIE Rotation] phase={} pos={} defaultDeg=[{},{}] actualRad=[{},{}] renderRad=[{},{}] speedDeg={} syncedPose={}",
                phase, getBlockPos(), defaultspinx, defaultspiny, xRot0, yRot0, prevxrot, prevyrot,
                definition.rotationSpeedDegreesPerTick, hasSyncedRotation);
    }

    // Authoritative stepping remains in the established turret base; smoothing is visual only.

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    @Override
    public void tick() {
        if (usesHeavyControlSemantics() && !heavyAutomatic) {
            tickManualHeavyControl();
        } else {
            super.tick();
        }
        if (level == null || level.isClientSide) {
            return;
        }
        traceRotation("server-tick");
        tickPendingProjectileVolley();
        if (targetDistance <= 0.0D && clearLaserDistances()) {
            sendData();
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            // Function: validate deleted external OBJ files once when the placed custom device loads.
            CustomDeviceResourceGuard.removePlacedDeviceIfMissingObj(level, worldPosition, definition);
        }
    }

    private void tickManualHeavyControl() {
        Level level = getLevel();
        if (level == null || level.isClientSide) {
            return;
        }
        currentworldpos = getTurretAimOriginWorld();
        tickFireCooldown(heavyFireRequested);
        if (targetPos == null || targetPos.equals(Vec3.ZERO)) {
            returnToDefaultRotation();
        } else {
            double[] angles = computeTargetAimAngles(targetPos);
            if (angles != null) {
                targetxrot = (float) angles[0];
                targetyrot = (float) angles[1];
                xRot0 = closestReachableX(xRot0, getMaxSpinSpeed(), targetxrot);
                yRot0 = closestReachableY(yRot0, getMaxSpinSpeed(), targetyrot);
                if (xOK && yOK && heavyFireRequested && isHeavyChannelArmed()
                        && isFireCooldownReady() && canShootCurrentTarget() && consumeAmmoForShot()) {
                    beginProjectileVolley(targetPos);
                    consumeFireCooldown();
                    muzzleFlashTicks = 10;
                }
            }
        }
        setAnimData(XROT, xRot0);
        setAnimData(YROT, yRot0);
        markUpdated();
    }

    @Override
    protected double getProjectileSpeedBlocksPerTick() {
        // Both OBJ and Gecko ordinary/heavy turrets share the configured projectile's speed units.
        return isEnergyTurret() ? 0 : definition.projectileSpeedBlocksPerSecond / 20.0D;
    }

    @Override
    protected Vec3 getTurretAimOriginWorld() {
        // A raised/off-center custom muzzle is not the block center: use the same origin for lead and launch.
        if (!isEnergyTurret() && getLevel() != null) {
            Vec3 muzzle = resolveFirepointWorld(currentProjectileFirepoint());
            if (muzzle != null) return muzzle;
        }
        return super.getTurretAimOriginWorld();
    }

    @Override
    protected double[] computeTargetAimAngles(Vec3 targetWorldPos) {
        if (isEnergyTurret() || getLevel() == null) return super.computeTargetAimAngles(targetWorldPos);
        SubLevel ship = ServerShipUtils.getSubLevelAtBlockPos(getLevel(),getBlockPos());
        Vec3 local = ship == null ? targetWorldPos : ship.logicalPose().transformPositionInverse(targetWorldPos);
        // Turning a long/off-center cannon moves its muzzle; solve that offset in this tick, in block-local precision.
        return CustomTurretFirepointTransform.aimAngles(definition,currentProjectileFirepoint(),
                new Vector3d(local.x-getBlockPos().getX(),local.y-getBlockPos().getY(),local.z-getBlockPos().getZ()),
                getBlockState().getValue(com.kodu16.vsie.content.turret.AbstractTurretBlock.FACING).getSerializedName(),xRot0,yRot0);
    }

    private boolean isProjectileBarrelAligned() {
        if (isEnergyTurret()) return true;
        Vec3 barrel = getCurrentBarrelDirectionWorld();
        Vec3 muzzle = resolveFirepointWorld(currentProjectileFirepoint());
        // Recheck after the current tick's rotation; stale xOK/yOK flags alone cannot authorize a shell.
        return barrel != null && muzzle != null && targetPos != null
                && com.kodu16.vsie.content.turret.TurretAimPrediction.isAligned(
                new Vector3d(muzzle.x,muzzle.y,muzzle.z), new Vector3d(targetPos.x,targetPos.y,targetPos.z),
                new Vector3d(barrel.x,barrel.y,barrel.z));
    }

    private int currentProjectileFirepoint() {
        // Pending barrels aim individually; a new volley starts with firepoint1.
        return pendingVolleyIndex > 0 ? pendingVolleyIndex : 1;
    }

    @Override
    protected Vec3 getEntityAimPoint(LivingEntity target) {
        if (isEnergyTurret()) return super.getEntityAimPoint(target);
        // A finite-speed shell aims inside the hitbox, not at feet that can be extrapolated below the ground.
        Vec3 point = target.getBoundingBox().getCenter();
        SubLevel ship = ServerShipUtils.getSubLevelAtBlockPos(getLevel(), target.blockPosition());
        return ship == null ? point : ship.logicalPose().transformPosition(point);
    }

    @Override
    protected Vector3d getEntityTargetVelocityPerTick(LivingEntity target) {
        if (isEnergyTurret()) return super.getEntityTargetVelocityPerTick(target);
        Vec3 movement = target.getDeltaMovement();
        Vector3d velocity = com.kodu16.vsie.content.turret.TurretAimPrediction.entityVelocity(
                new Vector3d(movement.x, movement.y, movement.z), target.onGround());
        SubLevel ship = ServerShipUtils.getSubLevelAtBlockPos(getLevel(), target.blockPosition());
        // Entity velocity is plot-local on Sable; interception is calculated entirely in world blocks/tick.
        return ship == null ? velocity : ship.logicalPose().transformNormal(velocity).add(getShipTargetVelocityPerTick(ship));
    }

    @Override
    public String getturrettype() {
        return "custom_turret";
    }

    @Override
    public boolean isEnergyTurret() {
        return "energy".equals(definition.weaponType);
    }

    @Override
    public @Nullable Item getAmmoItem() {
        if (isEnergyTurret()) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(definition.ammoItemId);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            return Items.AIR;
        }
        return BuiltInRegistries.ITEM.get(id);
    }

    @Override
    public double getYAxisOffset() {
        return 0.0D;
    }

    @Override
    public double getcannonlength() {
        return 0.0D;
    }

    @Override
    public float getMaxSpinSpeed() {
        return definition.rotationSpeedDegreesPerTick * Mth.DEG_TO_RAD;
    }

    @Override
    public int getCoolDown() {
        return definition.fireCooldownTicks;
    }

    @Override
    public int getenergypertick() {
        return isEnergyTurret() ? definition.energyPerTick : super.getenergypertick();
    }

    @Override
    public float getLaserLayerRadius() {
        return definition.laserRadius;
    }

    @Override
    public float getLaserLayerRed(float t) {
        return (definition.laserColor >>> 16 & 255) / 255.0F;
    }

    @Override
    public float getLaserLayerGreen(float t) {
        return (definition.laserColor >>> 8 & 255) / 255.0F;
    }

    @Override
    public float getLaserLayerBlue(float t) {
        return (definition.laserColor & 255) / 255.0F;
    }

    @Override
    public float getLaserLayerAlpha(float t) {
        return (definition.laserColor >>> 24 & 255) / 255.0F;
    }

    @Override
    public boolean supportsBlockDestructionToggle() {
        return !isEnergyTurret();
    }

    @Override
    protected boolean canShootCurrentTarget() {
        // Function: heavy automatic fire remains gated by the control seat's armed channel selection.
        return pendingVolleyIndex == 0
                && isProjectileBarrelAligned()
                && (!usesHeavyControlSemantics() || !heavyAutomatic || isHeavyChannelArmed())
                && super.canShootCurrentTarget();
    }

    @Override
    public void shootentity() {
        if (isEnergyTurret()) {
            fireEnergyVolley(targetentity);
        } else {
            beginProjectileVolley(targetPos);
        }
    }

    @Override
    public void shootship() {
        if (isEnergyTurret()) {
            fireEnergyVolley(null);
        } else {
            beginProjectileVolley(targetPos);
        }
    }

    private void fireEnergyVolley(@Nullable LivingEntity entityTarget) {
        Level level = getLevel();
        if (level == null || level.isClientSide) {
            return;
        }
        boolean fired = false;
        ensureLaserDistanceSize();
        // Zero authored points use a single emitter at the model origin.
        for (int index = 1; index <= definition.effectiveFirepointCount(); index++) {
            Vec3 firepoint = resolveFirepointWorld(index);
            if (firepoint == null) {
                laserDistances[index - 1] = 0.0D;
                continue;
            }
            fired = true;
            playPointFx(index, firepoint);
            BeamImpact impact = traceBeam(level, firepoint, targetPos, entityTarget);
            laserDistances[index - 1] = impact.position.distanceTo(firepoint);
            if (impact.entity != null) {
                // Function: each unobstructed firepoint beam contributes its own hit and damage.
                impact.entity.hurt(level.damageSources().generic(), 15.0F);
            } else if (impact.block != null && breaksBlocksEnabled()) {
                BlockPos bodyHit = resolveEnergyBodyHit(level, impact.block);
                breakTurretTargetBlockAsMined(level, bodyHit);
            }
        }
        if (fired) {
            queueFireAnimation();
        }
        setChanged();
        sendData();
    }

    private BeamImpact traceBeam(Level level, Vec3 from, Vec3 target, @Nullable LivingEntity entityTarget) {
        if (target == null || from.distanceToSqr(target) < 1.0E-8D) {
            return new BeamImpact(from, null, null);
        }
        BlockHitResult blockHit = LoadedChunkRaycast.clipIgnoringUnloadedChunks(
                level, from, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty());
        Vec3 blockPosition = blockHit.getType() == HitResult.Type.BLOCK ? blockHit.getLocation() : target;
        if (entityTarget != null && entityTarget.isAlive() && !entityTarget.isRemoved()) {
            Optional<Vec3> intercept = entityTarget.getBoundingBox().inflate(0.05D).clip(from, target);
            if (intercept.isPresent() && intercept.get().distanceToSqr(from) <= blockPosition.distanceToSqr(from) + 1.0E-6D) {
                return new BeamImpact(intercept.get(), entityTarget, null);
            }
        }
        return new BeamImpact(blockPosition, null,
                blockHit.getType() == HitResult.Type.BLOCK ? blockHit.getBlockPos() : null);
    }

    private BlockPos resolveEnergyBodyHit(Level level, BlockPos worldHit) {
        if (ServerShipUtils.getSubLevelAtBlockPos(level, worldHit) != null) {
            return worldHit;
        }
        SubLevel selectedShip = getSelectedTargetShip();
        if (selectedShip == null) {
            return worldHit;
        }
        // Function: world collision points on a Sable ship map back to the ship body's stored block coordinates.
        return BlockPos.containing(selectedShip.logicalPose().transformPositionInverse(Vec3.atCenterOf(worldHit)));
    }

    private void beginProjectileVolley(Vec3 target) {
        if (target == null || target.equals(Vec3.ZERO)) {
            return;
        }
        if (!launchProjectile(1)) {
            return;
        }
        queueFireAnimation();
        if (definition.firepointCount > 1) {
            pendingVolleyIndex = 2;
            pendingVolleyDelay = definition.firepointIntervalTicks;
        }
    }

    private void tickPendingProjectileVolley() {
        if (isEnergyTurret() || pendingVolleyIndex == 0) {
            return;
        }
        if (--pendingVolleyDelay > 0) {
            return;
        }
        // A moving target may leave the barrel axis between shots in a multi-muzzle volley.
        if (!isProjectileBarrelAligned()) return;
        if (!consumeAmmoForShot()) {
            clearPendingVolley();
            return;
        }
        launchProjectile(pendingVolleyIndex);
        pendingVolleyIndex++;
        if (pendingVolleyIndex > definition.effectiveFirepointCount()) {
            clearPendingVolley();
        } else {
            pendingVolleyDelay = definition.firepointIntervalTicks;
        }
    }

    private boolean launchProjectile(int firepointIndex) {
        Level level = getLevel();
        Vec3 firepoint = resolveFirepointWorld(firepointIndex);
        if (level == null || level.isClientSide || firepoint == null) {
            return false;
        }
        // Use the current server barrel pose, not a target line or delayed client direction sample.
        Vec3 direction = getCurrentBarrelDirectionWorld();
        if (direction == null || direction.lengthSqr() < 1.0E-8D) {
            return false;
        }
        playPointFx(firepointIndex, firepoint);
        CustomTurretProjectileEntity projectile =
                new CustomTurretProjectileEntity(vsieEntities.CUSTOM_TURRET_PROJECTILE.get(), level);
        projectile.configure(definition, getBlockPos());
        projectile.setPos(firepoint);
        projectile.setLaunchSubLevel(ServerShipUtils.getSubLevelAtBlockPos(level, getBlockPos()));
        projectile.setPreciseLaunchVelocity(direction);
        projectile.setBreaksBlocksEnabled(breaksBlocksEnabled());
        // Custom projectile lifetime and render configuration move into independent flight data.
        com.kodu16.vsie.foundation.projectile.ProjectileFlightManager.spawn(projectile);
        return true;
    }

    private void queueFireAnimation() {
        if (definition.fireAnimation.isBlank()) {
            return;
        }
        // Function: sync a monotonic pulse instead of relying on transient client-only render state.
        fireAnimationSequence++;
        setChanged();
        sendData();
    }

    private void playPointFx(int firepointIndex, Vec3 firepoint) {
        CustomDeviceDefinition.Bone bone = definition.findBone("firepoint" + firepointIndex);
        if (bone == null || !bone.pointFx.isEnabled()) {
            return;
        }
        Vector3d direction = sampledFirepointDirections.getOrDefault(firepointIndex, new Vector3d(0.0D, 0.0D, 1.0D));
        ModNetworking.sendToAll(new FxPositionS2CPacket(
                bone.pointFx.resourceLocation(), firepoint.x, firepoint.y, firepoint.z,
                CustomFxTransform.rotationForDirection(bone.pointFx, direction),
                CustomFxTransform.scaleVector(bone.pointFx), false, true));
    }

    private @Nullable Vec3 resolveFirepointWorld(int index) {
        Vector3d sampled = sampledFirepoints.get(index);
        Level level = getLevel();
        if (!isEnergyTurret() && level != null) {
            // OBJ and imported Gecko bones are serialized in the definition, so no client sample or disk IO is needed.
            Float pitch = level.isClientSide() && !hasSyncedRotation ? getAnimData(XROT) : null;
            Float yaw = level.isClientSide() && !hasSyncedRotation ? getAnimData(YROT) : null;
            var point = CustomTurretFirepointTransform.blockFirepoint(definition, index,
                    getBlockState().getValue(com.kodu16.vsie.content.turret.AbstractTurretBlock.FACING).getSerializedName(),
                    pitch == null ? xRot0 : pitch, yaw == null ? yRot0 : yaw);
            sampled = new Vector3d(getBlockPos().getX() + (double) point.x,
                    getBlockPos().getY() + (double) point.y, getBlockPos().getZ() + (double) point.z);
        }
        // Origin fallback is server-computed, so firing does not require an observing client.
        if (definition.usesOriginFirepoint() && index == 1) {
            org.joml.Vector3f origin = CustomDevicePointTransform.modelOrigin(definition,
                    getBlockState().getValue(com.kodu16.vsie.content.turret.AbstractTurretBlock.FACING).getSerializedName());
            sampled = new Vector3d(getBlockPos().getX() + (double) origin.x,
                    getBlockPos().getY() + (double) origin.y, getBlockPos().getZ() + (double) origin.z);
        }
        if (sampled == null || level == null) {
            return null;
        }
        Vec3 local = new Vec3(sampled.x, sampled.y, sampled.z);
        SubLevel subLevel = ServerShipUtils.getSubLevelAtBlockPos(level, getBlockPos());
        return subLevel == null ? local : subLevel.logicalPose().transformPosition(local);
    }

    private void clearPendingVolley() {
        pendingVolleyIndex = 0;
        pendingVolleyDelay = 0;
    }

    private void ensureLaserDistanceSize() {
        if (laserDistances.length != definition.effectiveFirepointCount()) {
            laserDistances = new double[definition.effectiveFirepointCount()];
        }
    }

    private boolean clearLaserDistances() {
        boolean changed = false;
        for (int index = 0; index < laserDistances.length; index++) {
            if (laserDistances[index] != 0.0D) {
                laserDistances[index] = 0.0D;
                changed = true;
            }
        }
        return changed;
    }

    @Override
    public @NotNull Component getDisplayName() {
        if ("heavyturret".equals(definition.turretType) && !definition.hudShortName.isBlank()) {
            // Function: control-seat HUD uses this compact label for custom heavy turret channel rows.
            return Component.literal(definition.hudShortName);
        }
        return Component.literal(definition.name);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putString(DEFINITION_TAG, definitionJson);
        tag.putInt(FIRE_ANIMATION_SEQUENCE_TAG, fireAnimationSequence);
        // Actual angles are distinct from base xrot/yrot, which describe targets and may be degrees at rest.
        tag.putFloat(ACTUAL_PITCH_TAG, xRot0);
        tag.putFloat(ACTUAL_YAW_TAG, yRot0);
        if (clientPacket && rotationTraceUntil != 0 && System.nanoTime() < rotationTraceUntil)
            tag.putLong(ROTATION_TRACE_TAG, rotationTraceId);
        ensureLaserDistanceSize();
        for (int index = 0; index < laserDistances.length; index++) {
            tag.putDouble(LASER_DISTANCE_PREFIX + (index + 1), laserDistances[index]);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains(DEFINITION_TAG)) {
            try {
                // Function: embedded definitions survive chunk and Sable NBT reconstruction.
                restoreDefinitionJson(tag.getString(DEFINITION_TAG));
            } catch (IllegalArgumentException ignored) {
                // Invalid migrated data leaves the safe fallback definition loaded.
            }
        }
        fireAnimationSequence = tag.getInt(FIRE_ANIMATION_SEQUENCE_TAG);
        if (tag.contains(ACTUAL_PITCH_TAG) && tag.contains(ACTUAL_YAW_TAG)) {
            float pitch = tag.getFloat(ACTUAL_PITCH_TAG), yaw = tag.getFloat(ACTUAL_YAW_TAG);
            if (Float.isFinite(pitch) && Float.isFinite(yaw)) {
                xRot0 = pitch; yRot0 = yaw; hasSyncedRotation = true;
            }
        }
        long trace = tag.getLong(ROTATION_TRACE_TAG);
        if (clientPacket && trace != 0 && trace != rotationTraceId) {
            rotationTraceId = trace; rotationTraceUntil = System.nanoTime() + 5_000_000_000L; nextRotationTrace = 0;
            com.mojang.logging.LogUtils.getLogger().info("[AeroIE Rotation] client-received pos={} actualRad=[{},{}] syncedPose={}",
                    getBlockPos(), xRot0, yRot0, hasSyncedRotation);
        }
        ensureLaserDistanceSize();
        for (int index = 0; index < laserDistances.length; index++) {
            String key = LASER_DISTANCE_PREFIX + (index + 1);
            laserDistances[index] = tag.contains(key) ? tag.getDouble(key) : 0.0D;
        }
    }

    private void restoreDefinitionJson(String json) {
        CustomDeviceDefinition parsed = CustomDeviceDefinition.fromJson(json);
        restoreDefinition(parsed);
    }

    private void restoreDefinition(CustomDeviceDefinition parsed) {
        String restoredJson = parsed.toJson();
        // Repeated block updates must not restart an in-progress visual interpolation.
        if (!definitionJson.equals(restoredJson)) { renderedPitch.reset(); renderedYaw.reset(); }
        definition = parsed;
        definitionJson = restoredJson;
        sampledFirepoints.keySet().removeIf(index -> index > definition.firepointCount);
        sampledFirepointDirections.keySet().removeIf(index -> index > definition.firepointCount);
        ensureLaserDistanceSize();
    }

    private static Vector3d sanitizedDirection(Vector3d direction) {
        if (direction == null || !Double.isFinite(direction.x) || !Double.isFinite(direction.y)
                || !Double.isFinite(direction.z) || direction.lengthSquared() < 1.0E-8D) {
            return new Vector3d(0.0D, 0.0D, 1.0D);
        }
        return new Vector3d(direction).normalize();
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "custom_fire", 0, this::fireAnimationController));
    }

    private PlayState fireAnimationController(AnimationState<CustomTurretBlockEntity> state) {
        if (definition.fireAnimation.isBlank()) {
            return PlayState.STOP;
        }
        if (observedFireAnimationSequence != fireAnimationSequence) {
            observedFireAnimationSequence = fireAnimationSequence;
            String animationName = definition.fireAnimationName.isBlank()
                    ? CustomTurretAnimationResources.defaultAnimationName(definition.deviceType, definition.fireAnimation)
                    : definition.fireAnimationName;
            // Restart identical firing clips on successive volleys.
            state.getController().forceAnimationReset();
            // Firing is a one-shot event, regardless of loop/hold flags in the imported clip.
            state.setAnimation(RawAnimation.begin().then(animationName,
                    software.bernie.geckolib.animation.Animation.LoopType.PLAY_ONCE));
            return PlayState.CONTINUE;
        }
        // Stop evaluating time-based expressions and let GeckoLib restore the resting pose.
        return state.getController().getCurrentRawAnimation() == null || state.getController().hasAnimationFinished()
                ? PlayState.STOP : PlayState.CONTINUE;
    }

    private record BeamImpact(Vec3 position, @Nullable LivingEntity entity, @Nullable BlockPos block) {
    }
}
