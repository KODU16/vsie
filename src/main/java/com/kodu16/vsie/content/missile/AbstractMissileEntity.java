package com.kodu16.vsie.content.missile;

import com.kodu16.vsie.config.CombatDamage;

import com.kodu16.vsie.content.missile.client.MissileSoundManager;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.foundation.projectile.ProjectileFlightManager;
import com.kodu16.vsie.foundation.projectile.CachedFlightProjectile;
import net.minecraft.world.phys.HitResult;
import com.kodu16.vsie.registries.vsieSounds;
import com.lowdragmc.photon.client.fx.EntityEffectExecutor;
import com.kodu16.vsie.foundation.client.ProjectileEffectExecutor;
import com.lowdragmc.photon.client.fx.FXHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animatable.instance.SingletonAnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.constant.dataticket.SerializableDataTicket;

import java.util.UUID;

public abstract class AbstractMissileEntity extends AbstractHurtingProjectile implements GeoEntity, CachedFlightProjectile {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private static final EntityDataAccessor<Float> DATA_SPEED = SynchedEntityData.defineId(AbstractMissileEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_AGE = SynchedEntityData.defineId(AbstractMissileEntity.class, EntityDataSerializers.INT);
    private static final float DEFAULT_SPEED_ONSTART = com.kodu16.vsie.foundation.projectile.ProjectileBallistics.MISSILE_SPEED;
    private static final float DEFAULT_MAX_TURN_RATE_PER_TICK = 0.15F;
    // The independent data flight owns the missile's complete five-second lifetime.
    private static final int MAX_LIFETIME_TICKS = com.kodu16.vsie.foundation.projectile.ProjectileBallistics.MISSILE_LIFETIME;
    private static final float MISSILE_EXPLOSION_POWER = 16.0F;
    private static final double IMPACT_BLOCK_BREAK_RADIUS = 5.0D;
    private static final double TARGET_PROXIMITY_FUSE_RADIUS = 1.5D;
    private static final ResourceLocation MISSILE_SWITCH_TRACK_FX = ResourceLocation.fromNamespaceAndPath("vsie", "missile_switchtrack");
    private static final ResourceLocation MISSILE_TRAIL_FX = ResourceLocation.fromNamespaceAndPath("vsie", "missile_trail");

    private final AnimatableInstanceCache cache = new SingletonAnimatableInstanceCache(this);
    private SubLevel target;
    private UUID launchSubLevelId;
    private Vec3 currentDirection = null;
    private float maxTurnRatePerTick = DEFAULT_MAX_TURN_RATE_PER_TICK;
    // Function: client-side FX state prevents replaying the transition and trail effects every tick.
    private boolean switchTrackFxStarted = false;
    private boolean trailFxStarted = false;
    private boolean launchSoundPlayed = false;
    private boolean detonated;
    private boolean verticalLaunch;
    public void setVerticalLaunch() { verticalLaunch = true; }
    private CombatDamage profile() {
        return CombatDamage.of(verticalLaunch ? "weapons.verticle_launching_slot" : "weapons.basic_missile_launcher");
    }
    private int detonationDestroyedBlocks;

    public float xRot0 = 0f;
    public float yRot0 = 0f;
    public static SerializableDataTicket<Double> MISSILE_MOMENTUM_X;
    public static SerializableDataTicket<Double> MISSILE_MOMENTUM_Y;
    public static SerializableDataTicket<Double> MISSILE_MOMENTUM_Z;

    public AbstractMissileEntity(EntityType<? extends AbstractMissileEntity> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        // A launch template starts at rest; the data flight begins guidance on its first tick.
        builder.define(DATA_SPEED, DEFAULT_SPEED_ONSTART);
        builder.define(DATA_AGE, 0);
    }

    public void setTarget(SubLevel ship) {
        this.target = ship;
    }

    public void setLaunchSubLevel(SubLevel subLevel) {
        this.launchSubLevelId = subLevel == null ? null : subLevel.getUniqueId();
    }

    public void setInitialDirection(Vec3 direction) {
        // Retain launcher orientation for the zero-speed spawn visual.
        if (direction.lengthSqr() < 1.0E-6D) {
            return;
        }
        this.currentDirection = direction.normalize();
        this.setSpeed(DEFAULT_SPEED_ONSTART);
        this.setDeltaMovement(this.currentDirection.scale(getSpeed()));
        updateRotationFromMovement(this.currentDirection);
    }

    public abstract String getmissiletype();

    public void setMaxTurnRate(float radiansPerTick) {
        this.maxTurnRatePerTick = radiansPerTick;
    }

    @Override public com.kodu16.vsie.foundation.projectile.ManagedProjectile managedFlight() {
        // Guidance carries UUIDs and vectors, not a missile or a strong target-ship reference.
        var state = new com.kodu16.vsie.foundation.projectile.ManagedProjectile(getUUID(), (ServerLevel)level(), getType(),
                com.kodu16.vsie.foundation.projectile.ManagedProjectile.Kind.MISSILE, position(), Vec3.ZERO,
                entityData.get(DATA_AGE), MAX_LIFETIME_TICKS, managedData());
        state.launchShip = launchSubLevelId;
        state.targetShip = target == null ? null : target.getUniqueId();
        state.owner = getOwner() == null ? null : getOwner().getUUID();
        state.turnRate = maxTurnRatePerTick; state.radius = Math.max(.3,getBbWidth()*.5); state.eyeHeight = getEyeHeight();
        state.fxStart = 0; state.fxEnd = MAX_LIFETIME_TICKS;
        state.effects = java.util.List.of(new com.kodu16.vsie.foundation.projectile.ProjectileFxSpec(MISSILE_SWITCH_TRACK_FX),
                new com.kodu16.vsie.foundation.projectile.ProjectileFxSpec(MISSILE_TRAIL_FX));
        playLaunchSoundOnce();
        return state;
    }

    @Override public CompoundTag managedData() {
        CompoundTag data = new CompoundTag(); addAdditionalSaveData(data); return data;
    }
    @Override public void restoreManaged(CompoundTag data, int age) {
        readAdditionalSaveData(data); tickCount = age; entityData.set(DATA_AGE,age);
    }
    @Override public void managedLaunchShip(UUID ship) { launchSubLevelId = ship; }
    @Override public void managedHit(HitResult hit) {
        // Managed hits already contain the authoritative world contact; no vanilla flight callback is required.
        if (hit.getType() == HitResult.Type.MISS) return;
        if (hit instanceof BlockHitResult block && isLaunchSubLevelBlock(block.getBlockPos())) return;
        if (hit instanceof net.minecraft.world.phys.EntityHitResult contact) onHitEntity(contact);
        else detonateAt(hit.getLocation());
    }
    @Override public void managedExpire() { detonateAt(position()); }

    /** Returns an optional proximity-fuse point; all guidance otherwise updates plain flight data. */
    public static Vec3 guideManaged(com.kodu16.vsie.foundation.projectile.ManagedProjectile state) {
        double speed = com.kodu16.vsie.foundation.projectile.ProjectileBallistics.missileSpeedAtAge(state.lifetime.age());
        Vec3 direction = state.velocity.lengthSqr() < 1E-10 ? null : state.velocity.normalize();
        Vec3 targetPoint = null;
        Vec3 targetVelocity = Vec3.ZERO;
        var container = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(state.level);
        // UUID lookup stays constant-time; migrating ownership must not add a per-missile fleet scan.
        if (state.targetShip != null && container != null
                && container.getSubLevel(state.targetShip) instanceof ServerSubLevel ship && !ship.isRemoved()) {
            targetPoint = ServerShipUtils.getCenterOfMassWorld(ship);
            if (targetPoint == null) targetPoint = ServerShipUtils.getStructureCenterWorld(ship);
            if (ship.latestLinearVelocity.isFinite()) targetVelocity = new Vec3(
                    ship.latestLinearVelocity.x(), ship.latestLinearVelocity.y(), ship.latestLinearVelocity.z()).scale(1.0 / 20);
        }
        if (targetPoint != null) {
            direction = guidedDirection(state.position, direction, targetPoint, speed, state.turnRate);
        }
        if (direction != null) state.velocity = direction.scale(speed);
        return targetPoint == null ? null : fusePoint(state.position, state.velocity, targetPoint, targetVelocity);
    }

    private static Vec3 guidedDirection(Vec3 position, Vec3 direction, Vec3 target, double speed, double turnRate) {
        var next = MissileGuidanceMath.direction(new org.joml.Vector3d(position.x, position.y, position.z),
                direction == null ? new org.joml.Vector3d() : new org.joml.Vector3d(direction.x, direction.y, direction.z),
                new org.joml.Vector3d(target.x, target.y, target.z), speed, turnRate);
        return new Vec3(next.x, next.y, next.z);
    }

    private static Vec3 fusePoint(Vec3 position, Vec3 velocity, Vec3 target, Vec3 targetVelocity) {
        double fraction = MissileGuidanceMath.fuseFraction(new org.joml.Vector3d(position.x, position.y, position.z),
                new org.joml.Vector3d(velocity.x, velocity.y, velocity.z), new org.joml.Vector3d(target.x, target.y, target.z),
                new org.joml.Vector3d(targetVelocity.x, targetVelocity.y, targetVelocity.z), TARGET_PROXIMITY_FUSE_RADIUS);
        return Double.isFinite(fraction) ? position.add(velocity.scale(fraction)) : null;
    }

    public float getSpeed() {
        return this.entityData.get(DATA_SPEED);
    }

    public void setSpeed(float speed) {
        this.entityData.set(DATA_SPEED, speed);
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide) {
            // Migrate any legacy insertion into plain flight data before it can tick native movement or guidance.
            ProjectileFlightManager.spawn(this);
            // Bypass this class's untrack hook: removing the old carrier must preserve the new data flight.
            super.remove(Entity.RemovalReason.DISCARDED);
            return;
        }
        // Client objects provide only visuals and sound; pose packets own their movement.
        handleClientGuidanceFx();
        handleClientLoopSound();
        updateRotationFromMovement(this.getDeltaMovement());
    }

