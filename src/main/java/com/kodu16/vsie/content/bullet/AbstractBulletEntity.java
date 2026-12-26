package com.kodu16.vsie.content.bullet;

import com.kodu16.vsie.config.CombatDamage;

import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.foundation.client.ProjectileEffectExecutor;
import com.kodu16.vsie.foundation.projectile.ProjectileVisualMath;
import com.kodu16.vsie.foundation.projectile.ProjectileFlightManager;
import com.kodu16.vsie.foundation.projectile.TerrainCollisionCache;
import com.kodu16.vsie.foundation.projectile.ProjectileWorldQueryGuard;
import com.kodu16.vsie.foundation.projectile.CachedFlightProjectile;
import com.kodu16.vsie.registries.vsieSounds;
import com.kodu16.vsie.utility.FxData;
import com.kodu16.vsie.utility.vsieFxHelper;
import com.lowdragmc.photon.client.fx.EntityEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public abstract class AbstractBulletEntity extends Projectile implements CachedFlightProjectile {
    private static final EntityDataAccessor<Float> DATA_LAUNCH_DIR_X =
            SynchedEntityData.defineId(AbstractBulletEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_LAUNCH_DIR_Y =
            SynchedEntityData.defineId(AbstractBulletEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_LAUNCH_DIR_Z =
            SynchedEntityData.defineId(AbstractBulletEntity.class, EntityDataSerializers.FLOAT);

    private static final int DEFAULT_MAX_LIFETIME_TICKS = com.kodu16.vsie.foundation.projectile.ProjectileBallistics.BULLET_LIFETIME;
    private static final double CLIENT_VELOCITY_LERP = 0.55D;

    private int lifeTime = 0;
    private boolean clientMotionFilterReady = false;
    private boolean localVelocityUpdate = false;
    private int clientTicksSincePreciseSync = 0;
    private Vec3 clientVisualPosition = Vec3.ZERO;
    private Vec3 clientVisualVelocity = Vec3.ZERO;
    private Vec3 clientSyncPosition = Vec3.ZERO;
    private Vec3 clientSyncVelocity = Vec3.ZERO;
    private float clientSyncYRot = 0.0F;
    private float clientSyncXRot = 0.0F;
    private boolean lifecycleFxStarted = false;
    private boolean destructionSoundPlayed = false;
    // BulletData supplies the FX resource used by the lifecycle executor.
    private BulletData dataBase = BulletData.createParticleBulletDefault();
    // Function: weapons/turrets can disable terrain damage per shot while preserving entity-hit behaviour.
    private boolean breaksBlocks = true;
    private UUID launchSubLevelId = null;
    private double weaponStrength = 1.0D;

    /** Carries autonomous mount strength into the detached projectile flight record. */
    public void setWeaponStrength(double strength) {
        if (Double.isFinite(strength) && strength > 0.0D)
            weaponStrength=Math.clamp(strength,0.001D,1000.0D);
    }

    protected double weaponStrength() { return weaponStrength; }

    public BulletData getDataBase() {
        return dataBase;
    }

    @Override
    public com.kodu16.vsie.foundation.projectile.ManagedProjectile managedFlight() {
        // Flight owns remaining lifetime and subtype configuration, never this launch template.
        var state = new com.kodu16.vsie.foundation.projectile.ManagedProjectile(getUUID(), (ServerLevel)level(), getType(),
                com.kodu16.vsie.foundation.projectile.ManagedProjectile.Kind.BULLET, position(),
                getDeltaMovement().lengthSqr() == 0 ? Vec3.ZERO : getDeltaMovement().normalize().scale(getSpeed()),
                lifeTime, getMaxLifeTime(), managedData());
        state.launchShip = launchSubLevelId;
        state.owner = getOwner() == null ? null : getOwner().getUUID();
        state.radius = Math.max(.3, getBbWidth() * .5); state.eyeHeight = getEyeHeight();
        state.fxStart = startemitticks(); state.fxEnd = stopemitticks();
        state.effects = photonEffects();
        return state;
    }

    @Override public CompoundTag managedData() {
        CompoundTag data = new CompoundTag(); addAdditionalSaveData(data); return data;
    }

    @Override public void restoreManaged(CompoundTag data, int age) {
        readAdditionalSaveData(data); lifeTime = age; tickCount = age;
    }
    @Override public void managedLaunchShip(UUID ship) { launchSubLevelId = ship; }

    @Override public void managedHit(HitResult hit) {
        // Reuse subtype impact semantics without registering this short-lived callback object in the world.
        if (hit instanceof EntityHitResult entityHit) {
            onHitEntity(entityHit);
            if (shouldDiscardAfterEntityHit(entityHit)) discard();
        } else if (hit instanceof BlockHitResult blockHit) {
            if (isNetherPortalHit(blockHit)) destroyNetherPortalBlock(blockHit);
            if (breaksBlocksEnabled()) onHitBlock(blockHit);
            if (!breaksBlocksEnabled() || shouldDiscardAfterBlockHit(blockHit)) discard();
        }
    }

    @Override public void managedAfterMove(HitResult hit) { afterServerBulletMove(hit); }
    @Override public void managedExpire() { explodeAndDiscardAfterLifetime(); }

    @Override
    public java.util.List<com.kodu16.vsie.foundation.projectile.ProjectileFxSpec> photonEffects() {
        // Seed first-tick FX at the spawn point, before a high-speed bullet travels its first segment.
        if (tickCount + 1 < startemitticks() || tickCount > stopemitticks()) return java.util.List.of();
        FxData data = getDataBase().getFxData();
        FxData.FxUnit unit = data == null ? null : data.resolveUnit(FxData::getAwakeFx);
        return unit == null || unit.getId() == null ? java.util.List.of()
                : java.util.List.of(new com.kodu16.vsie.foundation.projectile.ProjectileFxSpec(unit.getId()));
    }

    public boolean breaksBlocksEnabled() {
        return breaksBlocks;
    }

    public void setBreaksBlocksEnabled(boolean breaksBlocks) {
        this.breaksBlocks = breaksBlocks;
    }

    public AbstractBulletEntity(EntityType<? extends AbstractBulletEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public void setLaunchSubLevel(SubLevel subLevel) {
        // Function: bullets pass through blocks belonging to their launch ship without block damage or motion changes.
        this.launchSubLevelId = subLevel == null ? null : subLevel.getUniqueId();
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        // Function: bullet subclasses handle nether portals as breakable blocks instead of dimension travel.
        return false;
    }

    @Override
    public void tick() {
        // Vanilla damage/explosion callbacks may inspect neighbors; keep those reads non-loading too.
        try (var ignored = ProjectileWorldQueryGuard.enter(this.level())) {
            tickProjectile();
        }
    }

    private void tickProjectile() {
        // Advance vanilla entity counters so tickCount-based FX windows follow the real entity lifetime.
        if (!ProjectileFlightManager.isDetached(this)) super.tick();

        if (!lifecycleFxStarted && this.tickCount >= startemitticks() && this.tickCount <= stopemitticks()) {
            if (this.level().isClientSide()) {
                vsieFxHelper.extractFxUnit(getDataBase().getFxData(), FxData::getAwakeFx)
                        .map(FxData.FxUnit::getId).map(vsieFxHelper::resolveFx)
                        .ifPresent(this::startLifecycleFx);
                lifecycleFxStarted = true;
            }
        }

        Vec3 movement = applyConstantSpeed();
        updateRotationFromMovement(movement);
        Vec3 start = this.position();
        Vec3 end = start.add(movement);

        if (this.level().isClientSide()) {
            tickClientFilteredMotion(movement);
            return;
        }

        ProjectileFlightManager.beginTick(this);
        HitResult hitResult;
        try {
            hitResult = ProjectileFlightManager.trace(this, start, end, launchSubLevelId, this::canHitEntity);
        } catch (TerrainCollisionCache.PendingRead pending) {
            finishServerBulletMove(missAt(start, start.subtract(movement)), false);
            return;
        }
        if (hitResult instanceof BlockHitResult blockHit && blockHit.getType() == HitResult.Type.BLOCK
                && !ProjectileFlightManager.impactReady(this, blockHit)) {
            // The manager silently discards cached hits in unloaded chunks; do not run hit/movement FX callbacks.
            return;
        }

        if (hitResult.getType() == HitResult.Type.ENTITY) {

            this.onHitEntity((EntityHitResult) hitResult);
            if (shouldDiscardAfterEntityHit((EntityHitResult) hitResult)) {
                this.discard();
                return;
            }

        } else if (hitResult.getType() == HitResult.Type.BLOCK) {
            if (isNetherPortalHit((BlockHitResult) hitResult)) {
                destroyNetherPortalBlock((BlockHitResult) hitResult);
                if (breaksBlocksEnabled()) {
                    this.onHitBlock((BlockHitResult) hitResult);
                }
                if (!breaksBlocksEnabled() || shouldDiscardAfterBlockHit((BlockHitResult) hitResult)) {
                    this.discard();
                    return;
                }
            } else {
                if (!breaksBlocksEnabled()) {
                    this.discard();
                    return;
                }

                this.onHitBlock((BlockHitResult) hitResult);
                if (shouldDiscardAfterBlockHit((BlockHitResult) hitResult)) {
                    this.discard();
                    return;
                }
            }
        }

        ProjectileFlightManager.move(this, end);
        finishServerBulletMove(hitResult, true);
    }

    protected boolean shouldDiscardAfterEntityHit(EntityHitResult result) {
        return true;
    }

    protected boolean shouldDiscardAfterBlockHit(BlockHitResult result) {
        return true;
    }

    protected void afterServerBulletMove(HitResult hitResult) {
        // Compatibility hook for external subclasses; built-in penetration is settled entirely on contact.
    }

    protected boolean isCurrentChunkCollisionEligible() {
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return false;
        }
        int chunkX = SectionPos.blockToSectionCoord(Mth.floor(this.getX()));
        int chunkZ = SectionPos.blockToSectionCoord(Mth.floor(this.getZ()));
        return serverLevel.getChunkSource().getChunkNow(chunkX, chunkZ) != null;
    }

    protected boolean canBulletBreakBlock(Level level, BlockPos pos, BlockState state) {
        return level.isLoaded(pos) && !state.isAir() && state.getDestroySpeed(level, pos) >= 0.0F;
    }

    private boolean isNetherPortalHit(BlockHitResult result) {
        return this.level().isLoaded(result.getBlockPos())
                && this.level().getBlockState(result.getBlockPos()).is(Blocks.NETHER_PORTAL);
    }

    private void destroyNetherPortalBlock(BlockHitResult result) {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        BlockPos pos = result.getBlockPos();
        if (!level.isLoaded(pos)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (!state.is(Blocks.NETHER_PORTAL)) {
            return;
        }
        // Function: bullets destroy nether portal blocks on contact so vanilla portal ticking never teleports them.
        level.levelEvent(2001, pos, Block.getId(state));
        level.destroyBlock(pos, false, this);
    }

    protected float getBlockBreakTntChance() {
        return 0.0F;
    }

    protected float getBlockBreakTntPower() {
        return 4.0F;
    }

    protected double getBlockBreakRadius() {
        return 0.0D;
    }

    protected double computeBlockBreakProbability(ServerLevel level, BlockPos pos, Vec3 impactPoint, double maxDistance) {
        BlockState state = level.getBlockState(pos);
        double hardness = Math.max(0.0D, state.getDestroySpeed(level, pos));
        double distanceRatio = maxDistance <= 1.0E-6D ? 0.0D : Vec3.atCenterOf(pos).distanceTo(impactPoint) / maxDistance;
        // Function: bullet break chance falls off with both impact distance and block hardness, but never exceeds 100 percent.
        return Mth.clamp((1.2D - distanceRatio) * (1.2D - hardness / 100.0D), 0.0D, 1.0D);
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
                    if (!level.isLoaded(targetPos)) continue; // Blast damage must not load neighboring chunks.
                    BlockState state = level.getBlockState(targetPos);
                    if (!canBulletBreakBlock(level, targetPos, state)) {
                        continue;
                    }
                    if (level.random.nextDouble() > computeBlockBreakProbability(level, targetPos, impactPoint, safeRadius)) {
                        continue;
                    }
                    breakBlockAsMined(level, targetPos);
                }
            }
        }
    }

    protected boolean breakBlockAsMined(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false; // Query loaded terrain only.
        BlockState state = level.getBlockState(pos);
        if (!canBulletBreakBlock(level, pos, state)) {
            return false;
        }
        // Function: bullet terrain hits should use the vanilla break event while suppressing item drops.
        level.levelEvent(2001, pos, Block.getId(state));
        boolean destroyed = level.destroyBlock(pos, false, this);
        if (destroyed) {
            maybeTriggerBlockBreakTnt(level, pos);
        }
        return destroyed;
    }

    protected void maybeTriggerBlockBreakTnt(ServerLevel level, BlockPos pos) {
        // Particle shells have a distinct, independently tunable secondary blast.
        CombatDamage.bullet(this).followUp(level,this,pos,getBlockBreakTntChance());
    }

    protected int getMaxLifeTime() {
        // Function: short-lived bullets must clear quickly so missed shots cannot pile up near chunk boundaries.
        return DEFAULT_MAX_LIFETIME_TICKS;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_LAUNCH_DIR_X, 0.0F);
        builder.define(DATA_LAUNCH_DIR_Y, 0.0F);
        builder.define(DATA_LAUNCH_DIR_Z, 0.0F);
    }

    private void tickClientFilteredMotion(Vec3 syncedMovement) {
        if (!clientMotionFilterReady) {
            clientMotionFilterReady = true;
            clientVisualPosition = this.position();
            clientVisualVelocity = syncedMovement;
            clientSyncPosition = clientVisualPosition;
            clientSyncVelocity = syncedMovement;
        }

        // Compare end-of-tick positions; feeding position error into velocity caused repeated overshoot and trail gaps.
        Vec3 predictedServerPosition = clientSyncPosition.add(clientSyncVelocity.scale(clientTicksSincePreciseSync + 1));
        clientTicksSincePreciseSync++;
        Vec3 velocityTarget = clientSyncVelocity.lengthSqr() > 1.0E-10D ? clientSyncVelocity : syncedMovement;
        clientVisualVelocity = clientVisualVelocity.lerp(velocityTarget, CLIENT_VELOCITY_LERP);
        Vec3 nextPosition = clientVisualPosition.add(clientVisualVelocity);
        Vec3 positionError = predictedServerPosition.subtract(nextPosition);
        if (positionError.lengthSqr() > ProjectileVisualMath.snapDistanceSquared(getSpeed())) {
            clientVisualPosition = predictedServerPosition;
            clientVisualVelocity = clientSyncVelocity;
            this.setPos(clientVisualPosition);
            updateClientFilteredRotation(clientVisualVelocity);
            return;
        }

        // Correct position without changing the physical trail velocity.
        Vec3 positionCorrection = positionError.lengthSqr() < 1.0E-10 ? Vec3.ZERO
                : positionError.normalize().scale(ProjectileVisualMath.correction(positionError.length(),getSpeed()));
        clientVisualPosition = nextPosition.add(positionCorrection);
        this.setPos(clientVisualPosition);
        updateClientFilteredRotation(clientVisualVelocity);
    }

    private void updateClientFilteredRotation(Vec3 movement) {
        updateRotationFromMovement(movement);
        if (movement.lengthSqr() < 1.0E-6D) {
            this.setYRot(clientSyncYRot);
            this.setXRot(clientSyncXRot);
        }
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (!this.level().isClientSide()) {
            super.lerpTo(x, y, z, yRot, xRot, steps);
            return;
        }

        Vec3 target = new Vec3(x, y, z);
        if (clientMotionFilterReady) {
            Vec3 sampledVelocity = target.subtract(clientSyncPosition)
                    .scale(1.0D / Math.max(1, clientTicksSincePreciseSync));
            if (sampledVelocity.lengthSqr() > 1.0E-10D) {
                // Constant-flight bullets have an explicit direction; packet timing must not bend their trails.
                clientSyncVelocity = normalizeClientSyncVelocity(sampledVelocity, true);
            }
        }
        clientSyncPosition = target;
        clientSyncYRot = yRot;
        clientSyncXRot = xRot;
        clientTicksSincePreciseSync = 0;

        if (!clientMotionFilterReady || this.position().distanceToSqr(target) > ProjectileVisualMath.snapDistanceSquared(getSpeed())) {
            clientMotionFilterReady = true;
            clientVisualPosition = target;
            clientVisualVelocity = normalizeClientSyncVelocity(this.getDeltaMovement(), true);
            this.setPos(target);
        }
        this.setRot(yRot, xRot);
    }

    @Override
    public void setDeltaMovement(Vec3 deltaMovement) {
        super.setDeltaMovement(deltaMovement);
        if (this.level() != null && this.level().isClientSide() && !localVelocityUpdate) {
            clientSyncVelocity = normalizeClientSyncVelocity(deltaMovement, true);
            if (!clientMotionFilterReady) {
                clientVisualVelocity = clientSyncVelocity;
            } else if (clientVisualVelocity.lengthSqr() < 1.0E-10D && deltaMovement.lengthSqr() > 1.0E-10D) {
                clientVisualVelocity = clientSyncVelocity;
            }
        }
    }

    private Vec3 normalizeClientSyncVelocity(Vec3 velocity, boolean preferLaunchDirection) {
        if (velocity.lengthSqr() < 1.0E-10D) {
            return Vec3.ZERO;
        }

        double speed = getSpeed();
        if (speed <= 0.0D || !Double.isFinite(speed)) {
            return velocity;
        }

        if (preferLaunchDirection && this.level() != null && this.level().isClientSide()) {
            // Vanilla clamps each motion component independently, so restoring only the length changes direction.
            Vec3 launchDirection = getSyncedLaunchDirection();
            if (launchDirection.lengthSqr() > 1.0E-10D) {
                return launchDirection.normalize().scale(speed);
            }
        }

        // Function: vanilla entity motion packets clamp components above about 3.9, so restore the intended bullet speed.
        return velocity.normalize().scale(speed);
    }

    public void setPreciseLaunchDirection(Vec3 direction) {
        Vec3 normalized = direction.lengthSqr() < 1.0E-10D ? Vec3.ZERO : direction.normalize();
        this.entityData.set(DATA_LAUNCH_DIR_X, (float) normalized.x);
        this.entityData.set(DATA_LAUNCH_DIR_Y, (float) normalized.y);
        this.entityData.set(DATA_LAUNCH_DIR_Z, (float) normalized.z);
    }

    public void setPreciseLaunchVelocity(Vec3 direction) {
        setPreciseLaunchDirection(direction);
        Vec3 normalized = direction.lengthSqr() < 1.0E-10D ? Vec3.ZERO : direction.normalize();
        this.setDeltaMovement(normalized.scale(getSpeed()));
    }

    // Share the launch offset with turret prediction so flight time starts at the actual spawn position.
    public static final double MUZZLE_SPAWN_BACK_OFFSET = 2.0D;

    public static Vec3 spawnBehindMuzzle(Vec3 muzzle, Vec3 direction) {
        Vec3 normalized = direction.lengthSqr() < 1.0E-10D ? Vec3.ZERO : direction.normalize();
        // Function: mirror CBC's stable launch setup by spawning just behind the muzzle along the same shot axis.
        return muzzle.subtract(normalized.scale(MUZZLE_SPAWN_BACK_OFFSET));
    }

    private Vec3 getSyncedLaunchDirection() {
        return new Vec3(
                this.entityData.get(DATA_LAUNCH_DIR_X),
                this.entityData.get(DATA_LAUNCH_DIR_Y),
                this.entityData.get(DATA_LAUNCH_DIR_Z)
        );
    }

    private void finishServerBulletMove(HitResult hitResult, boolean allowAfterMove) {
        lifeTime++;
        if (allowAfterMove) {
            afterServerBulletMove(hitResult);
        }
        if (this.isRemoved()) {
            return;
        }

        if (lifeTime >= getMaxLifeTime()) {
            explodeAndDiscardAfterLifetime();
        }
    }

    private BlockHitResult missAt(Vec3 location, Vec3 previous) {
        Vec3 direction = previous.subtract(location);
        return BlockHitResult.miss(location, Direction.getNearest(direction.x, direction.y, direction.z), BlockPos.containing(location));
    }

    protected void explodeAndDiscardAfterLifetime() {
        // Function: bullets must be hard-cleared on timeout so missed shots cannot linger or trigger extra cleanup work.
        this.discard();
    }

    @Override
    public boolean shouldBeSaved() {
        // Shots are transient and managed separately while outside entity-ticking chunks.
        return false;
    }

    @Override
    public void remove(Entity.RemovalReason removalReason) {
        if (!this.level().isClientSide() && removalReason == Entity.RemovalReason.UNLOADED_TO_CHUNK) {
            super.remove(removalReason);
            ProjectileFlightManager.unloaded(this);
            return;
        }
        if (!ProjectileFlightManager.isDetaching(this)) {
            ProjectileFlightManager.untrack(this);
            playDestroySoundOnce();
        }
        super.remove(removalReason);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        // Function: every bullet subclass bypasses vanilla distance culling while the server tracks it.
        return true;
    }

    private void playDestroySoundOnce() {
        if (destructionSoundPlayed || this.level() == null || this.level().isClientSide()) {
            return;
        }

        destructionSoundPlayed = true;
        this.level().playSound(
                null,
                this.getX(),
                this.getY(),
                this.getZ(),
                vsieSounds.BULLET_EXPLODE1.get(),
                SoundSource.HOSTILE,
                0.85F,
                1.0F
        );
    }

    // Keep the entity's authoritative rotation aligned with its velocity for hitbox debug and attached FX.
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

    // Function: subclasses own bullet speed; the base class only enforces constant velocity along current direction.
    public abstract double getSpeed();

    public int getRenderColor() {
        return 0xC080C080;
    }

    public float getRenderLength() {
        return 4.0F;
    }

    public float getRenderWidth() {
        return 1.0F;
    }

    public int getRenderStartTick() {
        return 10;
    }

    private Vec3 applyConstantSpeed() {
        Vec3 movement = this.getDeltaMovement();
        if (this.level() != null && this.level().isClientSide() && !clientMotionFilterReady) {
            Vec3 launchDirection = getSyncedLaunchDirection();
            if (launchDirection.lengthSqr() > 1.0E-10D) {
                movement = launchDirection.normalize().scale(getSpeed());
            }
        }
        if (movement.lengthSqr() < 1.0E-6D) {
            return movement;
        }

        Vec3 constantMovement = movement.normalize().scale(getSpeed());
        localVelocityUpdate = true;
        try {
            this.setDeltaMovement(constantMovement);
        } finally {
            localVelocityUpdate = false;
        }
        return constantMovement;
    }

    public abstract int startemitticks();
    public abstract int stopemitticks();
    protected void startLifecycleFx(FX fx) {
        var effect = new ProjectileEffectExecutor(fx, this.level(), this, EntityEffectExecutor.AutoRotate.XROT);
        // Function: lifecycle bullet FX must stay attached to the entity instead of being force-killed on start.
        effect.setForcedDeath(false);
        effect.start();
    }

    @Override
    protected void onHitBlock(BlockHitResult pResult) {
        super.onHitBlock(pResult);
        BlockState state = (level().getBlockState(pResult.getBlockPos()));
        if(state.isCollisionShapeFullBlock(level(), pResult.getBlockPos())) {
            this.discard();
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult pResult) {
        Entity target = pResult.getEntity();
        CombatDamage.bullet(this).hit(target,level().damageSources().onFire(),15);
        this.discard();
    }


    // Allow subclasses to override FX data while keeping a particle-bullet fallback.
    public void setDataBase(BulletData dataBase) {
        this.dataBase = dataBase == null ? BulletData.createParticleBulletDefault() : dataBase;
        this.lifecycleFxStarted = false;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("BreaksBlocks", this.breaksBlocks);
        tag.putDouble("WeaponStrength", weaponStrength);
        tag.putInt("LifeTime", this.lifeTime);
        Vec3 launchDirection = getSyncedLaunchDirection();
        tag.putDouble("LaunchDirX", launchDirection.x);
        tag.putDouble("LaunchDirY", launchDirection.y);
        tag.putDouble("LaunchDirZ", launchDirection.z);
        if (launchSubLevelId != null) {
            tag.putUUID("LaunchSubLevelId", launchSubLevelId);
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("BreaksBlocks")) {
            this.breaksBlocks = tag.getBoolean("BreaksBlocks");
        }
        if (tag.contains("WeaponStrength")) setWeaponStrength(tag.getDouble("WeaponStrength"));
        if (tag.contains("LifeTime")) {
            this.lifeTime = tag.getInt("LifeTime");
        }
        if (tag.contains("LaunchDirX") && tag.contains("LaunchDirY") && tag.contains("LaunchDirZ")) {
            setPreciseLaunchDirection(new Vec3(
                    tag.getDouble("LaunchDirX"),
                    tag.getDouble("LaunchDirY"),
                    tag.getDouble("LaunchDirZ")
            ));
        }
        launchSubLevelId = tag.hasUUID("LaunchSubLevelId") ? tag.getUUID("LaunchSubLevelId") : null;
    }
}
