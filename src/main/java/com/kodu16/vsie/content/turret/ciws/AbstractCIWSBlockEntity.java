package com.kodu16.vsie.content.turret.ciws;

import com.kodu16.vsie.content.turret.AbstractTurretBlock;
import com.kodu16.vsie.content.turret.AbstractTurretBlockEntity;
import com.kodu16.vsie.content.turret.TurretData;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.registries.vsieBlocks;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import com.kodu16.vsie.content.shield.ShieldInterception;
import com.kodu16.vsie.foundation.LoadedChunkRaycast;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;

public abstract class AbstractCIWSBlockEntity extends AbstractTurretBlockEntity {
    /** Both entity tracking and projectile interception are autonomous CIWS modes. */
    @Override public boolean acceptsControlSeatTargeting() { return false; }

    private static final int RETURN_TO_DEFAULT_DELAY_TICKS = 100;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private @Nullable CiwsIndex.Target targetprojectile = null;
    private int noTargetTicks = 0;

    protected AbstractCIWSBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        this.turretData = new TurretData();
    }

    @Override
    public boolean isEnergyTurret() {
        return false;
    }

    @Override
    public boolean supportsBlockDestructionToggle() {
        return false;
    }

    @Override
    public Item getAmmoItem() {
        return vsieBlocks.SMALL_AMMOBOX_BLOCK.asItem();
    }

    @Override
    protected boolean shouldThrottleEntityTargetSearch() {
        // Function: CIWS retargets every tick so consecutive kills do not introduce a scan gap.
        return false;
    }

    @Override
    protected boolean hasAmmoReady() {
        for (int slot = 0; slot < getSlots(); slot++) {
            if (isUsableSmallAmmoBox(getStackInSlot(slot))) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected boolean consumeAmmoForShot() {
        for (int slot = 0; slot < getSlots(); slot++) {
            ItemStack stack = getStackInSlot(slot);
            if (!isUsableSmallAmmoBox(stack)) {
                continue;
            }

            // Function: one CIWS shot consumes one durability point from the first valid small ammobox.
            int nextDamage = stack.getDamageValue() + 1;
            if (nextDamage >= stack.getMaxDamage()) {
                setStackInSlot(slot, ItemStack.EMPTY);
            } else {
                stack.setDamageValue(nextDamage);
                setStackInSlot(slot, stack);
            }
            setChanged();
            return true;
        }
        return false;
    }

    private boolean isUsableSmallAmmoBox(ItemStack stack) {
        return stack.is(getAmmoItem()) && stack.isDamageableItem() && stack.getDamageValue() < stack.getMaxDamage();
    }

    protected @Nullable CiwsIndex.Target getTargetProjectile() {
        return targetprojectile;
    }

    protected boolean isTargetProjectileValidForFire() {
        return targetprojectile != null && targetprojectile.alive();
    }

    protected void clearTargetProjectile() {
        // Function: let CIWS subclasses finish an interception and force the next tick to search again.
        targetprojectile = null;
        targetDistance = 0;
        targetPreVelocity.clear();
        setAnimData(TURRET_HAS_TARGET, false);
        setChanged();
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> list) {
    }

    @Override
    public void tick() {
        // Function: keep CIWS rotation server-authoritative so client prediction cannot fight synced turret angles.
        Level level = this.getLevel();
        if (level == null || level.isClientSide()) {
            return;
        }
        if (tickEnemyTurret()) return;
        this.level = level;
        // CIWS owns its tick loop but still follows shared seat isolation.
        refreshPowerSource();

        // Both visibility and servo angles originate at the raised turret pivot.
        currentworldpos = getTurretAimOriginWorld();
        if (aimtype != 2 && targetprojectile != null) clearTargetProjectile();
        // Gate before either entity or projectile search, rather than merely refusing the eventual shot.
        if (!hasControlSeatPower()) {
            clearControlSeatTargeting(); clearTargetProjectile();
            tickFireCooldown(false); returnToDefaultRotation();
            setAnimData(XROT, xRot0); setAnimData(YROT, yRot0); markUpdated();
            return;
        }
        tryInvalidateTarget();
        tickFireCooldown(hasValidTarget());
        acquireTargetByAimType();
        if (hasValidTarget()) {
            noTargetTicks = 0;
            appendTargetVelocitySample();
            updateCurrentTargetPos();

            targetPos = getShootLocation(targetPos, targetPreVelocity, level, currentworldpos);
            updateTargetRot();
            this.xRot0 = closestReachableX(xRot0, getEffectiveMaxSpinSpeed(), targetxrot);
            this.yRot0 = closestReachableY(yRot0, getEffectiveMaxSpinSpeed(), targetyrot);
            if (canFireAtCurrentAim()) {
                fireWhenLocked();
            }
        } else {
            // Function: delay default rotation so short target loss does not snap the CIWS back and forth.
            if (++noTargetTicks < RETURN_TO_DEFAULT_DELAY_TICKS) {
                return;
            }
            returnToDefaultRotation();
        }

        this.setAnimData(XROT, xRot0);
        this.setAnimData(YROT, yRot0);
        this.markUpdated();
    }

    private void tryInvalidateTarget() {
        if (aimtype == 1) {
            if (!isValidTargetEntity(targetentity)) {
                setAnimData(TURRET_HAS_TARGET, false);
                targetentity = null;
                targetDistance = 0;
                targetPreVelocity.clear();
            }
        } else if (aimtype == 2 && targetprojectile != null && !targetprojectile.alive()) {
            clearTargetProjectile();
        }
    }

    private boolean canSeeTarget(Vec3 point) {
        Vec3 start = currentworldpos.add(point.subtract(currentworldpos).normalize().scale(.75));
        try {
            return LoadedChunkRaycast.clipIgnoringUnloadedChunks(level, start, point, ClipContext.Block.VISUAL,
                    ClipContext.Fluid.NONE, CollisionContext.empty()).getType() == HitResult.Type.MISS;
        } catch (com.kodu16.vsie.foundation.projectile.TerrainCollisionCache.PendingRead pending) {
            // Retry a cold terrain cache next tick without blocking the server.
            return false;
        }
    }

    private void updateTargetRot() {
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

        SubLevel subLevel = ServerShipUtils.getSubLevelAtBlockPos(level, this.getBlockPos());
        if (subLevel != null) {
            worldXDirection = subLevel.logicalPose().transformNormal(new Vector3d(localForward.x, localForward.y, localForward.z)).normalize();
            worldYDirection = subLevel.logicalPose().transformNormal(new Vector3d(localUp.x, localUp.y, localUp.z)).normalize();
            worldZDirection = subLevel.logicalPose().transformNormal(new Vector3d(localRight.x, localRight.y, localRight.z)).normalize();
        } else {
            worldXDirection = new Vector3d(localForward.x, localForward.y, localForward.z);
            worldYDirection = new Vector3d(localUp.x, localUp.y, localUp.z);
            worldZDirection = new Vector3d(localRight.x, localRight.y, localRight.z);
        }

        Vec3 toTargetWorld = new Vec3(
                targetPos.x - currentworldpos.x,
                targetPos.y - currentworldpos.y,
                targetPos.z - currentworldpos.z
        ).normalize();
        if (toTargetWorld.lengthSqr() < 1e-6) {
            return;
        }

        double localX = toTargetWorld.dot(new Vec3(worldZDirection.x, worldZDirection.y, worldZDirection.z));
        double localY = toTargetWorld.dot(new Vec3(worldYDirection.x, worldYDirection.y, worldYDirection.z));
        double localZ = toTargetWorld.dot(new Vec3(worldXDirection.x, worldXDirection.y, worldXDirection.z));

        double yaw = Math.atan2(localX, localZ);
        double pitch = Math.atan2(localY, Math.sqrt(localX * localX + localZ * localZ));

        this.targetyrot = (float) -yaw;
        this.targetxrot = (float) pitch;
    }

    private void acquireTargetByAimType() {
        if (aimtype == 1) {
            tryFindTargetEntity();
        }
        if (aimtype == 2) {
            tryFindTargetProjectile();
        }
    }

    public void tryFindTargetProjectile() {
        if (!(level instanceof ServerLevel server)) return;
        var ship = ServerShipUtils.getSubLevelAtBlockPos(level, getBlockPos());
        var movement = ShieldInterception.centerMovement(ship, currentworldpos);
        var previous = targetprojectile == null ? null : targetprojectile.id();
        var shipId = ship == null ? null : ship.getUniqueId();
        var index = CiwsIndex.current(server);
        if (previous != null) {
            var tracked = index.locked(previous, currentworldpos, movement, shipId);
            if (tracked != null && isTargetWithinAimLimits(tracked.position()) && canSeeTarget(tracked.position())) {
                targetprojectile = tracked;
                targetPos = tracked.position();
                targetDistance = currentworldpos.distanceTo(targetPos);
                return;
            }
        }
        var candidates = index.nearby(currentworldpos, movement, shipId, previous);
        // Visibility is expensive. Check in priority order and stop at the first usable lock.
        while (!candidates.isEmpty()) {
            var shot = candidates.remove().target();
            if (!isTargetWithinAimLimits(shot.position()) || !canSeeTarget(shot.position())) continue;
            if (!shot.id().equals(previous)) {
                targetPreVelocity.clear();
                setAnimData(TURRET_HAS_TARGET, true);
                setChanged();
            }
            targetprojectile = shot;
            targetPos = shot.position();
            targetDistance = currentworldpos.distanceTo(targetPos);
            return;
        }
        if (targetprojectile != null) clearTargetProjectile();
    }

    private boolean hasValidTarget() {
        return (aimtype == 1 && isValidTargetEntity(targetentity))
                || (aimtype == 2 && isTargetProjectileValidForFire());
    }

    protected boolean hasValidTargetForCiwsFire() {
        return hasValidTarget();
    }

    private void updateCurrentTargetPos() {
        if (aimtype == 1 && isValidTargetEntity(targetentity)) {
            targetPos = targetentity.getEyePosition();
        } else if (aimtype == 2 && isTargetProjectileValidForFire()) {
            targetPos = targetprojectile.position();
        }
    }

    private void appendTargetVelocitySample() {
        if (targetPreVelocity.size() >= 5) targetPreVelocity.remove(0);
        Vec3 velocity = aimtype == 2 ? targetprojectile.velocity() : targetentity.getDeltaMovement();
        targetPreVelocity.add(new Vector3d(velocity.x, velocity.y, velocity.z));
    }

    private void fireWhenLocked() {
        if (!hasControlSeatPower() || !isFireCooldownReady()) {
            return;
        }
        if (!consumeAmmoForShot()) {
            return;
        }
        if (aimtype == 1) {
            shootentity();
            consumeFireCooldown();
        } else if (aimtype == 2) {
            interceptprojectile();
            consumeFireCooldown();
        }
    }

    protected boolean canFireAtCurrentAim() {
        // Function: subclasses can start CIWS fire before the turret reaches a perfect lock.
        return xOK && yOK;
    }

    public abstract void interceptprojectile();

    @Override
    public Component getDisplayName() {
        return super.getDisplayName();
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