    @OnlyIn(Dist.CLIENT)
    private void handleClientLoopSound() {
        MissileSoundManager.updateMissile(this);
    }

    @OnlyIn(Dist.CLIENT) public void managedClientSound() {
        // Render-only missiles are not ticked by ClientLevel, but retain their moving loop sound.
        handleClientLoopSound();
    }

    @OnlyIn(Dist.CLIENT)
    private void handleClientGuidanceFx() {
        if (!switchTrackFxStarted) {
            // Guidance effects begin with the zero-speed spawn and play once.
            startEntityFx(MISSILE_SWITCH_TRACK_FX);
            switchTrackFxStarted = true;
        }
        if (!trailFxStarted) {
            // Function: keep missile_trail.fx attached for the rest of the guided flight.
            startEntityFx(MISSILE_TRAIL_FX);
            trailFxStarted = true;
        }
    }

    @Override
    public java.util.List<com.kodu16.vsie.foundation.projectile.ProjectileFxSpec> photonEffects() {
        // The independent visual anchor starts these effects immediately.
        return java.util.List.of(new com.kodu16.vsie.foundation.projectile.ProjectileFxSpec(MISSILE_SWITCH_TRACK_FX),
                new com.kodu16.vsie.foundation.projectile.ProjectileFxSpec(MISSILE_TRAIL_FX));
    }

