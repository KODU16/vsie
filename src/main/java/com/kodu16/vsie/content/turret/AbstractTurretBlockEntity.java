package com.kodu16.vsie.content.turret;

import com.kodu16.vsie.config.CombatDamage;

import com.kodu16.vsie.content.cooldown.FireCooldown;
import com.kodu16.vsie.content.misc.enemy_core.EnemyCoreBlockEntity;
import com.kodu16.vsie.content.controlseat.AbstractControlSeatBlockEntity;
import com.kodu16.vsie.foundation.LoadedChunkRaycast;
import com.kodu16.vsie.foundation.RelativeBlockPosNbt;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.foundation.Vec;
import com.mojang.logging.LogUtils;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animatable.instance.SingletonAnimatableInstanceCache;
import software.bernie.geckolib.constant.dataticket.SerializableDataTicket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.level.Level;
import com.kodu16.vsie.registries.vsieSounds;
import software.bernie.geckolib.util.RenderUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;
import com.kodu16.vsie.content.controlseat.LinkedPeripheralPower;

import org.slf4j.Logger;

public abstract class AbstractTurretBlockEntity extends SmartBlockEntity implements GeoBlockEntity, MenuProvider, IItemHandlerModifiable {
    Logger LOGGER = LogUtils.getLogger();
    private static final String AMMO_INVENTORY_TAG = "AmmoInventory";
    private static final String LINKED_CONTROL_SEAT_POS_TAG = "LinkedControlSeatPos";
    private static final String ENERGY_TAG = "Energy";
    protected static final int DEFAULT_CONTROL_SEAT_ENERGY_COST_PER_TICK = 5;
    protected static final int DEFAULT_STANDALONE_ENERGY_CAPACITY = 100000;

    public static SerializableDataTicket<Boolean> TURRET_HAS_TARGET;

    public boolean hasInitialized = false;
    // Use BlockEntity.level: setLevel maintains it on both sides; a server-only shadow freezes client aiming.
    public BlockPos pos = this.getBlockPos();
    public BlockState state = this.getBlockState();
    public boolean onShip = false;

    public Vec3 targetPos = new Vec3(0,0,0);
    public double targetDistance;

    public double getTargetDistance() {
        return targetDistance;
    }

    public float getLaserLayerRadius() {
        // Function: medium laser is the default TurretLaserLayer scale used by the shared renderer.
        return 0.25F;
    }

    public String getLaserLayerBoneName() {
        return "cannon1";
    }

    public double getLaserLayerYOffset() {
        // Function: legacy laser turrets render their beam from the aimed turret origin unless subclasses opt into pure bone-space emission.
        return getYAxisOffset();
    }

    public boolean usesSquareLaserLayerBeam() {
        return false;
    }

    public boolean transformsLaserLayerFromBone() {
        return false;
    }

    public boolean flipsLaserLayerDirection() {
        return true;
    }

    public int getLaserLayerLengthSegments() {
        return 12;
    }

    public float getLaserLayerRed(float t) {
        return Mth.lerp(t, 0.7F, 0.3F);
    }

    public float getLaserLayerGreen(float t) {
        return 0.4F;
    }

    public float getLaserLayerBlue(float t) {
        return 0.9F;
    }

    public float getLaserLayerAlpha(float t) {
        return 0.5F;
    }

    public @Nullable LivingEntity targetentity;
    private @Nullable SubLevel selectedtargetShip;
    public List<Vector3d> targetPreVelocity = new ArrayList<Vector3d>();

    public int aimtype = 0;

    public static SerializableDataTicket<Float> XROT;
    public static SerializableDataTicket<Float> YROT;
    public final AnimatableInstanceCache cache = new SingletonAnimatableInstanceCache(this);


    public static Vector3d pivotPoint = new Vector3d();