    @OnlyIn(Dist.CLIENT)
    private void startEntityFx(ResourceLocation fxId) {
        var fx = FXHelper.getFX(fxId);
        if (fx == null) {
            return;
        }
        var effect = new ProjectileEffectExecutor(fx, this.level(), this, EntityEffectExecutor.AutoRotate.XROT);
        effect.setForcedDeath(false);
        effect.start();
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        if (!this.level().isClientSide) {
            if (isLaunchSubLevelBlock(result.getBlockPos())) {
                // Function: missiles pass through their own launch ship without detonation or block damage.
                return;
            }
            if (shouldDetonateOnBlockHit(result)) {
                // Function: after guidance starts, impacts outside the launch ship detonate at the exact contact point.
                detonateAt(result.getLocation());
            }
        }
    }

    @Override protected void onHitEntity(net.minecraft.world.phys.EntityHitResult result) {
        // Compatibility impact entry points must detonate on entity contacts too.
        if (!level().isClientSide && !detonated) {
            profile().hit(result.getEntity(),level().damageSources().generic(),0);
            detonateAt(result.getLocation());
        }
    }

    protected void detonateAt(Vec3 position) {
        if (detonated) return;
        detonated = true;
        if (this.level() instanceof ServerLevel serverLevel) {
            detonationDestroyedBlocks = 0;
            var profile = profile();
            if (profile.blocks()) destroyBlocksInSphere(serverLevel,position,profile.size(IMPACT_BLOCK_BREAK_RADIUS));
            var explosion = profile.blast(serverLevel,this,position,MISSILE_EXPLOSION_POWER);
            int distantObservers = 0;
            // Vanilla broadcasts explosions only within 64 blocks; distant missile hits need the same visual packet.
            for (var player : serverLevel.players()) {
                if (explosion == null || player.distanceToSqr(position) < 4096.0) continue;
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundExplodePacket(
                        position.x, position.y, position.z, profile.strength(MISSILE_EXPLOSION_POWER), java.util.List.of(), Vec3.ZERO,
                        explosion.getBlockInteraction(), explosion.getSmallExplosionParticles(),
                        explosion.getLargeExplosionParticles(), explosion.getExplosionSound()));
                distantObservers++;
            }
            LOGGER.info("[AeroIE Missile] event=DETONATION id={} age={} dimension={} world={} destroyedBlocks={} distantObservers={}",
                    getUUID(), tickCount, serverLevel.dimension().location(), position, detonationDestroyedBlocks, distantObservers);
        }
        this.discard();
    }

    private void playLaunchSoundOnce() {
        if (launchSoundPlayed) {
            return;
        }

        launchSoundPlayed = true;
        this.level().playSound(
                null,
                this.getX(),
                this.getY(),
                this.getZ(),
                vsieSounds.MISSILE_DECOUPLER_FIRE.get(),
                SoundSource.HOSTILE,
                0.9F,
                1.0F
        );
    }

    private boolean shouldDetonateOnBlockHit(BlockHitResult result) {
        SubLevel hitSubLevel = ServerShipUtils.getSubLevelAtBlockPos(this.level(), result.getBlockPos());
        if (hitSubLevel == null) {
            return true;
        }
        if (launchSubLevelId == null) {
            return true;
        }
        return !launchSubLevelId.equals(hitSubLevel.getUniqueId());
    }

    private boolean isLaunchSubLevelBlock(BlockPos pos) {
        if (launchSubLevelId == null) {
            return false;
        }
        SubLevel hitSubLevel = ServerShipUtils.getSubLevelAtBlockPos(this.level(), pos);
        return hitSubLevel != null && launchSubLevelId.equals(hitSubLevel.getUniqueId());
    }

    protected void destroyBlocksInSphere(ServerLevel level, Vec3 impactPoint, double radius) {
        double safeRadius = Math.max(0.0D, radius);
        int blockRadius = (int) Math.ceil(safeRadius);
        BlockPos center = BlockPos.containing(impactPoint);
        double radiusSqr = safeRadius * safeRadius;

        for (int x = -blockRadius; x <= blockRadius; x++) {
            for (int y = -blockRadius; y <= blockRadius; y++) {
                for (int z = -blockRadius; z <= blockRadius; z++) {
                    if (safeRadius > 0.0D && x * x + y * y + z * z > radiusSqr) {
                        continue;
                    }
                    BlockPos targetPos = center.offset(x, y, z);
                    if (!level.isLoaded(targetPos)) continue; // Do not load chunks outside the impact.
                    BlockState state = level.getBlockState(targetPos);
                    if (!canMissileBreakBlock(level, targetPos, state)) {
                        continue;
                    }
                    if (level.random.nextDouble() > computeBlockBreakProbability(level, targetPos, impactPoint, safeRadius)) {
                        continue;
                    }
                    breakBlockAsMined(level, targetPos);
                }
            }
        }
        // Ships store blocks in plots, often millions of blocks away from the world-space contact.
        var container = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level);
        if (container != null) for (var ship : container.getAllSubLevels()) {
            if (!ship.isRemoved()) destroyShipBlocksInSphere(level, ship, impactPoint, safeRadius);
        }
    }

    private void destroyShipBlocksInSphere(ServerLevel level, SubLevel ship, Vec3 impactPoint, double radius) {
        var worldBounds = ship.boundingBox();
        if (impactPoint.x + radius < worldBounds.minX() || impactPoint.x - radius > worldBounds.maxX()
                || impactPoint.y + radius < worldBounds.minY() || impactPoint.y - radius > worldBounds.maxY()
                || impactPoint.z + radius < worldBounds.minZ() || impactPoint.z - radius > worldBounds.maxZ()) return;
        var plotBounds = ship.getPlot().getBoundingBox();
        if (plotBounds == null) return;
        var minimum = new org.joml.Vector3d(Double.POSITIVE_INFINITY);
        var maximum = new org.joml.Vector3d(Double.NEGATIVE_INFINITY);
        // Inverse-transform all corners so rotated/scaled ships get a conservative local candidate box.
        for (int corner = 0; corner < 8; corner++) {
            Vec3 local = ship.logicalPose().transformPositionInverse(impactPoint.add(
                    (corner & 1) == 0 ? -radius : radius,
                    (corner & 2) == 0 ? -radius : radius,
                    (corner & 4) == 0 ? -radius : radius));
            minimum.min(new org.joml.Vector3d(local.x, local.y, local.z));
            maximum.max(new org.joml.Vector3d(local.x, local.y, local.z));
        }
        int minX = Math.max(plotBounds.minX(), Mth.floor(minimum.x));
        int minY = Math.max(plotBounds.minY(), Mth.floor(minimum.y));
        int minZ = Math.max(plotBounds.minZ(), Mth.floor(minimum.z));
        int maxX = Math.min(plotBounds.maxX(), Mth.floor(maximum.x));
        int maxY = Math.min(plotBounds.maxY(), Mth.floor(maximum.y));
        int maxZ = Math.min(plotBounds.maxZ(), Mth.floor(maximum.z));
        for (int x = minX; x <= maxX; x++) for (int y = minY; y <= maxY; y++) for (int z = minZ; z <= maxZ; z++) {
            BlockPos pos = new BlockPos(x, y, z);
            if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
            Vec3 world = ship.logicalPose().transformPosition(Vec3.atCenterOf(pos));
            double distance = world.distanceTo(impactPoint);
            if (distance > radius) continue;
            BlockState state = level.getBlockState(pos);
            if (!canMissileBreakBlock(level, pos, state)) continue;
            double hardness = Math.max(0, state.getDestroySpeed(level, pos));
            double ratio = radius <= 1E-6 ? 0 : distance / radius;
            double probability = Math.clamp((1.2 - ratio) * (1.2 - hardness / 100), 0, 1);
            if (level.random.nextDouble() <= probability) breakBlockAsMined(level, pos);
        }
    }

    protected boolean canMissileBreakBlock(ServerLevel level, BlockPos pos, BlockState state) {
        return level.isLoaded(pos) && !state.isAir() && state.getDestroySpeed(level, pos) >= 0.0F;
    }

    protected double computeBlockBreakProbability(ServerLevel level, BlockPos pos, Vec3 impactPoint, double maxDistance) {
        BlockState state = level.getBlockState(pos);
        double hardness = Math.max(0.0D, state.getDestroySpeed(level, pos));
        double distanceRatio = maxDistance <= 1.0E-6D ? 0.0D : Vec3.atCenterOf(pos).distanceTo(impactPoint) / maxDistance;
        // Function: match bullet terrain clearing so missile blasts thin out with distance and block hardness.
        return Mth.clamp((1.2D - distanceRatio) * (1.2D - hardness / 100.0D), 0.0D, 1.0D);
    }

    protected boolean breakBlockAsMined(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false; // Query loaded terrain only.
        BlockState state = level.getBlockState(pos);
        if (!canMissileBreakBlock(level, pos, state)) {
            return false;
        }
        level.levelEvent(2001, pos, Block.getId(state));
        boolean destroyed = level.destroyBlock(pos, false, this);
        if (destroyed) detonationDestroyedBlocks++;
        return destroyed;
    }

    protected void updateRotationFromMovement(Vec3 movement) {
        if (movement.lengthSqr() < 1.0E-6D) {
            return;
        }
        float yaw = (float) Math.atan2(movement.x, movement.z) * Mth.RAD_TO_DEG;
        float pitch = (float) Math.atan2(movement.y, Math.sqrt(movement.x * movement.x + movement.z * movement.z)) * Mth.RAD_TO_DEG;
        this.setYRot(yaw);
        this.setXRot(pitch);
        this.yRotO = yaw;
        this.xRotO = pitch;
    }

    @Override
    public boolean shouldBeSaved() {
        // The flight manager owns offscreen missiles; never duplicate them in chunk entity storage.
        return false;
    }

    @Override
    public void remove(Entity.RemovalReason removalReason) {
        if (!this.level().isClientSide() && removalReason == Entity.RemovalReason.UNLOADED_TO_CHUNK) {
            super.remove(removalReason);
            ProjectileFlightManager.unloaded(this);
            return;
        }
        ProjectileFlightManager.untrack(this);
        if (this.level() != null && this.level().isClientSide) {
            stopClientLoopSound();
        }
        super.remove(removalReason);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        // Function: every missile subclass bypasses vanilla distance culling while the server tracks it.
        return true;
    }

    @OnlyIn(Dist.CLIENT)
    private void stopClientLoopSound() {
        MissileSoundManager.stopMissile(this);
    }

    @Override
    public boolean displayFireAnimation() {
        // Function: missiles use their Geo model only; hide Minecraft's built-in burning overlay.
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        // Managed flights reconstruct the missile at impact.
        tag.putBoolean("VerticalLaunch",verticalLaunch);
        if (launchSubLevelId != null) {
            tag.putUUID("LaunchSubLevelId", launchSubLevelId);
        }
        tag.putBoolean("LaunchSoundPlayed", launchSoundPlayed);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        verticalLaunch = tag.getBoolean("VerticalLaunch");
        if (tag.hasUUID("LaunchSubLevelId")) {
            launchSubLevelId = tag.getUUID("LaunchSubLevelId");
        } else {
            launchSubLevelId = null;
        }
        if (tag.contains("LaunchSoundPlayed")) {
            launchSoundPlayed = tag.getBoolean("LaunchSoundPlayed");
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllerRegistrar) {

    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