    public int idleTicks = 0;
    protected double fireCooldownValue = -1.0D;
    // Function: every ordinary turret gets a shared 9-slot ammo buffer; energy turrets reject all inserts.
    private final ItemStackHandler ammoInventory = new ItemStackHandler(9) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return acceptsAmmoStack(stack);
        }
    };
    private final EnergyStorage energyStorage = new TurretEnergyStorage();
    public int muzzleFlashTicks = 0;

    private Vector3d FirePoint = null;
    private BlockPos lastShipShotHitBlockPos = BlockPos.ZERO;
    private boolean shipShotBlockedBySelfShip = false;

    public Vector3d getFirePoint() {
        return FirePoint;
    }

    public BlockPos getLastShipShotHitBlockPos() {
        return lastShipShotHitBlockPos;
    }

    protected boolean isShipShotBlockedBySelfShip() {
        return shipShotBlockedBySelfShip;
    }

    private static final double SEARCH_RADIUS = 128.0;

    public Vec3 currentworldpos = new Vec3(this.getBlockPos().getX(), this.getBlockPos().getY(), this.getBlockPos().getZ());
    protected TurretData turretData;
    private BlockPos linkedControlSeatPos = BlockPos.ZERO;
    private boolean enemyControlledLastTick;
    private boolean enemyShotClear;
    // Optional blueprint-authored stop angles. Player settings do not control NPC mounts.
    private float enemyMinPitch = -90;
    private float enemyMaxPitch = 90;

    public Vector3d worldXDirection = new Vector3d(0,0,0);
    public Vector3d worldYDirection = new Vector3d(0,0,0);
    public Vector3d worldZDirection = new Vector3d(0,0,0);

    protected AbstractTurretBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        this.turretData = new TurretData();
    }

    public TurretData getData() {
        if (turretData == null) { turretData = new TurretData(); }
        return turretData;
    }

    public BlockPos getLinkedControlSeatPos() {
        return linkedControlSeatPos;
    }

    private @Nullable EnemyCoreBlockEntity linkedEnemyCore() {
        if (!(level instanceof ServerLevel server) || !server.isLoaded(linkedControlSeatPos)
                || !(server.getBlockEntity(linkedControlSeatPos) instanceof EnemyCoreBlockEntity core)
                || core.isRemoved()
                || !core.hasLinkedPeripheral(Vec3.atLowerCornerOf(getBlockPos()),
                        AbstractControlSeatBlockEntity.TURRET_PERIPHERAL_TYPE)) return null;
        SubLevel ship = ServerShipUtils.getSubLevelAtBlockPos(server, getBlockPos());
        return ship != null && ship == ServerShipUtils.getSubLevelAtBlockPos(server, linkedControlSeatPos)
                ? core : null;
    }

    /** Server-side ownership gate shared by the tick and all settings packets. */
    public boolean isEnemyControlled() {
        return linkedEnemyCore() != null;
    }

    protected boolean permitsPendingEnemyShot(boolean enemyVolley) {
        return enemyVolley ? isEnemyControlled() && enemyShotClear : !isEnemyControlled();
    }

    public void setLinkedControlSeatPos(BlockPos linkedControlSeatPos) {
        this.linkedControlSeatPos = linkedControlSeatPos == null ? BlockPos.ZERO : linkedControlSeatPos.immutable();
        refreshPowerSource();
        setChanged();
        if (level != null && !level.isClientSide) sendData();
    }

    /** Linked consumers discard local FE; disconnecting restores the same empty buffer. */
    public void refreshPowerSource() {
        if (level != null && !level.isClientSide && peripheralPowerMode() != LinkedPeripheralPower.Mode.STANDALONE
                && ((TurretEnergyStorage) energyStorage).discardStoredEnergy()) {
            setChanged();
            sendData();
        }
    }

    private LinkedPeripheralPower.Mode peripheralPowerMode() {
        return LinkedPeripheralPower.mode(this, linkedControlSeatPos, 3);
    }

    /** Forward link lists cannot override a turret's reciprocal owner after copying, moving or unlinking. */
    public boolean isControlledBySeat(BlockPos seatPos) {
        return seatPos != null && seatPos.equals(linkedControlSeatPos)
                && peripheralPowerMode() != LinkedPeripheralPower.Mode.STANDALONE;
    }
    public LinkedPeripheralPower.Mode getControlSeatPowerMode() { return peripheralPowerMode(); }

    /** Free turrets never become power-starved, including when their linked seat is empty. */
    public boolean hasControlSeatPower() {
        return getControlSeatEnergyCostPerTick() <= 0 || peripheralPowerMode() != LinkedPeripheralPower.Mode.UNPOWERED;
    }

    /** Entity targeting is autonomous; manual heavy controls retain their existing seat routing. */
    public boolean acceptsControlSeatTargeting() { return aimtype != 1; }

    public void modifyTargetType(int type) {
        Level level = getLevel();
        if (level == null || level.isClientSide) { return; }

        TurretData data = getData();

        if(type==4){
            this.aimtype = 2;
            data.flip(data.TARGET_SHIP);
            if ( data.isTargetsShip() ) { data.reset(( data.TARGET_HOSTILE | data.TARGET_PASSIVE | data.TARGET_PLAYER )); }
        }
        else{
            this.aimtype = 1;
            if(type==1){ data.flip(data.TARGET_HOSTILE); }
            if(type==2){ data.flip(data.TARGET_PASSIVE); }
            if(type==3){ data.flip(data.TARGET_PLAYER); }
        }
        if (data.getTargetStatus()==data.TARGET_MANUAL) { this.aimtype = 0; }

        else if ((data.getTargetStatus()&(~data.TARGET_SHIP))!=0) { data.reset(data.TARGET_SHIP); }
    }

    public void modifydefaultspin(int spinx, int spiny) {
        this.defaultspinx = spinx;
        this.defaultspiny = spiny;
    }

    public void setAimLimits(int minX, int maxX, int minY, int maxY) {
        getData().setAimLimits(minX, maxX, minY, maxY);
    }

    public boolean supportsBlockDestructionToggle() {
        return true;
    }

    public boolean breaksBlocksEnabled() {
        return isEnemyControlled() || getData().isBreaksBlocks();
    }

    public void setBreaksBlocksEnabled(boolean enabled) {
        getData().setBreaksBlocks(enabled);
    }

    public void toggleBreaksBlocksEnabled() {
        setBreaksBlocksEnabled(!breaksBlocksEnabled());
    }

    // Plot block damage is local. Explosion damage is measured from the corresponding world point.
    protected void impactArmor(Level world, BlockPos pos, CombatDamage profile, int radius, float power) {
        var ship = ServerShipUtils.getSubLevelAtBlockPos(world,pos);
        Vec3 point = ship == null ? Vec3.atCenterOf(pos) : ServerShipUtils.getBlockCenterWorld(ship,pos);
        if (breaksBlocksEnabled()) profile.area(world,pos,radius,p -> breakTurretTargetBlockAsMined(world,p));
        profile.blast(world,null,point,power);
    }

    protected boolean breakTurretTargetBlockAsMined(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return false;
        }
        // Cache hits at a chunk boundary must never load adjacent chunks for splash damage.
        if (!serverLevel.isLoaded(pos)) return false;
        BlockState state = serverLevel.getBlockState(pos);
        if (state.isAir() || state.getDestroySpeed(serverLevel, pos) < 0.0F) {
            return false;
        }
        // Function: turret terrain damage should look like a mined block break and never spawn item drops.
        serverLevel.levelEvent(2001, pos, Block.getId(state));
        boolean destroyed = serverLevel.destroyBlock(pos, false);
        if (destroyed) {
            maybeTriggerTurretBlockBreakTnt(serverLevel, pos);
        }
        return destroyed;
    }

    protected float getBlockBreakTntChance() {
        return 0.0F;
    }

    protected float getBlockBreakTntPower() {
        return 4.0F;
    }

    protected void maybeTriggerTurretBlockBreakTnt(ServerLevel level, BlockPos pos) {
        float chance = Mth.clamp(getBlockBreakTntChance(), 0.0F, 1.0F);
        if (chance <= 0.0F || level.random.nextFloat() >= chance) {
            return;
        }
        // Function: turret classes can opt into a TNT-like follow-up blast after a successful block break.
        level.explode(
                null,
                pos.getX() + 0.5D,
                pos.getY() + 0.5D,
                pos.getZ() + 0.5D,
                getBlockBreakTntPower(),
                false,
                Level.ExplosionInteraction.TNT
        );
    }

    public void tick() {
        Level level = this.getLevel();
        if (level == null || level.isClientSide()) { return; }
        if (tickEnemyTurret()) return;

        refreshPowerSource();
        if (!hasInitialized){
            BlockPos pos = this.getBlockPos();
            BlockState state = this.getBlockState();
            Initialize.initialize(level,pos,state,pivotPoint);

            hasInitialized = true;
            return;
        }

        // Sable can relocate an existing block entity; constructor-cached coordinates no longer identify its ship.
        SubLevel subLevel = ServerShipUtils.getSubLevelAtBlockPos(level,getBlockPos());
        onShip = subLevel != null;
        if (subLevel != null) {
            Vector3d pivotoffsetworld = subLevel.logicalPose().transformNormal(this.turretData.getBasePivotOffset().normalize().mul(this.turretData.getBasePivotOffset().length())
            );
            this.turretData.setWorldPivotOffset(pivotoffsetworld);
        }

        if (muzzleFlashTicks > 0) {
            muzzleFlashTicks = muzzleFlashTicks - 1;
        }
        // Function: ordinary turrets must keep aiming and returning to defaults even when mounted in the normal level.
        currentworldpos = getTurretAimOriginWorld();
        // A linked, unpowered turret must not reacquire the target its seat just cleared every tick.
        if (!hasControlSeatPower()) {
            traceTargetDecision("power",linkedControlSeatPos,"linked_seat_unpowered",currentworldpos);
            clearControlSeatTargeting(); tickFireCooldown(false); returnToDefaultRotation();
            setAnimData(XROT,xRot0); setAnimData(YROT,yRot0); markUpdated();
            return;
        }
        acquireTargetByAimType();
        tryInvalidateTarget();
        tickFireCooldown(hasValidTarget());

        if (hasValidTarget()) {
            appendTargetVelocitySample();
            updateCurrentTargetPos();

            targetPos = getShootLocation(targetPos, targetPreVelocity, level, currentworldpos);
            updateTargetRot();
            this.xRot0 = closestReachableX(xRot0, getEffectiveMaxSpinSpeed(), targetxrot);
            this.yRot0 = closestReachableY(yRot0, getEffectiveMaxSpinSpeed(), targetyrot);
            if (xOK && yOK) {
                fireWhenLocked();
            }
        } else {
            returnToDefaultRotation();
        }
        //LogUtils.getLogger().warn("targetx:"+targetxrot+"y:"+targetyrot+"currentx:"+xRot0+"y:"+yRot0+"OK?"+xOK+yOK);
        this.setAnimData(XROT, xRot0);
        this.setAnimData(YROT, yRot0);
        this.markUpdated();
    }

    /** Enemy mode owns targeting and cadence without changing the saved player settings. */
    protected final boolean tickEnemyTurret() {
        EnemyCoreBlockEntity core = linkedEnemyCore();
        enemyShotClear = false;
        if (core == null) {
            if (enemyControlledLastTick) {
                clearControlSeatTargeting();
                targetentity = null;
                targetPreVelocity.clear();
            }
            enemyControlledLastTick = false;
            return false;
        }
        enemyControlledLastTick = true;
        if (!hasInitialized) {
            Initialize.initialize(level, getBlockPos(), getBlockState(), pivotPoint);
            hasInitialized = true;
        }
        ServerLevel server = (ServerLevel) level;
        ServerSubLevel ship = (ServerSubLevel) ServerShipUtils.getSubLevelAtBlockPos(server, getBlockPos());
        onShip = true;
        currentworldpos = getTurretAimOriginWorld();
        if (muzzleFlashTicks > 0) muzzleFlashTicks--;
        var target = core.getVisibleTurretTarget(server, ship);
        targetentity = target == null ? null : target.player();
        selectedtargetShip = target == null ? null : target.ship();
        tickFireCooldown(target != null);
        setAnimData(TURRET_HAS_TARGET, target != null);
        if (target != null) {
            targetPos = target.point();
            double[] aim = computeTargetAimAngles(targetPos);
            if (aim != null) {
                float requestedPitch = (float) Math.toDegrees(aim[0]);
                boolean withinPitch = requestedPitch >= enemyMinPitch && requestedPitch <= enemyMaxPitch;
                targetxrot = (float) Math.toRadians(Mth.clamp(requestedPitch, enemyMinPitch, enemyMaxPitch));
                targetyrot = (float) aim[1];
                xRot0 = closestReachableX(xRot0, getEffectiveMaxSpinSpeed(), targetxrot);
                yRot0 = closestReachableY(yRot0, getEffectiveMaxSpinSpeed(), targetyrot);
                if (xOK && yOK && withinPitch) {
                    Vec3 from = getTargetVisibilityOriginWorld(targetPos);
                    // Keep the firing line clear independently of the core's sensor line.
                    from = from.add(targetPos.subtract(from).normalize().scale(.75D));
                    var hit = traceEnemyShot(from);
                    enemyShotClear = isClearEnemyHit(hit);
                    if (enemyShotClear && isFireCooldownReady() && canShootCurrentTarget()) {
                        lastShipShotHitBlockPos = selectedtargetShip == null ? BlockPos.ZERO : hit.getBlockPos();
                        targetDistance = currentworldpos.distanceTo(targetPos);
                        playTurretFireSound();
                        fireEnemyTarget(selectedtargetShip != null);
                        consumeFireCooldown();
                        muzzleFlashTicks = 10;
                    }
                }
            }
        } else {
            targetPos = Vec3.ZERO;
            returnToDefaultRotation();
        }
        if (!enemyShotClear) targetDistance = 0;
        setAnimData(XROT, xRot0);
        setAnimData(YROT, yRot0);
        markUpdated();
        return true;
    }

    protected void fireEnemyTarget(boolean shipTarget) {
        if (shipTarget) shootship();
        else shootentity();
    }

    // Keep projectile and visual targeting policies intact.
    private BlockHitResult traceTurretRay(Level world, Vec3 from, Vec3 to, ClipContext.Block mode,
            ClipContext.Fluid fluids, CollisionContext collision, java.util.function.Consumer<ClipContext> configure) {
        if (isEnergyTurret() && mode == ClipContext.Block.COLLIDER)
            return LoadedChunkRaycast.clipBeam(world,from,to,mode,fluids,collision,configure);
        return LoadedChunkRaycast.clipIgnoringUnloadedChunks(world,from,to,mode,fluids,collision,configure);
    }

    private BlockHitResult traceEnemyShot(Vec3 from) {
        return traceTurretRay(level, from, targetPos,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty(), context -> {});
    }

    private boolean isClearEnemyHit(BlockHitResult hit) {
        return selectedtargetShip == null ? hit.getType() == HitResult.Type.MISS
                : hit.getType() == HitResult.Type.BLOCK && isBlockOnShip(selectedtargetShip, hit.getBlockPos());
    }

    /** Recheck each real muzzle of a queued enemy volley, including the launch ship's armor. */
    protected boolean hasClearEnemyMuzzle(Vec3 from) {
        return enemyShotClear && isClearEnemyHit(traceEnemyShot(from));
    }

    private void acquireTargetByAimType() {
        if (aimtype == 1) {
            tryFindTargetEntity();
        } else if (aimtype == 2) {
            tryFindtargetShip();
        }
    }

    private boolean hasValidTarget() {
        return (aimtype == 1 && isValidTargetEntity(targetentity))
                || (aimtype == 2 && isValidTargetShip(selectedtargetShip));
    }

    private void appendTargetVelocitySample() {
        if (targetPreVelocity.size() >= 5) {
            targetPreVelocity.remove(0);
        }
        if (aimtype == 1 && isValidTargetEntity(targetentity)) {
            targetPreVelocity.add(getEntityTargetVelocityPerTick(targetentity));
        } else if (aimtype == 2 && isValidTargetShip(selectedtargetShip)) {
            targetPreVelocity.add(getShipTargetVelocityPerTick(selectedtargetShip));
        }
    }

    protected Vector3d getShipTargetVelocityPerTick(SubLevel targetShip) {
        // Sable exposes global blocks/second; entity movement and projectile speeds use blocks/tick.
        return RigidBodyHandle.of((ServerSubLevel) targetShip).getLinearVelocity(new Vector3d()).mul(1.0D / 20.0D);
    }

    protected Vector3d getEntityTargetVelocityPerTick(LivingEntity target) {
        // Custom finite-speed turrets may filter grounded gravity and promote sublevel velocity to world space.
        Vec3 velocity = target.getDeltaMovement();
        return new Vector3d(velocity.x, velocity.y, velocity.z);
    }

    protected Vec3 getEntityAimPoint(LivingEntity target) {
        // Lasers aim at the collision-box center, including targets stored in a Sable sublevel.
        if (!isEnergyTurret()) return target.position();
        Vec3 point = target.getBoundingBox().getCenter();
        Level level = getLevel();
        SubLevel ship = level == null ? null : ServerShipUtils.getSubLevelAtBlockPos(level, target.blockPosition());
        return ship == null ? point : ship.logicalPose().transformPosition(point);
    }

    private void updateCurrentTargetPos() {
        if (aimtype == 1 && isValidTargetEntity(targetentity)) {
            targetPos = getEntityAimPoint(targetentity);
            return;
        }
        if (aimtype == 2 && isValidTargetShip(selectedtargetShip)) {
            targetPos = getShipAimPoint(selectedtargetShip);
        }
    }

    private void fireWhenLocked() {
        //LogUtils.getLogger().warn("shooting");
        if (!isFireCooldownReady()) {
            return;
        }
        if (!canShootCurrentTarget()) {
            return;
        }
        if (!consumeAmmoForShot()) {
            return;
        }
        playTurretFireSound();
        if (aimtype == 1) {
            targetDistance = Vec.Distance(currentworldpos, targetPos);
            shootentity();
            consumeStandaloneEnergyForShot();
            consumeFireCooldown();
            muzzleFlashTicks = 10;
        } else if (aimtype == 2) {
            targetDistance = Vec.Distance(currentworldpos, targetPos);
            recordShipShotHitBlockPos();
            if (isShipShotBlockedBySelfShip()) {
                return;
            }
            shootship();
            consumeStandaloneEnergyForShot();
            consumeFireCooldown();
            muzzleFlashTicks = 10;
        }
    }



    // Predict using the latest velocity rather than lagging behind changes with a moving average.
    public Vec3 getShootLocation(Vec3 vec, List<Vector3d> preV, Level lv, Vec3 pos) {
        if (isEnergyTurret() || preV.isEmpty() || getProjectileSpeedBlocksPerTick() <= 0) {
            return vec;
        }
        Vector3d predicted = TurretAimPrediction.predict(new Vector3d(pos.x, pos.y, pos.z),
                new Vector3d(vec.x, vec.y, vec.z), preV.get(preV.size() - 1),
                getProjectileSpeedBlocksPerTick(), getProjectileLaunchOffsetBlocks());
        return new Vec3(predicted.x, predicted.y, predicted.z);
    }

    protected double getProjectileSpeedBlocksPerTick() {
        // Instant-hit and laser turrets opt out unless they provide a finite projectile speed.
        return 0;
    }

    protected double getProjectileLaunchOffsetBlocks() {
        // Subclasses account for shells spawned slightly ahead of or behind the physical muzzle.
        return getcannonlength();
    }

    public abstract String getturrettype();

    public boolean isEnergyTurret() {
        return true;
    }

    public @Nullable Item getAmmoItem() {
        return null;
    }

    public abstract double getYAxisOffset();

    public abstract double getcannonlength();

    protected Vec3 getTurretLocalUpDirection() {
        Direction facing = this.getBlockState().getValue(AbstractTurretBlock.FACING);
        // Function: Yoffset is authored in turret-local space, so map it onto the mounted block's local up axis first.
        return Vec3.atLowerCornerOf(facing.getOpposite().getNormal());
    }

    protected Vec3 getTurretAimOriginWorld() {
        Vec3 localOrigin = Vec3.atCenterOf(this.getBlockPos()).add(getTurretLocalUpDirection().scale(getYAxisOffset()));
        Level level = this.getLevel();
        if (level == null) {
            return localOrigin;
        }

        SubLevel subLevel = ServerShipUtils.getSubLevelAtBlockPos(level, this.getBlockPos());
        // Function: compute the server-side aim origin in turret-local coordinates before any sublevel rotation is applied.
        return subLevel == null ? localOrigin : subLevel.logicalPose().transformPosition(localOrigin);
    }

    public Vec3 getHudAimOriginWorld() {
        // Function: HUD marker projection uses the same raised aim origin as real turret firing.
        return getTurretAimOriginWorld();
    }

    protected @Nullable Vec3 getCannonMuzzleWorld(Vec3 target) {
        Vec3 origin = getTurretAimOriginWorld();
        Vec3 direction = getCurrentBarrelDirectionWorld();
        if (direction == null) {
            direction = target.subtract(origin);
        }
        if (direction.lengthSqr() < 1.0E-6D) {
            return null;
        }

        // Function: project cannon length from the raised origin along the current barrel axis.
        return origin.add(direction.normalize().scale(getcannonlength()));
    }

    protected @Nullable Vec3 getCurrentBarrelDirectionWorld() {
        if (this.getLevel() == null) {
            return null;
        }
        return getBarrelDirectionWorldForAngles(xRot0, yRot0);
    }

    public @Nullable Vec3 getRenderedBarrelDirectionWorld() {
        if (this.getLevel() == null) {
            return null;
        }
        // Function: HUD markers follow the same smoothed client-side angles the player is actually seeing.
        return getBarrelDirectionWorldForAngles(prevxrot, prevyrot);
    }

    protected @Nullable Vec3 getBarrelDirectionWorldForAngles(float pitch, float yaw) {
        updateWorldControlAxes();

        double worldYaw = -yaw;
        double worldPitch = pitch;
        double horizontal = Math.cos(worldPitch);
        double localX = Math.sin(worldYaw) * horizontal;
        double localY = Math.sin(worldPitch);
        double localZ = Math.cos(worldYaw) * horizontal;

        // Function: rebuild the muzzle axis from the same basis used by server-side aiming.
        Vec3 direction = new Vec3(worldZDirection.x, worldZDirection.y, worldZDirection.z).scale(localX)
                .add(new Vec3(worldYDirection.x, worldYDirection.y, worldYDirection.z).scale(localY))
                .add(new Vec3(worldXDirection.x, worldXDirection.y, worldXDirection.z).scale(localZ));
        return direction.lengthSqr() < 1.0E-6D ? null : direction.normalize();
    }

    public abstract float getMaxSpinSpeed();

    public abstract int getCoolDown();

    public FireCooldown getFireCooldown() {
        int interval=getCoolDown();
        var automatic=com.kodu16.vsie.content.controlseat.automatic.AutomaticControlSeatBlockEntity.owner(
                this,linkedControlSeatPos,3);
        if (automatic != null && !isEnergyTurret()) interval=automatic.scaledWeaponInterval(interval);
        return FireCooldown.cool1(interval);
    }

    /** Applies autonomous-seat strength to powered turret traverse while leaving manual turrets untouched. */
    public float getEffectiveMaxSpinSpeed() {
        float speed=getMaxSpinSpeed();
        if (!isEnergyTurret()) return speed;
        var automatic=com.kodu16.vsie.content.controlseat.automatic.AutomaticControlSeatBlockEntity.owner(
                this,linkedControlSeatPos,3);
        return automatic == null ? speed : speed*(float)automatic.weaponStrength();
    }

    public int getenergypertick() {
        // Function: linked turrets consume a baseline control-seat FE upkeep even before subclasses tune it.
        return DEFAULT_CONTROL_SEAT_ENERGY_COST_PER_TICK;
    }

    public int getControlSeatEnergyCostPerTick() {
        return getenergypertick();
    }

    public abstract void shootentity();

    public abstract void shootship();

    protected boolean canShootCurrentTarget() {
        return isEnemyControlled() || hasAmmoReady() && hasStandaloneEnergyForShot();
    }

    // Expand old nine-slot saves without discarding existing stacks.
    protected void expandMiningStorage() {
        if (ammoInventory.getSlots() >= 27) return;
        ItemStack[] old = new ItemStack[ammoInventory.getSlots()];
        for (int i = 0; i < old.length; i++) old[i] = ammoInventory.getStackInSlot(i);
        ammoInventory.setSize(27);
        for (int i = 0; i < old.length; i++) ammoInventory.setStackInSlot(i, old[i]);
    }

    public boolean hasAmmoInventorySlots() {
        return !isEnergyTurret() && getAmmoItem() != null;
    }

    protected boolean hasAmmoReady() {
        if (!hasAmmoInventorySlots()) {
            return true;
        }
        for (int slot = 0; slot < ammoInventory.getSlots(); slot++) {
            if (!ammoInventory.extractItem(slot, 1, true).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    protected boolean consumeAmmoForShot() {
        if (!hasAmmoInventorySlots()) {
            return true;
        }
        for (int slot = 0; slot < ammoInventory.getSlots(); slot++) {
            ItemStack extracted = ammoInventory.extractItem(slot, 1, false);
            if (!extracted.isEmpty()) {
                setChanged();
                return true;
            }
        }
        return false;
    }

    protected boolean acceptsAmmoStack(ItemStack stack) {
        Item ammoItem = getAmmoItem();
        return ammoItem != null && hasAmmoInventorySlots() && stack.is(ammoItem);
    }

    public void dropStoredAmmo(Level level, BlockPos pos) {
        if (!hasAmmoInventorySlots()) {
            return;
        }
        // Function: preserve buffered ammo when a non-energy turret is broken.
        for (int slot = 0; slot < ammoInventory.getSlots(); slot++) {
            ItemStack stack = ammoInventory.getStackInSlot(slot);
            if (!stack.isEmpty()) {
                net.minecraft.world.level.block.Block.popResource(level, pos, stack.copy());
                ammoInventory.setStackInSlot(slot, ItemStack.EMPTY);
            }
        }
    }

    protected void playTurretFireSound() {
        SoundEvent soundEvent = getTurretFireSoundEvent();
        if (soundEvent == null || level == null || currentworldpos == null) {
            return;
        }

        // Function: turret fire sounds use the resolved world-space aim origin so sublevel turrets sound anchored in place.
        level.playSound(
                null,
                currentworldpos.x,
                currentworldpos.y,
                currentworldpos.z,
                soundEvent,
                SoundSource.BLOCKS,
                1.0F,
                1.0F
        );
    }

    protected @Nullable SoundEvent getTurretFireSoundEvent() {
        return switch (getturrettype()) {
            case "particle" -> vsieSounds.PARTICLE_TURRET_FIRE.get();
            default -> null;
        };
    }

    public IItemHandlerModifiable getItemHandler() {
        return this;
    }

    public IEnergyStorage getEnergyCapability() {
        return energyStorage;
    }

    public EnergyStorage getEnergyStorage() {
        return energyStorage;
    }

    public int getStandaloneEnergyCostPerShot() {
        // Function: off-ship turrets pay the FE per shot they would draw through a control seat; zero upkeep fires for free.
        return getenergypertick() * Math.max(1, getCoolDown());
    }

    public boolean hasStandaloneEnergyForShot() {
        // Zero-cost turrets require neither a powered seat nor a local energy buffer.
        if (getControlSeatEnergyCostPerTick() <= 0) return true;
        LinkedPeripheralPower.Mode mode = peripheralPowerMode();
        if (mode != LinkedPeripheralPower.Mode.STANDALONE) return mode == LinkedPeripheralPower.Mode.POWERED;
        return !isEnergyTurret() || energyStorage.getEnergyStored() >= getStandaloneEnergyCostPerShot();
    }

    protected void consumeStandaloneEnergyForShot() {
        if (peripheralPowerMode() != LinkedPeripheralPower.Mode.STANDALONE || !isEnergyTurret()) {
            return;
        }
        energyStorage.extractEnergy(getStandaloneEnergyCostPerShot(), false);
        setChanged();
    }

    protected void tickFireCooldown(boolean fireRequested) {
        FireCooldown cooldown = getFireCooldown();
        if (idleTicks > 0) {
            idleTicks--;
        }
        ensureFireCooldownValue(cooldown);
        if (cooldown.usesValue() && !fireRequested) {
            fireCooldownValue = Math.min(cooldown.maxValue(), fireCooldownValue + cooldown.recoveryPerTick());
        }
    }

    protected boolean isFireCooldownReady() {
        FireCooldown cooldown = getFireCooldown();
        ensureFireCooldownValue(cooldown);
        return idleTicks <= 0 && (!cooldown.usesValue() || fireCooldownValue > 0);
    }

    public boolean isHudFireReady() {
        // Function: HUD warning state only covers heat/cooldown and ammo availability, not target or trigger state.
        return isFireCooldownReady() && hasAmmoReady() && hasStandaloneEnergyForShot();
    }

    protected void consumeFireCooldown() {
        FireCooldown cooldown = getFireCooldown();
        ensureFireCooldownValue(cooldown);
        idleTicks = cooldown.intervalTicks();
        if (cooldown.usesValue()) {
            fireCooldownValue = Math.max(0, fireCooldownValue - 1);
        }
    }

    public int getCooldownHudValue() {
        FireCooldown cooldown = getFireCooldown();
        ensureFireCooldownValue(cooldown);
        return cooldown.usesValue() ? Mth.floor(fireCooldownValue) : Math.max(0, idleTicks);
    }

    public int getCooldownHudMax() {
        FireCooldown cooldown = getFireCooldown();
        return cooldown.usesValue() ? cooldown.maxValue() : cooldown.intervalTicks();
    }

    public boolean isCooldownHudRemaining() {
        return !getFireCooldown().usesValue();
    }

    private void ensureFireCooldownValue(FireCooldown cooldown) {
        if (!cooldown.usesValue()) {
            return;
        }
        if (fireCooldownValue < 0) {
            fireCooldownValue = cooldown.maxValue();
        } else if (fireCooldownValue > cooldown.maxValue()) {
            fireCooldownValue = cooldown.maxValue();
        }
    }

    protected Vector3d getTurretPivotInGeoPixels() {
        return new Vector3d(0.0, 0.0, 0.0);
    }

    protected Vector3d getCannonPivotInGeoPixels() {
        return new Vector3d(0.0, 0.0, 0.0);
    }


    public void updateenemy(ArrayList<SubLevel> enemyshipsData) {
        this.getData().enemyShipsData = enemyshipsData;
    }

    /** Returns false for stale one-way links, so an unrelated seat cannot erase an autonomous turret's target. */
    public boolean clearControlSeatTargetingFromSeat(BlockPos sourceSeat) {
        if (!isControlledBySeat(sourceSeat) || hasControlSeatPower() || !acceptsControlSeatTargeting()) {
            traceTargetDecision("control_seat",sourceSeat,"clear_ignored_non_owner",currentworldpos);
            return false;
        }
        traceTargetDecision("control_seat",sourceSeat,"clear_owner_seat_unpowered",currentworldpos);
        clearControlSeatTargeting();
        return true;
    }

    public void clearControlSeatTargeting() {
        // The owning turret clears tracking on power loss before its next search.
        setAnimData(TURRET_HAS_TARGET, false);
        this.getData().enemyShipsData = new ArrayList<>();
        this.targetentity = null;
        this.selectedtargetShip = null;
        this.targetPreVelocity.clear();
        this.targetPos = Vec3.ZERO;
        this.targetDistance = 0.0D;
    }

    protected boolean shouldApplyAutoAimLimits() {
        // Function: base turrets always gate automatic target acquisition through the configured aim windows.
        return true;
    }

    protected void updateWorldControlAxes() {
        Direction facing = this.getBlockState().getValue(AbstractTurretBlock.FACING);
        Vec3 localUp = Vec3.atLowerCornerOf(facing.getOpposite().getNormal());
        Vec3 localForward = switch (facing) {
            case NORTH -> new Vec3(0, 1, 0);
            case SOUTH -> new Vec3(0, -1, 0);
            case WEST, EAST, UP, DOWN -> new Vec3(0, 0, -1);
        };
        Vec3 localRight = switch (facing) {
            case NORTH, DOWN, SOUTH -> new Vec3(1, 0, 0);
            case WEST -> new Vec3(0, -1, 0);
            case EAST -> new Vec3(0, 1, 0);
            case UP -> new Vec3(-1, 0, 0);
        };

        SubLevel ship = ServerShipUtils.getSubLevelAtBlockPos(this.getLevel(), this.getBlockPos());
        if (ship != null) {
            worldXDirection = ship.logicalPose().transformNormal(new Vector3d(localForward.x, localForward.y, localForward.z)).normalize();
            worldYDirection = ship.logicalPose().transformNormal(new Vector3d(localUp.x, localUp.y, localUp.z)).normalize();
            worldZDirection = ship.logicalPose().transformNormal(new Vector3d(localRight.x, localRight.y, localRight.z)).normalize();
            return;
        }

        worldXDirection = new Vector3d(localForward.x, localForward.y, localForward.z).normalize();
        worldYDirection = new Vector3d(localUp.x, localUp.y, localUp.z).normalize();
        worldZDirection = new Vector3d(localRight.x, localRight.y, localRight.z).normalize();
    }

    protected double[] computeTargetAimAngles(Vec3 targetWorldPos) {
        updateWorldControlAxes();

        Vec3 toTargetWorld = new Vec3(
                targetWorldPos.x - currentworldpos.x,
                targetWorldPos.y - currentworldpos.y,
                targetWorldPos.z - currentworldpos.z
        );
        if (toTargetWorld.lengthSqr() < 1.0E-6D) {
            return null;
        }
        toTargetWorld = toTargetWorld.normalize();

        double localZ = toTargetWorld.dot(new Vec3(worldXDirection.x, worldXDirection.y, worldXDirection.z));
        double localY = toTargetWorld.dot(new Vec3(worldYDirection.x, worldYDirection.y, worldYDirection.z));
        double localX = toTargetWorld.dot(new Vec3(worldZDirection.x, worldZDirection.y, worldZDirection.z));

        double yaw = Math.atan2(localX, localZ);
        double pitch = Math.atan2(localY, Math.sqrt(localX * localX + localZ * localZ));
        return new double[]{pitch, -yaw};
    }

    protected boolean isTargetWithinAimLimits(Vec3 targetWorldPos) {
        if (!shouldApplyAutoAimLimits()) {
            return true;
        }

        double[] aimAngles = computeTargetAimAngles(targetWorldPos);
        if (aimAngles == null) {
            return false;
        }

        TurretData data = getData();
        double xDegrees = Math.toDegrees(aimAngles[0]);
        double yDegrees = Math.toDegrees(aimAngles[1]);
        return isAngleInsideWindow(xDegrees, data.aimLimitMinX, data.aimLimitMaxX)
                && isAngleInsideWindow(yDegrees, data.aimLimitMinY, data.aimLimitMaxY);
    }

    protected double[] clampAimAnglesToConfiguredWindow(double[] aimAngles) {
        if (aimAngles == null) {
            return null;
        }

        TurretData data = getData();
        double clampedPitch = Math.toRadians(clampAngleDegreesToWindow(
                Math.toDegrees(aimAngles[0]),
                data.aimLimitMinX,
                data.aimLimitMaxX
        ));
        double clampedYaw = Math.toRadians(clampAngleDegreesToWindow(
                Math.toDegrees(aimAngles[1]),
                data.aimLimitMinY,
                data.aimLimitMaxY
        ));
        return new double[]{clampedPitch, clampedYaw};
    }

    protected double clampAngleDegreesToWindow(double angleDegrees, int minDegrees, int maxDegrees) {
        if (minDegrees <= TurretData.DEFAULT_AIM_LIMIT_MIN && maxDegrees >= TurretData.DEFAULT_AIM_LIMIT_MAX) {
            return normalizeDegrees(angleDegrees);
        }

        double normalizedAngle = normalizeDegrees(angleDegrees);
        if (isAngleInsideWindow(normalizedAngle, minDegrees, maxDegrees)) {
            return normalizedAngle;
        }

        double normalizedMin = normalizeDegrees(minDegrees);
        double normalizedMax = normalizeDegrees(maxDegrees);
        double distanceToMin = angularDistanceDegrees(normalizedAngle, normalizedMin);
        double distanceToMax = angularDistanceDegrees(normalizedAngle, normalizedMax);
        // Function: manual heavy aiming should stop on the nearest configured boundary instead of rotating through it.
        return distanceToMin <= distanceToMax ? normalizedMin : normalizedMax;
    }

    protected boolean isAngleInsideWindow(double angleDegrees, int minDegrees, int maxDegrees) {
        // Function: the default [-180, 180] span means unrestricted rotation on that axis.
        if (minDegrees <= TurretData.DEFAULT_AIM_LIMIT_MIN && maxDegrees >= TurretData.DEFAULT_AIM_LIMIT_MAX) {
            return true;
        }

        double normalizedAngle = normalizeDegrees(angleDegrees);
        double normalizedMin = normalizeDegrees(minDegrees);
        double normalizedMax = normalizeDegrees(maxDegrees);
        if (normalizedMin <= normalizedMax) {
            return normalizedAngle >= normalizedMin && normalizedAngle <= normalizedMax;
        }
        // Function: allow wrap-around windows such as [150, -150] for a rear-only firing arc.
        return normalizedAngle >= normalizedMin || normalizedAngle <= normalizedMax;
    }

    protected double normalizeDegrees(double degrees) {
        double normalized = degrees % 360.0D;
        if (normalized <= -180.0D) {
            normalized += 360.0D;
        } else if (normalized > 180.0D) {
            normalized -= 360.0D;
        }
        return normalized;
    }

    private double angularDistanceDegrees(double fromDegrees, double toDegrees) {
        return Math.abs(normalizeDegrees(fromDegrees - toDegrees));
    }

    private void tryInvalidateTarget() {
        if(aimtype==1) {
            if(!isValidTargetEntity(targetentity)) {
                setAnimData(TURRET_HAS_TARGET, false);
                targetentity = null;
                targetDistance = 0;
                targetPreVelocity.clear();
            }
        }
        else if(aimtype==2) {
            if(!isValidTargetShip(selectedtargetShip)) {
                setAnimData(TURRET_HAS_TARGET, false);
                selectedtargetShip = null;
                targetDistance = 0;
                targetPreVelocity.clear();
            }
        }
    }

    protected boolean shouldThrottleEntityTargetSearch() {
        return true;
    }

    public void tryFindTargetEntity() {
        if (targetentity != null && targetentity.isAlive()) return;

        // Function: most turrets stagger target scans, but fast trackers can disable the delay.
        if (shouldThrottleEntityTargetSearch() && (this.getLevel().getGameTime() + this.hashCode()) % 5 != 0) return;

        AABB searchBox = new AABB(
                currentworldpos.x - SEARCH_RADIUS,
                currentworldpos.y - SEARCH_RADIUS,
                currentworldpos.z - SEARCH_RADIUS,
                currentworldpos.x + SEARCH_RADIUS,
                currentworldpos.y + SEARCH_RADIUS,
                currentworldpos.z + SEARCH_RADIUS
        );

        List<LivingEntity> candidates = this.getLevel().getEntitiesOfClass(LivingEntity.class, searchBox, this::isValidTargetEntity);
        traceTargetSearch("entity",candidates.size(),new Vec3(searchBox.minX,searchBox.minY,searchBox.minZ),new Vec3(searchBox.maxX,searchBox.maxY,searchBox.maxZ));

        if (candidates.isEmpty()) {
            return;
        }

        targetentity = candidates.stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(currentworldpos.x, currentworldpos.y, currentworldpos.z)))
                .orElse(null);
        this.targetPos = getEntityAimPoint(targetentity);
        setChanged();
    }

    public void tryFindtargetShip() {
        ArrayList<SubLevel> enemylist = getData().enemyShipsData;
        //LogUtils.getLogger().warn("enemy list size:"+getData().enemyShipsData.size());
        if (enemylist.isEmpty()) {
            selectedtargetShip = null;
            targetPos = Vec3.ZERO;
            targetDistance = 0;
            targetPreVelocity.clear();
            setAnimData(TURRET_HAS_TARGET, false);
            return;
        }
        if (selectedtargetShip != null && !enemylist.contains(selectedtargetShip)) {
            selectedtargetShip = null;
        }
        if (isValidTargetShip(selectedtargetShip)) return;

        this.selectedtargetShip = findNextVisibleTargetShip(enemylist);

        if (this.selectedtargetShip != null) {
            this.targetPos = getShipAimPoint(this.selectedtargetShip);
            setChanged();
        } else {
            targetPos = Vec3.ZERO;
            targetDistance = 0;
            targetPreVelocity.clear();
            setAnimData(TURRET_HAS_TARGET, false);
        }
    }

    private @Nullable SubLevel findNextVisibleTargetShip(List<SubLevel> enemylist) {
        int currentIndex = selectedtargetShip == null ? -1 : enemylist.indexOf(selectedtargetShip);
        int startIndex = currentIndex >= 0 ? currentIndex + 1 : 0;
        for (int offset = 0; offset < enemylist.size(); offset++) {
            SubLevel candidate = enemylist.get(Math.floorMod(startIndex + offset, enemylist.size()));
            // Function: scan enemy sublevels in order and lock only the first one with a visible aim point.
            if (isValidTargetShip(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    /** Diagnostic hooks observe existing decisions/rays without tracing additional rays or altering targeting. */
    protected void traceTargetDecision(String kind, Object target, String reason, Vec3 point) { }
    protected void traceTargetSearch(String kind,int candidates,Vec3 minimum,Vec3 maximum) { }
    protected void traceTargetVisibility(String kind, Vec3 from, Vec3 to, BlockHitResult hit, boolean accepted) { }

    public boolean isValidTargetEntity(@Nullable LivingEntity e) {
        if (e == null) return false;
        if (!e.isAlive()) { traceTargetDecision("entity",e,"dead",null); return false; }
        MobCategory category = e.getType().getCategory();
        if (getData().isTargetsHostile() && category.isFriendly()
                || getData().isTargetsPassive() && !category.isFriendly()
                || getData().isTargetsPlayers() && e instanceof Player player && player.isCreative()) {
            traceTargetDecision("entity",e,"category_or_creative_filter",null); return false;
        }
        Vec3 candidatePos = getEntityAimPoint(e);
        if (candidatePos.distanceToSqr(currentworldpos) > SEARCH_RADIUS * SEARCH_RADIUS) {
            traceTargetDecision("entity",e,"out_of_range",candidatePos); return false;
        }
        if (!isTargetWithinAimLimits(candidatePos)) {
            traceTargetDecision("entity",e,"outside_aim_limits",candidatePos); return false;
        }
        boolean visible = canSeeTarget(candidatePos);
        traceTargetDecision("entity",e,visible?"accepted":"occluded",candidatePos);
        return visible;
    }

    protected boolean isValidTargetShip(SubLevel ship) {
        if (ship == null) return false;
        Vec3 shippos = ServerShipUtils.getStructureCenterWorld(ship);
        double distance = Vec.Distance(new Vec3(currentworldpos.x,currentworldpos.y,currentworldpos.z),shippos);
        if (distance > 1280) { traceTargetDecision("ship",ship,"out_of_range",shippos); return false; }
        if (!canAimAtShip(ship)) { traceTargetDecision("ship",ship,"outside_aim_limits",shippos); return false; }
        boolean visible = canSeeShipTarget(ship);
        traceTargetDecision("ship",ship,visible?"accepted":"no_visible_target_body",shippos);
        return visible;
    }

    private boolean canAimAtShip(SubLevel ship) {
        for (Vec3 samplePoint : getShipAimCandidates(ship)) {
            if (isTargetWithinAimLimits(samplePoint)) {
                return true;
            }
        }
        return false;
    }

    private boolean canSeeShipTarget(SubLevel ship) {
        for (Vec3 samplePoint : getShipAimCandidates(ship)) {
            if (isTargetWithinAimLimits(samplePoint) && traceTargetShipBlock(ship, samplePoint) != null) {
                return true;
            }
        }
        return false;
    }

    protected Vec3 getShipAimPoint(SubLevel ship) {
        for (Vec3 samplePoint : getShipAimCandidates(ship)) {
            if (isTargetWithinAimLimits(samplePoint) && traceTargetShipBlock(ship, samplePoint) != null) {
                return samplePoint;
            }
        }
        return ServerShipUtils.getStructureCenterWorld(ship);
    }

    protected @Nullable SubLevel getSelectedTargetShip() {
        // Function: subclasses need the locked ship to convert visual hit positions back to sublevel body positions.
        return selectedtargetShip;
    }

    private List<Vec3> getShipAimCandidates(SubLevel ship) {
        BoundingBox3dc worldAabb = ship.boundingBox();
        double minX = worldAabb.minX();
        double minY = worldAabb.minY();
        double minZ = worldAabb.minZ();
        double maxX = worldAabb.maxX();
        double maxY = worldAabb.maxY();
        double maxZ = worldAabb.maxZ();
        double centerX = (minX + maxX) * 0.5;
        double centerY = (minY + maxY) * 0.5;
        double centerZ = (minZ + maxZ) * 0.5;

        List<Vec3> samplePoints = new ArrayList<>();
        // Function: center-first probing avoids locking onto exposed bounding-box air.
        samplePoints.add(new Vec3(centerX, centerY, centerZ));
        samplePoints.add(new Vec3(minX, centerY, centerZ));
        samplePoints.add(new Vec3(maxX, centerY, centerZ));
        samplePoints.add(new Vec3(centerX, minY, centerZ));
        samplePoints.add(new Vec3(centerX, maxY, centerZ));
        samplePoints.add(new Vec3(centerX, centerY, minZ));
        samplePoints.add(new Vec3(centerX, centerY, maxZ));
        samplePoints.add(new Vec3(minX, maxY, minZ));
        samplePoints.add(new Vec3(minX, maxY, maxZ));
        samplePoints.add(new Vec3(maxX, maxY, minZ));
        samplePoints.add(new Vec3(maxX, maxY, maxZ));
        samplePoints.add(new Vec3(centerX, centerY, centerZ));
        return samplePoints;
    }

    /** Subclasses may evaluate visibility from the muzzle at the candidate pose, independently of tracking motion. */
    protected Vec3 getTargetVisibilityOriginWorld(Vec3 aimPoint) { return currentworldpos; }

    /** Entity rays normally keep existing behavior; custom projectiles share their launch-ship exclusion here. */
    protected void configureEntityTargetClipContext(ClipContext context) { }

    private @Nullable BlockHitResult traceTargetShipBlock(SubLevel ship, Vec3 aimPoint) {
        Level level = this.getLevel();
        if (level == null || ship == null) {
            return null;
        }
        Vec3 from = getTargetVisibilityOriginWorld(aimPoint);
        BlockHitResult hitResult = traceTurretRay(
                level,
                from,
                aimPoint,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                CollisionContext.empty(),
                this::configureShipTargetClipContext
        );
        if (hitResult.getType() != HitResult.Type.BLOCK) {
            traceTargetVisibility("ship",from,aimPoint,hitResult,false); return null;
        }
        BlockPos hitPos = hitResult.getBlockPos();
        // Sublevel targets must resolve to a real block on the selected enemy ship, not AABB air.
        boolean accepted = !isBlockOnSameShipAsTurret(hitPos) && isBlockOnShip(ship,hitPos);
        traceTargetVisibility("ship",from,aimPoint,hitResult,accepted);
        return accepted ? hitResult : null;
    }

    protected void configureShipTargetClipContext(ClipContext context) {
        Level level = this.getLevel();
        if (level == null) {
            return;
        }
        SubLevel ownShip = ServerShipUtils.getSubLevelAtBlockPos(level, this.getBlockPos());
        if (ownShip != null && context instanceof ClipContextExtension extension) {
            // Function: ship target rays must pass through the turret's own sublevel before testing enemies.
            extension.sable$setIgnoredSubLevel(ownShip);
        }
    }

    private boolean canSeeTarget(Vec3 pos) {
        Vec3 turretpos = getTargetVisibilityOriginWorld(pos);
        Vec3 targetPos = new Vec3(pos.x(), pos.y(), pos.z());
        Vec3 lookVec = turretpos.vectorTo(targetPos).normalize().scale(0.75F);
        BlockHitResult hit = traceTurretRay(
                this.getLevel(),
                turretpos.add(lookVec),
                targetPos,
                ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE,
                CollisionContext.empty(),
                this::configureEntityTargetClipContext
        );
        boolean accepted = hit.getType().equals(HitResult.Type.MISS);
        traceTargetVisibility("entity",turretpos.add(lookVec),targetPos,hit,accepted);
        return accepted;
    }

    private boolean isBlockOnSameShipAsTurret(BlockPos blockPos) {
        Level level = this.getLevel();
        if (level == null) {
            return false;
        }
        SubLevel turretShip = ServerShipUtils.getSubLevelAtBlockPos(level,getBlockPos());
        if (turretShip == null) {
            return false;
        }
        SubLevel hitShip = ServerShipUtils.getSubLevelAtBlockPos(level,blockPos);
        return hitShip != null && hitShip.hashCode() == turretShip.hashCode();
    }

    private boolean isBlockOnShip(SubLevel ship, BlockPos blockPos) {
        Level level = this.getLevel();
        if (level == null || ship == null) {
            return false;
        }
        SubLevel hitShip = ServerShipUtils.getSubLevelAtBlockPos(level, blockPos);
        return hitShip != null && hitShip.hashCode() == ship.hashCode();
    }

    protected void recordShipShotHitBlockPos() {
        recordShipShotHitBlockPos(selectedtargetShip);
    }

    protected void recordShipShotHitBlockPos(@Nullable SubLevel targetShip) {
        Level level = this.getLevel();
        this.shipShotBlockedBySelfShip = false;
        if (level == null) {
            this.lastShipShotHitBlockPos = BlockPos.ZERO;
            return;
        }
        Vec3 from = new Vec3(currentworldpos.x, currentworldpos.y, currentworldpos.z);
        List<Vec3> shotCandidates = new ArrayList<>();
        shotCandidates.add(targetPos);
        if (isValidTargetShip(targetShip)) {
            for (Vec3 candidate : getShipAimCandidates(targetShip)) {
                if (Vec.Distance(candidate,targetPos) > 1.0e-6) {
                    shotCandidates.add(candidate);
                }
            }
        }

        for (Vec3 shotPoint : shotCandidates) {
            Vec3 to = new Vec3(shotPoint.x, shotPoint.y, shotPoint.z);
            BlockHitResult hitResult = traceTurretRay(
                    level,
                    from,
                    to,
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    CollisionContext.empty(),
                    this::configureShipTargetClipContext
            );
            if (hitResult.getType() == HitResult.Type.BLOCK) {
                BlockPos hitPos = hitResult.getBlockPos();
                if (isBlockOnSameShipAsTurret(hitPos)) {
                    this.shipShotBlockedBySelfShip = true;
                    this.lastShipShotHitBlockPos = BlockPos.ZERO;
                    return;
                }
                // Function: ship shots only accept body-space hits on the currently selected target.
                if (targetShip != null && !isBlockOnShip(targetShip, hitPos)) {
                    continue;
                }
                this.targetPos = shotPoint;
                this.lastShipShotHitBlockPos = hitPos;
                return;
            }
        }
        this.lastShipShotHitBlockPos = BlockPos.ZERO;
    }

    @Override
    public double getTick(Object BlockEntity) {
        return RenderUtil.getCurrentTick();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (this.turretData == null) {
            this.turretData = new TurretData();
        }
        markUpdated();
    }

    public void markUpdated() {
        this.setChanged();
        this.getLevel().sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), 3);
        //if(!this.level.isClientSide()) sendUpdatePacket();
    }


    @Override
    public Component getDisplayName() {
        // Function: control-seat HUD expects every turret to expose a stable four-letter code.
        return switch (getturrettype()) {
            case "particle" -> Component.literal("PART");
            case "small_laser" -> Component.literal("SMLR");
            case "medium_laser" -> Component.literal("MDLR");
            case "basic_ciws" -> Component.literal("CIWS");
            case "heavy_laser" -> Component.literal("HVLR");
            case "heavy_electromagnet" -> Component.literal("HVEM");
            default -> Component.literal("TRET");
        };
    }

    @Override
    public @NotNull AbstractContainerMenu createMenu(int containerId, Inventory inv, Player player) {
        return new TurretContainerMenu(containerId, inv, this);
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
        tag.put(AMMO_INVENTORY_TAG, ammoInventory.serializeNBT(registries));
        tag.putInt("aimtype", aimtype);
        tag.putInt("configregister", turretData.configRegister);
        tag.putDouble("distance", this.getTargetDistance());
        // Save the actual barrel pose in radians separately from the requested target.
        tag.putFloat("BarrelPitchRad", xRot0);
        tag.putFloat("BarrelYawRad", yRot0);
        tag.putFloat("xrot", this.targetxrot);
        tag.putFloat("yrot", this.targetyrot);
        tag.putInt("defaultxrot", this.defaultspinx);
        tag.putInt("defaultyrot", this.defaultspiny);
        tag.putFloat("EnemyMinPitchDegrees", enemyMinPitch);
        tag.putFloat("EnemyMaxPitchDegrees", enemyMaxPitch);
        tag.putInt("aimLimitMinX", getData().aimLimitMinX);
        tag.putInt("aimLimitMaxX", getData().aimLimitMaxX);
        tag.putInt("aimLimitMinY", getData().aimLimitMinY);
        tag.putInt("aimLimitMaxY", getData().aimLimitMaxY);
        tag.putBoolean("breaksBlocks", getData().isBreaksBlocks());
        tag.putInt("muzzleFlashTicks", this.muzzleFlashTicks);
        tag.putDouble("fireCooldownValue", this.fireCooldownValue);
        tag.putInt(ENERGY_TAG, energyStorage.getEnergyStored());
        RelativeBlockPosNbt.write(tag, LINKED_CONTROL_SEAT_POS_TAG, getBlockPos(), this.linkedControlSeatPos);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains(AMMO_INVENTORY_TAG)) {
            ammoInventory.deserializeNBT(registries, tag.getCompound(AMMO_INVENTORY_TAG));
        }
        if (this.turretData == null) {
            this.turretData = new TurretData();
        }
        if (tag.contains("aimtype")) {this.aimtype = tag.getInt("aimtype");}
        if (tag.contains("configregister")) {turretData.configRegister = tag.getInt("configregister");}
        if (tag.contains("distance")) {this.targetDistance = tag.getDouble("distance");}
        if (tag.contains("xrot")) {this.targetxrot = tag.getFloat("xrot");}
        if (tag.contains("yrot")) {this.targetyrot = tag.getFloat("yrot");}
        if (tag.contains("defaultyrot")) {this.defaultspiny = tag.getInt("defaultyrot");}
        float minPitch = tag.contains("EnemyMinPitchDegrees") ? tag.getFloat("EnemyMinPitchDegrees") : -90;
        float maxPitch = tag.contains("EnemyMaxPitchDegrees") ? tag.getFloat("EnemyMaxPitchDegrees") : 90;
        if (Float.isFinite(minPitch) && Float.isFinite(maxPitch) && -90 <= minPitch && minPitch <= maxPitch && maxPitch <= 90) {
            enemyMinPitch = minPitch;
            enemyMaxPitch = maxPitch;
        }
        if (tag.contains("defaultxrot")) {this.defaultspinx = tag.getInt("defaultxrot");}
        // Legacy Photomancy templates often carry only the configured rest angles (degrees).
        if (tag.contains("BarrelPitchRad") || tag.contains("CustomActualPitchRadians")
                || tag.contains("defaultxrot") || tag.contains("defaultyrot")) {
            float pitch = tag.contains("BarrelPitchRad") ? tag.getFloat("BarrelPitchRad")
                    : tag.contains("CustomActualPitchRadians") ? tag.getFloat("CustomActualPitchRadians") : defaultspinx * Mth.DEG_TO_RAD;
            float yaw = tag.contains("BarrelYawRad") ? tag.getFloat("BarrelYawRad")
                    : tag.contains("CustomActualYawRadians") ? tag.getFloat("CustomActualYawRadians") : defaultspiny * Mth.DEG_TO_RAD;
            if (Float.isFinite(pitch) && Float.isFinite(yaw)) {
                xRot0 = pitch;
                yRot0 = yaw;
                if (!receivedBarrelPose || !clientPacket) {
                    prevxrot = pitch;
                    prevyrot = yaw;
                }
                receivedBarrelPose = true;
            }
        }
        if (tag.contains("aimLimitMinX")) {getData().aimLimitMinX = tag.getInt("aimLimitMinX");}
        if (tag.contains("aimLimitMaxX")) {getData().aimLimitMaxX = tag.getInt("aimLimitMaxX");}
        if (tag.contains("aimLimitMinY")) {getData().aimLimitMinY = tag.getInt("aimLimitMinY");}
        if (tag.contains("aimLimitMaxY")) {getData().aimLimitMaxY = tag.getInt("aimLimitMaxY");}
        if (tag.contains("breaksBlocks")) {getData().setBreaksBlocks(tag.getBoolean("breaksBlocks"));}
        if (tag.contains("muzzleFlashTicks")) {this.muzzleFlashTicks = tag.getInt("muzzleFlashTicks");}
        if (tag.contains("fireCooldownValue")) {this.fireCooldownValue = tag.getDouble("fireCooldownValue");}
        if (tag.contains(ENERGY_TAG)) {
            ((TurretEnergyStorage) energyStorage).setEnergyStored(tag.getInt(ENERGY_TAG));
        }
        this.linkedControlSeatPos = RelativeBlockPosNbt.read(tag, LINKED_CONTROL_SEAT_POS_TAG, getBlockPos(), false);
        // Restored linked turrets cannot retain pre-link or copied standalone FE.
        refreshPowerSource();
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    public float closestReachableX(float current, float maxChange, float target) {
        float delta = target - current;
        delta = (delta + Mth.PI) % (Mth.TWO_PI) - Mth.PI;

        float minAllowed = -maxChange;
        float maxAllowed = maxChange;

        float move;
        if (delta < minAllowed) {
            move = minAllowed;
            this.xOK = false;
        } else if (delta > maxAllowed) {
            move = maxAllowed;
            this.xOK = false;
        } else {
            move = delta;
            this.xOK = true;
        }

        return current + move;
    }

    public float closestReachableY(float current, float maxChange, float target) {
        float delta = target - current;
        delta = (delta + Mth.PI) % (Mth.TWO_PI) - Mth.PI;

        float minAllowed = -maxChange;
        float maxAllowed = maxChange;

        float move;
        if (delta < minAllowed) {
            move = minAllowed;
            this.yOK = false;
        } else if (delta > maxAllowed) {
            move = maxAllowed;
            this.yOK = false;
        } else {
            move = delta;
            this.yOK = true;
        }

        return current + move;
    }

    private void updateTargetRot() {
        double[] aimAngles = computeTargetAimAngles(targetPos);
        if (aimAngles == null) {
            return;
        }

        this.targetxrot = (float) aimAngles[0];
        this.targetyrot = (float) aimAngles[1];
    }

    public void returnToDefaultRotation() {
        this.targetxrot = this.defaultspinx;
        this.targetyrot = this.defaultspiny;
        this.xRot0 = closestReachableX(xRot0, getEffectiveMaxSpinSpeed(), targetxrot*Mth.PI/180);
        this.yRot0 = closestReachableY(yRot0, getEffectiveMaxSpinSpeed(), targetyrot*Mth.PI/180);
    }

    public void setFirePoint(Vector3d postofire) {
        if (postofire == null) {
            this.FirePoint = null;
            return;
        }
        // Store an absolute sublevel-space muzzle point captured from the Geckolib firepoint bone.
        this.FirePoint = new Vector3d(postofire);
    }

    protected boolean receivedBarrelPose;
    public float xRot0 = 0;
    public float yRot0 = 0;
    public float prevxrot = 0;
    public float prevyrot = 0;
    public boolean xOK = false;
    public boolean yOK = false;
    public float targetxrot = 0;
    public float targetyrot = 0;
    public int defaultspinx = 0;
    public int defaultspiny = 0;



    protected final float MAX_OMEGA_YAW = 1;
    protected final float MAX_OMEGA_PITCH = 1;

    protected float defaultYaw = 0;
    protected float defaultPitch = 0;

    protected float currentYaw = 0;
    protected float currentPitch = 0;


    public class servo{
        // d^2/dt^2 angle = Kp * (target - angle) - Kd * d/dt angle
        // Phi = Kp/(s^2 + Kd*s + Kp)
        // Omega_N = sqrt(Kp)
        // Epsilon = Kd / ( 2*sqrt(Kp) )

        public float angle = 0; // rad
        public float omega = 0;
        public float beta  = 0;
        private float Kp;
        private float Kd;
        private final float dt = 1f / 20;
        private static final float PI = (float) Math.PI;

        public boolean isStable = false;

        public void servoInitial(float Kp, float Kd){
            this.Kp = Kp;
            this.Kd = Kd;
        }

        public void servoAutoInitial(int stableTick){
            float second = stableTick * dt;
            this.Kp = 32f / (second * second);
            this.Kd = 8f / second;
        }

        private static float angleNormalize(float angle) {
            angle %= 2 * PI;
            if (angle > PI) angle -= 2 * PI;
            else if (angle < PI) angle += 2 * PI;
            return angle;
        }

        public boolean updateServo(float target){
            float error = angleNormalize( target - this.angle );
            this.beta = Kp * error - Kd* this.omega;

            this.omega += this.beta * dt;
            this.angle += this.omega * dt;

            this.angle = angleNormalize(this.angle);
            this.isStable = (error <=0.034);;

            return this.isStable;
        }
    }
    
    private double[] doSightTransform(
            Vector3d dirInWorld,
            SubLevel subLevel
    ){
        Vector3d dirInShip=subLevel.logicalPose().transformNormalInverse(dirInWorld);
        Vector3d dirInModel=this.turretData.getCoordAxis().transform(dirInShip);

        double yaw = Math.atan2(
                dirInModel.x,
                dirInModel.z
        );
        double pitch=Math.atan2(
                Math.sqrt(dirInModel.x * dirInModel.x + dirInModel.z * dirInModel.z),
                dirInModel.y
        );

        return new double[]{yaw,pitch};
    }

    public double[] sightTransformByDir(
            Vector3d dirInWorld,
            SubLevel subLevel
    ){
        return doSightTransform(dirInWorld, subLevel);
    }

    public double[] sightTransformByVec3Pos(
            Vector3d TargetPosInWorld,
            SubLevel subLevel
    ){
        Vector3d TurretPos = new Vector3d(this.getBlockPos().getX(),this.getBlockPos().getY(),this.getBlockPos().getZ());
        TurretPos.add(this.getData().basePivotOffset);
        Vector3d dirInWorld = TargetPosInWorld.sub(TurretPos);

        return doSightTransform(dirInWorld, subLevel);
    }
    public double[] sightTransformByBlockPos(
            BlockPos TargetBlockPosInWorld,
            SubLevel subLevel
    ){
        Vector3d TurretPos = new Vector3d(this.getBlockPos().getX(),this.getBlockPos().getY(),this.getBlockPos().getZ());
        TurretPos.add(this.getData().basePivotOffset);
        Vector3d TargetPosInWorld = new Vector3d(TargetBlockPosInWorld.getX(),TargetBlockPosInWorld.getY(),TargetBlockPosInWorld.getZ());
        Vector3d dirInWorld = TargetPosInWorld.sub(TurretPos);

        return doSightTransform(dirInWorld, subLevel);
    }
    @Override
    public int getSlots() {
        return ammoInventory.getSlots();
    }

    @Override
    public @NotNull ItemStack getStackInSlot(int slot) {
        return ammoInventory.getStackInSlot(slot);
    }

    @Override
    public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
        return ammoInventory.insertItem(slot, stack, simulate);
    }

    @Override
    public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
        return ammoInventory.extractItem(slot, amount, simulate);
    }

    @Override
    public int getSlotLimit(int slot) {
        return ammoInventory.getSlotLimit(slot);
    }

    @Override
    public boolean isItemValid(int slot, @NotNull ItemStack stack) {
        return ammoInventory.isItemValid(slot, stack);
    }

    @Override
    public void setStackInSlot(int slot, @NotNull ItemStack stack) {
        ammoInventory.setStackInSlot(slot, stack);
        setChanged();
    }

    private class TurretEnergyStorage extends EnergyStorage {
        private TurretEnergyStorage() {
            super(DEFAULT_STANDALONE_ENERGY_CAPACITY, Integer.MAX_VALUE, Integer.MAX_VALUE, 0);
        }

        private boolean discardStoredEnergy() {
            boolean changed = energy != 0;
            energy = 0;
            return changed;
        }

        @Override
        public int receiveEnergy(int requested, boolean simulate) {
            // Guard the storage itself so cached capability handles cannot bypass seat ownership.
            if (peripheralPowerMode() != LinkedPeripheralPower.Mode.STANDALONE) return 0;
            return super.receiveEnergy(requested, simulate);
        }

        @Override
        public boolean canReceive() {
            return peripheralPowerMode() == LinkedPeripheralPower.Mode.STANDALONE && super.canReceive();
        }

        @Override
        public boolean canExtract() {
            return peripheralPowerMode() == LinkedPeripheralPower.Mode.STANDALONE && super.canExtract();
        }

        @Override
        public int getEnergyStored() {
            return peripheralPowerMode() == LinkedPeripheralPower.Mode.STANDALONE ? super.getEnergyStored() : 0;
        }

        @Override
        public int extractEnergy(int requested, boolean simulate) {
            return peripheralPowerMode() == LinkedPeripheralPower.Mode.STANDALONE ? super.extractEnergy(requested, simulate) : 0;
        }

        public void setEnergyStored(int energy) {
            // Function: NBT restores exact stored FE and must not be capped by the current receive/extract rate.
            this.energy = Mth.clamp(energy, 0, this.capacity);
        }
    }
}

