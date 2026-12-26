package com.kodu16.vsie.content.misc.enemy_core;

import com.kodu16.vsie.content.controlseat.AbstractControlSeatBlockEntity;
import com.kodu16.vsie.content.controlseat.entity.ControlSeatMountEntity;
import com.kodu16.vsie.content.controlseat.functions.ScanNearByShips;
import com.kodu16.vsie.content.misc.enemy_cannon.EnemyCannonBlockEntity;
import com.kodu16.vsie.content.misc.enemy_cannon.EnemyCannonCbcCompat;
import com.kodu16.vsie.content.misc.enemy_autocannon.EnemyAutocannonBlockEntity;
import com.kodu16.vsie.content.misc.enemy_thruster.EnemyThrusterBlockEntity;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.foundation.ControllerSubLevelPolicy;
import com.kodu16.vsie.registries.ModMenuTypes;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;
import java.util.HashMap;
import java.util.Map;
import java.util.Locale;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import java.util.ArrayList;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;

public class EnemyCoreBlockEntity extends AbstractControlSeatBlockEntity implements MenuProvider {
    private static final Logger AI_LOGGER = LogUtils.getLogger();
    private final EnemyAiDiagnostics aiDiagnostics = new EnemyAiDiagnostics();
    private final EnemyMassChangeTracker massChanges = new EnemyMassChangeTracker();
    private final Map<BlockPos, String> diagnosticWeaponStates = new HashMap<>();
    private @Nullable ServerSubLevel diagnosticShip;
    private @Nullable TargetMotion diagnosticTargetMotion;
    private @Nullable UUID spawnerCombatTarget;
    private @Nullable UUID spawnerCombatShip;
    private @Nullable EnemyCollisionAvoidance.Obstacle diagnosticObstacle;
    private String diagnosticMovement = "UNINITIALIZED";
    private String diagnosticReason = "INITIAL_TICK";
    private String diagnosticFiring = "NOT_EVALUATED";
    private String diagnosticRetreatCause = "RETURNING";
    private final Vector3d diagnosticVelocity = new Vector3d();
    private final Vector3d diagnosticRequestedVelocity = new Vector3d();
    private final Vector3d diagnosticNextVelocity = new Vector3d();
    private final Vector3d diagnosticHalfSize = new Vector3d();
    private double diagnosticAimDot = Double.NaN;
    private int diagnosticLinkedWeapons, diagnosticConfiguredWeapons, diagnosticReadyWeapons, diagnosticObstacleCount;

    // Reward slots and probabilities persist with the core and its blueprint NBT.
    private final EnemyCoreDrops coreDrops = new EnemyCoreDrops(this::setChanged);
    private boolean spawnerDestroyed;
    public boolean isSpawnerDestroyed() { return spawnerDestroyed; }

    /** Permanently retire this controller without deleting its salvage or the remaining ship hull. */
    public void markSpawnerDestroyed() {
        if (spawnerDestroyed) return;
        spawnerDestroyed = true;
        resetAttackState();
        target = null;
        pursuing = false;
        propulsionVisualImpulse.zero();
        propulsionVisualTorque.zero();
        if (level instanceof ServerLevel serverLevel) {
            // Cancel ordinary as well as skill-controlled queued rounds immediately.
            for (var pos : getLinkedEnemyCannonPositionsInOrder())
                if (serverLevel.getBlockEntity(pos) instanceof EnemyAutocannonBlockEntity cannon
                        && worldPosition.equals(cannon.getLinkedEnemyCorePos())) cannon.stopBurst();
            for (var pos : getLinkedEnemyThrusterPositionsInOrder())
                if (serverLevel.getBlockEntity(pos) instanceof EnemyThrusterBlockEntity thruster
                        && worldPosition.equals(thruster.getLinkedEnemyCorePos())) thruster.markEnemyWreck();
            serverLevel.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
        activeEnemyThrusters.clear();
        setChanged();
    }
    public EnemyCoreDrops getCoreDrops() { return coreDrops; }

    public static final int MAX_PATTERN_LENGTH = 64;
    public static final double MIN_ORBIT_RADIUS = 8.0D;
    public static final double MAX_ORBIT_RADIUS = Double.MAX_VALUE;
    // Preserve the old minimum after the same km/h conversion, including repeated save/load cycles.
    public static final double MIN_ORBIT_SPEED = 0.1D / 3.6D;
    public static final double MAX_ORBIT_SPEED = Double.MAX_VALUE;
    public static final double MIN_MAX_ACCELERATION = 0.1D;
    public static final double MAX_MAX_ACCELERATION = Double.MAX_VALUE;
    public static final double DEFAULT_MAX_ACCELERATION = 20.0D;

    private static final int TARGET_SCAN_INTERVAL_TICKS = 10;

    // Search follows the configured orbit radius rather than imposing a second, hidden distance ceiling.
    // Linear speed and acceleration are limited together in world coordinates.
    private static final double POSITION_GAIN = 0.12D;
    private static final double MAX_POSITION_CORRECTION_FACTOR = 0.75D;
    private static final double NORMAL_ORIENTATION_GAIN = 0.42D;
    private static final double NORMAL_ANGULAR_DAMPING = 0.78D;
    private static final double NORMAL_MAX_ANGULAR_CORRECTION = 0.28D;
    private static final double ATTACK_ORIENTATION_GAIN = 1.10D;
    private static final double ATTACK_ANGULAR_DAMPING = 0.94D;
    private static final double ATTACK_MAX_ANGULAR_CORRECTION = 0.60D;
    private static final double ATTACK_TORQUE_REFERENCE_SPEED = 4.0D;
    private static final double MIN_ATTACK_TORQUE_SCALE = 1.0D;
    private static final double MAX_ATTACK_TORQUE_SCALE = 8.0D;
    private static final double MIN_VELOCITY_ALIGNMENT_SPEED = 0.25D;
    private static final double PHYSICS_STEP_SECONDS = 1.0D / 20.0D;
    private static final double FULL_ORBIT_RADIANS = Math.PI * 2.0D;
    private static final double MIN_PLANE_TILT = Math.toRadians(12.0D);
    private static final double MAX_PLANE_TILT = Math.toRadians(35.0D);
    private static final int MIN_ROLL_WAIT_TICKS = 80;
    private static final int MAX_ROLL_WAIT_TICKS = 240;
    private static final int MIN_ROLL_DURATION_TICKS = 12;
    private static final int MAX_ROLL_DURATION_TICKS = 24;
    private static final int MIN_ROLL_HOLD_TICKS = 6;
    private static final int MAX_ROLL_HOLD_TICKS = 16;
    private static final double MIN_ROLL_ANGLE = Math.toRadians(12.0D);
    private static final double MAX_ROLL_ANGLE = Math.toRadians(38.0D);
    private static final double MAX_ATTACK_FIRE_ALIGNMENT_DOT = Math.cos(Math.toRadians(3));
    // Physical aiming retains a practical cone; returning uses the looser completion tolerance.
    private static final double RETURN_ALIGNMENT_DOT = 0.95D;
    private static final double ATTACK_RETURN_BLEND_PER_TICK = 1.0D / 20.0D;
    private static final double EPSILON = 1.0E-8D;

    private double orbitRadius = 64.0D;
    private boolean largeShipMode;
    private static final double LARGE_SHIP_CRUISE_PITCH = Math.toRadians(8);
    private static final double LARGE_SHIP_COMBAT_PITCH = Math.toRadians(16);
    private double normalSpeed = 8.0D / 3.6D;
    private double maxSpeed = 8.0D / 3.6D;
    private double guidanceSpeedLimit = 8.0D;
    private boolean pursuing;
    private double maxAcceleration = DEFAULT_MAX_ACCELERATION;
    private int xirAccelerationRevision;
    private boolean xirAccelerationChecked;
    // Configured design count is persistent; damage or unlinking must never lower its denominator.
    private int maxEnemyThrusters = 1;
    private final List<EnemyThrusterBlockEntity> activeEnemyThrusters = new ArrayList<>();
    private final Vector3d propulsionVisualImpulse = new Vector3d();
    private final Vector3d propulsionVisualTorque = new Vector3d();
    private EnemyAiSettings aiSettings = EnemyAiSettings.DEFAULT;
    private final EnemyAttackCadence attackCadence = new EnemyAttackCadence();
    private final EnemySkillRuntime skillRuntime = new EnemySkillRuntime(EnemyAiSettings.DEFAULT.energyCapacity());
    private @Nullable EnemyBackstabManeuver backstabManeuver;
    // Only the initial rear approach has a five-second deadline; heading/pilot changes never restart it.
    private long backstabApproachDeadline = -1;
    private @Nullable EnemyTacticalManeuver tacticalManeuver;
    // Retain the escape reference after flying outside the ordinary target-search radius.
    private @Nullable UUID escapingPlayer;
    private final Vector3d escapePlayerPosition = new Vector3d();
    private @Nullable EnemyRearAttackWindow rearAttackWindow;
    private long sustainedAttackEndTick = -1;
    private @Nullable EnemyCloseCounterattack closeCounterattack;
    private double rearAttackRequiredAlignment = MAX_ATTACK_FIRE_ALIGNMENT_DOT;
    private @Nullable UUID travelDirectionShip;
    private @Nullable UUID rearReferenceShip;
    private @Nullable UUID rearReferencePlayer;
    private @Nullable UUID maneuverReferencePlayer;
    private final Vector3d lastShipTravelDirection = new Vector3d(0, 0, 1);

    private int targetScanCooldown;
    private @Nullable Target target;
    private final Vector3d orbitRadial = new Vector3d(1.0D, 0.0D, 0.0D);
    private final Vector3d orbitNormal = new Vector3d(0.0D, 1.0D, 0.0D);
    private double orbitCycleAngle;
    private double orbitCycleLength = FULL_ORBIT_RADIANS;
    private boolean planeTransitionActive;
    private double planeTransitionAngle;
    private boolean orbitPathInitialized;
    private int rollStage;
    private int rollTicksRemaining;
    private int rollDurationTicks;
    private int rollHoldTicks;
    private int rollReturnTicks;
    private int rollWaitAfterCycle;
    private double rollStartAngle;
    private double rollTargetAngle;
    private double currentRollAngle;
    private double previousRollAngle;
    private AttackPhase attackPhase = AttackPhase.ORBITING;
    private @Nullable EnemyAttackRun attackRun;
    private boolean collisionAvoidanceActive;
    private boolean attackVolleyStarted;
    private final java.util.Set<BlockPos> committedAutocannons = new java.util.HashSet<>();
    private double attackAimBlend;
    private final Random orbitRandom;

    public EnemyCoreBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.orbitRandom = new Random(pos.asLong());
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        long performanceStart = com.kodu16.vsie.foundation.ServerPerformanceDiagnostics.start();
        propulsionVisualImpulse.zero();
        propulsionVisualTorque.zero();
        activeEnemyThrusters.clear();
        // A finally block covers early exits, including absent targets and invalid physics.
        diagnosticShip = null;
        diagnosticTargetMotion = null;
        diagnosticObstacle = null;
        diagnosticLinkedWeapons = diagnosticConfiguredWeapons = diagnosticReadyWeapons = diagnosticObstacleCount = 0;
        diagnosticVelocity.zero();
        diagnosticRequestedVelocity.zero();
        diagnosticNextVelocity.zero();
        diagnosticHalfSize.zero();
        diagnosticAimDot = Double.NaN;
        diagnosticMovement = "WAITING";
        diagnosticFiring = "NOT_EVALUATED";
        try {
            tickWithDiagnostics(serverLevel);
        } finally {
            updateEnemyThrusterVisuals(diagnosticShip);
            logAiStateTransition(serverLevel);
            com.kodu16.vsie.foundation.ServerPerformanceDiagnostics.record(
                    serverLevel, "enemy_ai", performanceStart, worldPosition, diagnosticObstacleCount);
        }
    }

    private void tickWithDiagnostics(ServerLevel serverLevel) {
        SubLevel containing = ServerShipUtils.getSubLevelAtBlockPos(serverLevel, worldPosition);
        if (!(containing instanceof ServerSubLevel ownShip) || ownShip.isRemoved()) {
            massChanges.reset();
            diagnosticMovement = "NO_HOST";
            diagnosticReason = "HOST_SUBLEVEL_MISSING";
            target = null;
            resetAttackState();
            return;
        }

        upgradeFleetAcceleration(ownShip);
        diagnosticShip = ownShip;
        // Do not scan, force-load, recharge, avoid collisions or compensate gravity after destruction.
        if (spawnerDestroyed || com.kodu16.vsie.integration.spawner.SpawnerDestructionCompat.isDestroyed(ownShip)) {
            markSpawnerDestroyed();
            diagnosticMovement = "DESTROYED";
            diagnosticReason = "SPAWNER_SHIP_DESTROYED";
            diagnosticFiring = "DESTROYED";
            return;
        }
        publishMassChange(serverLevel, ownShip);
        refreshEnemyThrusters(serverLevel, ownShip);
        // Retain the current host continuously, including after plot splits and dimension transfers.
        ControllerSubLevelPolicy.ensureForceLoaded(ownShip);
        var planetFacing=getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        if (com.kodu16.vsie.integration.deepspace.PlanetExclusion.enforce(ownShip,
                new Vector3d(planetFacing.getStepX(),0,planetFacing.getStepZ()))) {
            resetAttackState();
            diagnosticMovement="PLANET_ESCAPE";
            diagnosticReason="PLANET_100_BLOCK_EXCLUSION";
            return;
        }
        // Regen and deadlines advance once per server tick, even when no target can be found.
        EnemySkill previousSkill = skillRuntime.active();
        double previousEnergy = skillRuntime.energy();
        skillRuntime.tick(aiSettings);
        attackCadence.tick();
        if (previousSkill != null && skillRuntime.active() == null) resetAttackState();
        // Finish the five-second window even when the preparation timeout still has time remaining.
        if (skillRuntime.active() == EnemySkill.CLOSE_COUNTERATTACK && closeCounterattack != null
                && closeCounterattack.finished(serverLevel.getGameTime())) resetAttackState();
        if (previousEnergy != skillRuntime.energy()) setChanged();
        if (skillRuntime.active() == EnemySkill.ESCAPE) {
            applyEscapeGuidance(serverLevel, ownShip);
            return;
        }
        updateTarget(serverLevel, ownShip);
        Target activeTarget = target;
        if (activeTarget == null) {
            diagnosticMovement = "IDLE";
            diagnosticReason = "NO_HOSTILE_TARGET";
            diagnosticFiring = "NO_TARGET";
            resetAttackState();
            applyIdleAvoidance(serverLevel, ownShip);
            return;
        }

        TargetMotion targetMotion = resolveTargetMotion(serverLevel, ownShip, activeTarget);
        if (targetMotion == null) {
            diagnosticMovement = "IDLE";
            diagnosticReason = "TARGET_BECAME_INVALID";
            diagnosticFiring = "INVALID_TARGET";
            target = null;
            targetScanCooldown = 0;
            resetAttackState();
            applyIdleAvoidance(serverLevel, ownShip);
            return;
        }
        diagnosticTargetMotion = targetMotion;
        // Reuse the same live orbit radius for arrival checks and navigation without another nearby-ship scan.
        double effectiveOrbitRadius = calculateEffectiveOrbitRadius(serverLevel, ownShip);
        enforceBackstabApproachDeadline(serverLevel, ownShip, targetMotion, effectiveOrbitRadius);
        AttackWeapons attackWeapons = collectAttackWeapons(serverLevel);
        applyOrbitGuidance(
                serverLevel,
                ownShip,
                targetMotion,
                attackWeapons,
                effectiveOrbitRadius
        );
    }

    private void enforceBackstabApproachDeadline(ServerLevel serverLevel, ServerSubLevel ship, TargetMotion motion,
                                                 double effectiveOrbitRadius) {
        if (skillRuntime.active() != EnemySkill.BACKSTAB || backstabApproachDeadline < 0) return;
        Vec3 center = ServerShipUtils.getCenterOfMassWorld(ship);
        if (backstabManeuver != null && center != null) {
            // Check the live rear destination before cancelling on the exact deadline tick.
            backstabManeuver.retarget(toVector(motion.view.lookDirection));
            if (backstabManeuver.ready(toVector(motion.view.position), toVector(center),
                    toVector(motion.view.lookDirection), effectiveOrbitRadius)) {
                backstabApproachDeadline = -1;
                return;
            }
        }
        if (serverLevel.getGameTime() >= backstabApproachDeadline) {
            skillRuntime.cancelFailedFlankApproach();
            resetAttackState();
            setChanged();
        }
    }

    private void publishMassChange(ServerLevel serverLevel, ServerSubLevel ship) {
        EnemyMassChangeBroadcast.watch(serverLevel, ship, worldPosition);
    }

    private void updateTarget(ServerLevel level, ServerSubLevel ownShip) {
        // Empty searches share the same cadence; never walk the whole dimension every tick.
        if (targetScanCooldown-- > 0) return;
        targetScanCooldown = TARGET_SCAN_INTERVAL_TICKS;
        ServerPlayer owner = com.kodu16.vsie.integration.spawner.SpawnerEnemyTarget.find(level, ownShip);
        spawnerCombatTarget = owner == null ? null : owner.getUUID();
        spawnerCombatShip = null;
        if (owner != null) {
            SubLevel carrier = ServerShipUtils.getSubLevelAtBlockPos(level, owner.blockPosition());
            if (carrier != null && carrier != ownShip) spawnerCombatShip = carrier.getUniqueId();
            else {
                // Check only loaded hulls. Resolving every archived ship here would force unrelated ships to load.
                var container = SubLevelContainer.getContainer(level);
                Vec3 worldOwner = ServerShipUtils.entityWorldPosition(owner);
                if (container != null) for (ServerSubLevel candidate : container.getAllSubLevels()) {
                    if (candidate != ownShip && !candidate.isRemoved() && isInsideShipBounds(worldOwner, candidate)) {
                        spawnerCombatShip = candidate.getUniqueId();
                        break;
                    }
                }
            }
        }
        // Persist only changes so Spawner can clear this NPC when its exact player carrier enters a planet buffer.
        var planetData=ownShip.getUserDataTag()==null ? new CompoundTag() : ownShip.getUserDataTag().copy();
        java.util.UUID previousCarrier=planetData.hasUUID("vsie:locked_player_ship")
                ? planetData.getUUID("vsie:locked_player_ship") : null;
        if (!Objects.equals(previousCarrier,spawnerCombatShip)) {
            if (spawnerCombatShip==null) planetData.remove("vsie:locked_player_ship");
            else planetData.putUUID("vsie:locked_player_ship",spawnerCombatShip);
            ownShip.setUserDataTag(planetData);
        }
        Target nextTarget = findNearestHostileTarget(level, ownShip);
        if (!Objects.equals(target, nextTarget)) {
            pursuing = false;
            resetAttackState();
            target = nextTarget;
            if (nextTarget != null) resetOrbitPath();
        }
    }

    private @Nullable Target findNearestHostileTarget(ServerLevel level, ServerSubLevel ownShip) {
        Vec3 center = ServerShipUtils.getStructureCenterWorld(ownShip);
        if (center == null) return null;
        Target nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        // ServerLevel.players() is dimension-local; no radius or offline-player lookup is involved.
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isRemoved() || player.isSpectator()
                    || isInsideShipBounds(ServerShipUtils.entityWorldPosition(player), ownShip)
                    || !isHostilePlayer(player))
                continue;
            double distance = ServerShipUtils.entityWorldPosition(player).distanceToSqr(center);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = new Target(TargetType.PLAYER, player.getUUID());
            }
        }
        // The index belongs to this ServerLevel's own save storage, including its unloaded ships.
        for (var ship : EnemyTargetIndex.get(level).entries()) {
            if (ship.id().equals(ownShip.getUniqueId())
                    || !isHostileShip(ship.id(), ship.name())) continue;
            double distance = ship.center().distanceToSqr(center);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = new Target(TargetType.SHIP, ship.id());
            }
        }
        return nearest;
    }

    private boolean isHostilePlayer(ServerPlayer player) {
        // A natural encounter's designated player is a combat target even without an IFF name prefix.
        return player.getUUID().equals(spawnerCombatTarget)
                || ScanNearByShips.getPriority(getEnemyPattern(), getAllyPattern(), player.getGameProfile().getName()) == 1;
    }

    private boolean isHostileShip(UUID id, String name) {
        return id.equals(spawnerCombatShip)
                || ScanNearByShips.getPriority(getEnemyPattern(), getAllyPattern(), name) == 1;
    }

    private @Nullable TargetMotion resolveTargetMotion(ServerLevel level, ServerSubLevel ownShip, Target selected) {
        if (selected.type == TargetType.PLAYER) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(selected.id);
            if (player == null || player.serverLevel() != level || !player.isAlive() || player.isSpectator()
                    || isInsideShipBounds(ServerShipUtils.entityWorldPosition(player), ownShip)
                    || !isHostilePlayer(player)) {
                return null;
            }
            // Function: Minecraft player motion is per tick, while Sable rigid-body velocity is expressed per second.
            return new TargetMotion(
                    ServerShipUtils.entityWorldPosition(player),
                    ServerShipUtils.entityWorldEyePosition(player),
                    ServerShipUtils.entityWorldVelocity(player),
                    new TargetView(ServerShipUtils.entityWorldPosition(player), ServerShipUtils.entityWorldEyePosition(player),
                            player.getLookAngle(), player.getUUID())
            );
        }

        EnemyTargetIndex targetIndex = EnemyTargetIndex.get(level);
        ServerSubLevel targetShip = targetIndex.resolve(selected.id);
        if (targetShip == null) {
            // Keep a selected saved position while its native plot/physics finishes loading.
            var stored = targetIndex.entry(selected.id);
            if (stored == null || !isHostileShip(selected.id, stored.name())) return null;
            return new TargetMotion(stored.center(), stored.center(), Vec3.ZERO,
                    new TargetView(stored.center(), stored.center(), stored.forward(), null));
        }
        if (targetShip.getLevel() != level
                || targetShip == ownShip || targetShip.isRemoved()
                || !isHostileShip(targetShip.getUniqueId(), targetShip.getName())) {
            return null;
        }
        Vec3 center = ServerShipUtils.getStructureCenterWorld(targetShip);
        RigidBodyHandle handle = RigidBodyHandle.of(targetShip);
        if (center == null) return null;
        // A newly loaded distant target can be pursued before its rigid body is ready.
        if (handle == null || !handle.isValid()) {
            Vector3d forward = targetShip.logicalPose().orientation().transform(new Vector3d(0, 0, 1));
            return new TargetMotion(center, center, Vec3.ZERO,
                    new TargetView(center, center, new Vec3(forward.x, forward.y, forward.z), null));
        }
        Vector3d velocity = handle.getLinearVelocity(new Vector3d());
        return isFinite(velocity)
                ? new TargetMotion(center, center, new Vec3(velocity.x, velocity.y, velocity.z), resolveShipRearView(level, targetShip, center, velocity))
                : null;
    }

    private TargetView resolveShipRearView(ServerLevel level, ServerSubLevel ship, Vec3 center, Vector3d velocity) {
        // Occupants override travel direction; seated players have priority over other players in the world bounds.
        List<ServerPlayer> occupants = level.players().stream()
                .filter(player -> player.isAlive() && !player.isRemoved() && !player.isSpectator())
                .filter(player -> isInsideShipBounds(player.position(), ship))
                .toList();
        ServerPlayer previous = Objects.equals(rearReferenceShip, ship.getUniqueId()) && rearReferencePlayer != null
                ? level.getServer().getPlayerList().getPlayer(rearReferencePlayer) : null;
        ServerPlayer chosen = EnemyRearTargetSelector.choose(occupants,
                player -> player.getVehicle() instanceof ControlSeatMountEntity, previous, orbitRandom);
        rearReferenceShip = ship.getUniqueId();
        rearReferencePlayer = chosen == null ? null : chosen.getUUID();
        // Track travel even while occupied, so a newly empty stationary ship retains its latest heading.
        Vector3d fallback = Objects.equals(travelDirectionShip, ship.getUniqueId())
                ? new Vector3d(lastShipTravelDirection)
                : ship.logicalPose().orientation().transform(new Vector3d(0, 0, 1));
        Vector3d forward = EnemyBackstabManeuver.shipTravelDirection(velocity, fallback);
        travelDirectionShip = ship.getUniqueId();
        lastShipTravelDirection.set(forward);
        if (chosen != null) {
            return new TargetView(chosen.position(), chosen.getEyePosition(), chosen.getLookAngle(), chosen.getUUID());
        }
        return new TargetView(center, center, new Vec3(forward.x, forward.y, forward.z), null);
    }

    private void resetOrbitPath() {
        orbitPathInitialized = false;
        orbitCycleAngle = 0.0D;
        orbitCycleLength = FULL_ORBIT_RADIANS;
        planeTransitionActive = false;
        planeTransitionAngle = 0.0D;
        rollStage = 0;
        rollTicksRemaining = randomTicks(MIN_ROLL_WAIT_TICKS, MAX_ROLL_WAIT_TICKS);
        currentRollAngle = 0.0D;
        previousRollAngle = 0.0D;
    }

    private void applyOrbitGuidance(
            ServerLevel serverLevel,
            ServerSubLevel ship,
            TargetMotion targetMotion,
            AttackWeapons attackWeapons,
            double effectiveOrbitRadius
    ) {
        // Scale local guidance inputs, keeping the saved design values unchanged.
        double scale = getPropulsionScale();
        double normalSpeed = this.normalSpeed * scale;
        double maxSpeed = this.maxSpeed * scale;
        double maxAcceleration = this.maxAcceleration * scale;
        MassData massData = ship.getMassTracker();
        RigidBodyHandle handle = RigidBodyHandle.of(ship);
        Vec3 shipCenter = ServerShipUtils.getCenterOfMassWorld(ship);
        if (massData == null || massData.isInvalid() || shipCenter == null || handle == null || !handle.isValid()) {
            diagnosticMovement = "PHYSICS_UNAVAILABLE";
            diagnosticReason = "INVALID_MASS_CENTER_OR_HANDLE";
            return;
        }

        double mass = massData.getMass();
        Matrix3dc inertia = massData.getInertiaTensor();
        Vector3d velocity = handle.getLinearVelocity(new Vector3d());
        Vector3d omega = handle.getAngularVelocity(new Vector3d());
        if (!Double.isFinite(mass) || mass <= EPSILON || inertia == null || !isFinite(velocity) || !isFinite(omega)) {
            diagnosticMovement = "PHYSICS_UNAVAILABLE";
            diagnosticReason = "NONFINITE_OR_MISSING_PHYSICS";
            return;
        }

        diagnosticVelocity.set(velocity);
        Vector3d targetCenter = toVector(targetMotion.position);
        if (!orbitPathInitialized) {
            initializeOrbitPath(toVector(shipCenter).sub(targetCenter), getCurrentWorldForward(ship));
        }

        // Retreats must not trigger a pursuit boost merely because they are increasing separation.
        pursuing = attackPhase != AttackPhase.RETURNING && EnemyPursuitSpeed.requiresPursuit(
                toVector(shipCenter).distance(targetCenter), effectiveOrbitRadius, pursuing);
        double speedLimit = EnemyPursuitSpeed.speedLimit(normalSpeed, maxSpeed, pursuing);
        guidanceSpeedLimit = speedLimit;
        // Slow the orbit when its centripetal demand alone would exceed the acceleration budget.
        double pathSpeed = Math.min(normalSpeed, Math.sqrt(maxAcceleration * effectiveOrbitRadius));
        double angularSpeed = pathSpeed / effectiveOrbitRadius;
        if (!largeShipMode) updateRoll();
        boolean activeBurst = attackVolleyStarted && attackWeapons.hasActiveAutocannonBurst;
        if (skillRuntime.active() == null) backstabManeuver = null;
        boolean hasTargetView = targetMotion.view.lookDirection.lengthSqr() > EPSILON;
        boolean weaponReady = !attackWeapons.allReadyCannons.isEmpty() || !attackWeapons.allReadyAutocannons.isEmpty();
        var counterConfig = aiSettings.skill(EnemySkill.CLOSE_COUNTERATTACK);
        boolean closeThreat = counterConfig.enabled() && counterConfig.frequencyPercent() > 0
                && skillRuntime.energy() >= counterConfig.energyCost()
                && EnemyCloseCounterattack.canTrigger(toVector(shipCenter).distance(targetCenter), orbitRadius);
        // A configured close-range response may roll during an ordinary burst; the one-second limiter still applies.
        boolean deferSkillForVolley = (attackVolleyStarted || attackWeapons.hasActiveAutocannonBurst)
                && !skillRuntime.isDecisionOverdue() && !closeThreat;
        if (EnemyCombatPolicy.canTrySkill(hasTargetView, skillRuntime.active() != null, deferSkillForVolley)) {
            EnemySkill started = skillRuntime.tryStart(aiSettings,
                    skill -> (skill.category() != EnemySkill.Category.ATTACK || weaponReady)
                            && (!skill.isFlankAttack() || hasTargetView)
                            && (skill != EnemySkill.CLOSE_COUNTERATTACK || closeThreat)
                            && (skill != EnemySkill.ESCAPE || nearestEscapePlayer(serverLevel, ship, targetMotion) != null),
                    orbitRandom);
            if (started == EnemySkill.ESCAPE) {
                // Spawner measures despawn distance from its owner, which may differ from the combat target.
                ServerPlayer player = com.kodu16.vsie.integration.spawner.SpawnerEnemyTarget.find(serverLevel, ship);
                if (player == null) player = nearestEscapePlayer(serverLevel, ship, targetMotion);
                if (player != null) {
                    escapingPlayer = player.getUUID();
                    escapePlayerPosition.set(toVector(player.position()));
                    target = new Target(TargetType.PLAYER, escapingPlayer);
                    pursuing = false;
                    attackRun = null;
                    tacticalManeuver = null;
                    stopLinkedSkillBursts();
                    setChanged();
                    applyEscapeGuidance(serverLevel, ship);
                    return;
                }
                skillRuntime.finish();
                started = null;
            }
            if (started != null) {
                committedAutocannons.clear();
                // Each paid skill starts a fresh maneuver and suppresses the ordinary volley.
                attackRun = null;
                tacticalManeuver = started.category() != EnemySkill.Category.MANEUVER ? null
                        : new EnemyTacticalManeuver(toVector(shipCenter),
                                targetCenter.sub(toVector(shipCenter), new Vector3d()), orbitRandom.nextBoolean());
                // Preparation is bounded by the skill timeout. The firing deadline starts once a shot is possible.
                sustainedAttackEndTick = -1;
                closeCounterattack = started == EnemySkill.CLOSE_COUNTERATTACK ? new EnemyCloseCounterattack() : null;
                attackPhase = AttackPhase.ORBITING;
                attackAimBlend = 0;
                attackVolleyStarted = false;
                setChanged();
            }
            if (started != null && started.isFlankAttack()) {
                backstabApproachDeadline = started == EnemySkill.BACKSTAB
                        ? serverLevel.getGameTime() + EnemyBackstabManeuver.APPROACH_TIMEOUT_TICKS : -1;
                backstabManeuver = new EnemyBackstabManeuver(toVector(targetMotion.view.lookDirection),
                        toVector(shipCenter).sub(toVector(targetMotion.view.position)), started == EnemySkill.FRONTAL_ATTACK);
                maneuverReferencePlayer = targetMotion.view.playerId;
                rearAttackWindow = started == EnemySkill.FRONTAL_ATTACK
                        ? new EnemyRearAttackWindow(140, false, true) : new EnemyRearAttackWindow();
                skillRuntime.allowExecutionTicks(EnemyBackstabManeuver.timeBudgetTicks(effectiveOrbitRadius, normalSpeed));
                attackPhase = AttackPhase.ORBITING;
                attackAimBlend = 0;
                attackVolleyStarted = false;
                setChanged();
            }
        }
        boolean sustainedActive = skillRuntime.active() == EnemySkill.SUSTAINED_ATTACK;
        boolean counterattackActive = skillRuntime.active() == EnemySkill.CLOSE_COUNTERATTACK && closeCounterattack != null;
        boolean independentAim = sustainedActive || counterattackActive;
        boolean frontAttackActive = skillRuntime.active() == EnemySkill.FRONTAL_ATTACK;
        boolean backstabActive = skillRuntime.active() != null && skillRuntime.active().isFlankAttack() && backstabManeuver != null;
        boolean tacticalActive = skillRuntime.active() != null && tacticalManeuver != null;
        if (backstabActive) {
            targetCenter.set(toVector(targetMotion.view.position));
            if (!Objects.equals(maneuverReferencePlayer, targetMotion.view.playerId)) {
                // A pilot entering/leaving changes the reference; rebuild its approach without extending the firing deadline.
                backstabManeuver = new EnemyBackstabManeuver(toVector(targetMotion.view.lookDirection),
                        toVector(shipCenter).sub(targetCenter), frontAttackActive);
                maneuverReferencePlayer = targetMotion.view.playerId;
            } else {
                // Navigation and the live firing gate must use the same current player view or ship heading.
                backstabManeuver.retarget(toVector(targetMotion.view.lookDirection));
            }
        }
        boolean behindPlayer = !backstabActive || backstabManeuver.isOnAttackSide(
                targetCenter, toVector(shipCenter), toVector(targetMotion.view.lookDirection));
        boolean movingForSkill = backstabActive && !attackVolleyStarted
                && !backstabManeuver.ready(targetCenter, toVector(shipCenter),
                        toVector(targetMotion.view.lookDirection), effectiveOrbitRadius);
        // An already-valid rear position on the activation tick also completes the approach deadline.
        if (backstabActive && !frontAttackActive && !movingForSkill) backstabApproachDeadline = -1;
        if (movingForSkill && skillRuntime.active() == EnemySkill.BACKSTAB) {
            // Rear approaches use pursuit speed and the same configured linear acceleration ceiling as orbiting.
            speedLimit = maxSpeed;
            guidanceSpeedLimit = speedLimit;
        }
        if (movingForSkill) {
            // Recheck distance even while aiming so a moving rear waypoint cannot leave us firing from a stale position.
            attackPhase = AttackPhase.ORBITING;
            attackAimBlend = 0;
        }
        // Weapon cooldowns do not end the rear-attack window; keep aiming until its fixed deadline.
        if (independentAim) {
            // Keep ordinary translation while turning; close counterattack adds its timed retreat after alignment.
            attackPhase = AttackPhase.ORBITING;
            attackAimBlend = 0;
        } else updateAttackState(EnemyCombatPolicy.canAim(attackWeapons.hasLinkedWeapons, activeBurst,
                backstabActive || tacticalActive, movingForSkill || tacticalActive),
                backstabActive || skillRuntime.prefersOrdinaryAttack()
                        && attackCadence.canBeginAttack(diagnosticReadyWeapons > 0));
        Vector3d currentForward = getCurrentWorldAttackForward(ship);
        Vector3d attackDirection = toVector(backstabActive ? targetMotion.view.aimPosition : targetMotion.aimPosition)
                .sub(toVector(ServerShipUtils.getBlockCenterWorld(ship, worldPosition)));
        if (!isFinite(attackDirection) || attackDirection.lengthSquared() < EPSILON) {
            attackDirection.set(currentForward);
        } else {
            attackDirection.normalize();
        }

        double requiredAttackAlignment = calculateAttackFireAlignment(effectiveOrbitRadius);
        boolean facingTarget = currentForward.dot(attackDirection) >= requiredAttackAlignment;
        boolean counterattackRetreat = counterattackActive && closeCounterattack.retreating(serverLevel.getGameTime());
        if (counterattackRetreat) {
            // Retreat uses the propulsion-scaled maximum, independently of ordinary pursuit detection.
            speedLimit = maxSpeed;
            guidanceSpeedLimit = speedLimit;
        }
        Vector3d ownHalfSize = collisionHalfSize(ship, toVector(shipCenter), omega);
        if (!independentAim && !backstabActive && !tacticalActive && attackPhase == AttackPhase.AIMING) {
            double distance = toVector(shipCenter).distance(targetCenter);
            double clearance = targetClearance(serverLevel, targetMotion, ownHalfSize.length());
            // Following a moving target while turning must not consume the forward attack's travel budget.
            if (attackRun == null && (facingTarget || distance <= clearance))
                attackRun = new EnemyAttackRun(toVector(shipCenter), distance, clearance);
            if (attackRun != null && attackRun.shouldRetreat(toVector(shipCenter), distance))
                beginAttackRetreat("HALF_DISTANCE_OR_CLEARANCE_REACHED");
        }
        boolean directAttackActive = !independentAim && attackPhase == AttackPhase.AIMING;
        boolean retreating = attackRun != null && attackPhase == AttackPhase.RETURNING;
        // After clearing the target, blend velocity back into the orbit before releasing combat response limits.
        boolean outwardRetreat = retreating && toVector(shipCenter).distance(targetCenter) < effectiveOrbitRadius * 0.9;
        diagnosticMovement = tacticalActive ? skillRuntime.active().name()
                : counterattackActive ? counterattackRetreat ? "COUNTERATTACK_RETREAT" : "CLOSE_COUNTERATTACK"
                : sustainedActive ? "SUSTAINED_ATTACK" : movingForSkill ? frontAttackActive ? "FRONTAL_APPROACH" : "BACKSTAB_APPROACH"
                : backstabActive ? frontAttackActive ? "FRONTAL_HOLD" : "BACKSTAB_HOLD"
                : outwardRetreat ? "NORMAL_RETREAT" : directAttackActive ? "NORMAL_APPROACH"
                : attackPhase == AttackPhase.RETURNING ? "RETURN_TO_ORBIT" : "ORBITING";
        diagnosticReason = retreating ? diagnosticRetreatCause : skillRuntime.requiresOrdinaryAttack()
                ? "FALLBACK_AFTER_BACKSTAB_TIMEOUT" : diagnosticMovement;
        diagnosticHalfSize.set(ownHalfSize);
        if (!directAttackActive) {
            advanceOrbitPath(angularSpeed * PHYSICS_STEP_SECONDS);
        }
        Vector3d radial = new Vector3d(orbitRadial);
        Vector3d tangent = orbitNormal.cross(radial, new Vector3d()).normalize();
        Vector3d desiredVelocity;
        if (counterattackRetreat) {
            // Fly directly away at maximum world speed while keeping the nose trained on the enemy.
            Vector3d away = toVector(shipCenter).sub(targetCenter);
            if (away.lengthSquared() < EPSILON) away.set(attackDirection).negate();
            desiredVelocity = away.normalize().mul(speedLimit);
        } else if (tacticalActive) {
            desiredVelocity = tacticalManeuver.desiredVelocity(skillRuntime.active(), toVector(shipCenter), speedLimit);
        } else if (movingForSkill) {
            Vector3d waypoint = backstabManeuver.waypoint(targetCenter, toVector(shipCenter), effectiveOrbitRadius);
            Vector3d approach = EnemyBackstabManeuver.approachVelocity(waypoint, toVector(shipCenter),
                    effectiveOrbitRadius, speedLimit);
            desiredVelocity = toVector(targetMotion.velocity).add(approach);
        } else if (backstabActive) {
            // Hold the rear firing position instead of charging through the player during the three-second window.
            Vector3d rear = backstabManeuver.rearPosition(targetCenter, effectiveOrbitRadius);
            Vector3d correction = EnemyBackstabManeuver.approachVelocity(rear, toVector(shipCenter),
                    effectiveOrbitRadius, speedLimit);
            desiredVelocity = toVector(targetMotion.velocity).add(correction);
        } else if (outwardRetreat) {
            // Turn outward at half distance and keep separating until the normal orbit is reached.
            Vector3d away = toVector(shipCenter).sub(targetCenter);
            if (away.lengthSquared() < EPSILON) away.set(radial);
            away.normalize();
            desiredVelocity = new Vector3d(away).mul(speedLimit).fma(speedLimit * 0.35, tangent);
        } else if (directAttackActive) {
            // Turn toward the target before spending the finite half-distance approach budget.
            desiredVelocity = EnemyAttackRun.approachVelocity(toVector(targetMotion.velocity), attackDirection,
                    speedLimit, facingTarget);
        } else {
            Vector3d desiredPosition = new Vector3d(targetCenter).fma(effectiveOrbitRadius, radial);
            Vector3d positionError = desiredPosition.sub(toVector(shipCenter), new Vector3d());
            desiredVelocity = toVector(targetMotion.velocity).fma(pathSpeed, tangent);
            double maxPositionCorrection = Math.max(speedLimit * (pursuing ? 1 : MAX_POSITION_CORRECTION_FACTOR), 2.0D);
            // Close a distant target at pursuit speed; keep the normal orbit correction gentle.
            Vector3d positionCorrection = clampLength(positionError.mul(pursuing ? 0.8 : POSITION_GAIN), maxPositionCorrection);
            desiredVelocity.add(positionCorrection);
            if (largeShipMode) {
                // Follow the target's altitude gently while keeping the orbit itself in the XZ plane.
                double climbLimit = Math.min(12.0D, speedLimit * .18D);
                desiredVelocity.y = Math.clamp(targetMotion.velocity.y
                        + (targetCenter.y - shipCenter.y) * .15D, -climbLimit, climbLimit);
            }
        }
        diagnosticRequestedVelocity.set(desiredVelocity);
        List<EnemyCollisionAvoidance.Obstacle> obstacles = collectCollisionObstacles(serverLevel, ship, shipCenter, ownHalfSize);
        diagnosticObstacleCount = obstacles.size();
        Vector3d safeDesired = EnemyCollisionAvoidance.steer(toVector(shipCenter), desiredVelocity, ownHalfSize, obstacles, speedLimit);
        // Compare capped velocities so ordinary world-speed limiting alone is not mistaken for an obstacle.
        collisionAvoidanceActive = com.kodu16.vsie.config.EnemyAiServerConfig.avoidanceEnabled()
                && safeDesired.distanceSquared(clampLength(new Vector3d(desiredVelocity), speedLimit)) > EPSILON;
        if (collisionAvoidanceActive) {
            diagnosticObstacle = EnemyCollisionAvoidance.firstThreat(toVector(shipCenter),
                    clampLength(new Vector3d(desiredVelocity), speedLimit), ownHalfSize, obstacles);
            diagnosticReason = "DESIRED_VELOCITY_BLOCKED";
        }
        desiredVelocity = safeDesired;
        if (collisionAvoidanceActive && directAttackActive && !backstabActive && !tacticalActive) {
            beginAttackRetreat("COLLISION_ON_DESIRED_COURSE");
            directAttackActive = false;
        }
        Vector3d normalForward = selectVelocityForward(velocity, desiredVelocity, tangent);
        if (attackPhase == AttackPhase.RETURNING || collisionAvoidanceActive) normalForward.set(desiredVelocity.lengthSquared() > EPSILON
                ? new Vector3d(desiredVelocity).normalize() : radial);
        if (!independentAim && !backstabActive && !tacticalActive && !directAttackActive && !outwardRetreat && !collisionAvoidanceActive) {
            // Steer the nose toward the planned course, then drive along the core; safety still rechecks the actual next velocity.
            Vector3d forward = getCurrentWorldForward(ship);
            desiredVelocity = largeShipMode
                    ? EnemyCoreMotionLimits.horizontalFlightVelocity(forward, desiredVelocity, speedLimit)
                    : EnemyCoreMotionLimits.forwardFlightVelocity(forward, desiredVelocity, speedLimit);
            diagnosticRequestedVelocity.set(desiredVelocity);
        }

        // Skills bypass gentle cruise response; the final propulsion stage applies the shared linear ceiling.
        boolean accelerationUnlocked = independentAim || backstabActive || tacticalActive;
        // Clamp after target velocity and all position/orbit corrections have been combined.
        Vector3d deltaVelocity = EnemyCoreMotionLimits.velocityChange(
                velocity, desiredVelocity, speedLimit, maxAcceleration, PHYSICS_STEP_SECONDS,
                accelerationUnlocked || directAttackActive || attackPhase == AttackPhase.RETURNING);
        // Recheck avoidance after steering before applying the same active-skill exemption to the final impulse.
        Vector3d nextVelocity = new Vector3d(velocity).add(deltaVelocity);
        Vector3d safeNext = EnemyCollisionAvoidance.steer(toVector(shipCenter), nextVelocity, ownHalfSize, obstacles, speedLimit);
        if (com.kodu16.vsie.config.EnemyAiServerConfig.avoidanceEnabled() && safeNext.distanceSquared(nextVelocity) > EPSILON) {
            diagnosticObstacle = EnemyCollisionAvoidance.firstThreat(toVector(shipCenter), nextVelocity, ownHalfSize, obstacles);
            diagnosticReason = "SMOOTHED_VELOCITY_BLOCKED";
            collisionAvoidanceActive = true;
            if (directAttackActive && !backstabActive && !tacticalActive) {
                beginAttackRetreat("COLLISION_AFTER_VELOCITY_SMOOTHING");
                directAttackActive = false;
            }
        }
        if (collisionAvoidanceActive && safeNext.lengthSquared() > EPSILON) normalForward.set(safeNext).normalize();
        if (largeShipMode) normalForward.set(EnemyCoreMotionLimits.limitedPitch(
                normalForward, getCurrentWorldForward(ship), LARGE_SHIP_CRUISE_PITCH));
        deltaVelocity = EnemyPropulsion.boundedDelta(velocity, safeNext, speedLimit,
                maxAcceleration, PHYSICS_STEP_SECONDS, accelerationUnlocked);
        safeNext.set(velocity).add(deltaVelocity);
        diagnosticNextVelocity.set(safeNext);
        if (collisionAvoidanceActive) diagnosticMovement = "AVOIDING_COLLISION";
        Vector3d worldImpulse = deltaVelocity.mul(mass);
        addGravityCompensation(ship, mass, worldImpulse);

        double easedAttackBlend = smoothStep(attackAimBlend);
        Vector3d desiredForward = independentAim ? new Vector3d(attackDirection)
                : attackPhase == AttackPhase.RETURNING || collisionAvoidanceActive
                ? new Vector3d(normalForward)
                : directAttackActive || backstabActive || tacticalActive ? new Vector3d(attackDirection)
                : blendDirections(normalForward, attackDirection, orbitNormal, easedAttackBlend);
        // Aim throughout the flank using the shortest turn, without chasing the changing orbit roll reference.
        Vector3d desiredUp = backstabActive || independentAim
                ? EnemyFireControl.trackingUp(currentForward,
                        ship.logicalPose().orientation().transform(new Vector3d(0, 1, 0)), desiredForward)
                : EnemyFireControl.upDirection(desiredForward, radial, orbitNormal);

        boolean aligned = !collisionAvoidanceActive && facingTarget;
        rearAttackRequiredAlignment = requiredAttackAlignment;
        diagnosticAimDot = currentForward.dot(attackDirection);
        diagnosticFiring = !attackWeapons.hasLinkedWeapons ? "NO_LINKED_WEAPONS"
                : tacticalActive ? "TACTICAL_SKILL_NO_FIRE"
                : collisionAvoidanceActive ? "COLLISION_AVOIDANCE"
                : retreating || attackPhase == AttackPhase.RETURNING ? "RETREATING"
                : movingForSkill ? "BACKSTAB_NOT_IN_POSITION"
                : attackPhase == AttackPhase.ORBITING ? diagnosticReadyWeapons == 0 ? "WEAPON_COOLDOWN"
                        : skillRuntime.prefersOrdinaryAttack() ? "ORBIT_INTERVAL" : "MANEUVER_PREFERENCE"
                : !behindPlayer ? "NOT_BEHIND"
                : !aligned ? "NOT_ALIGNED"
                : diagnosticConfiguredWeapons == 0 ? "NO_AMMO_TEMPLATE"
                : diagnosticReadyWeapons == 0 ? attackWeapons.hasActiveAutocannonBurst ? "BURST_ACTIVE" : "WEAPON_COOLDOWN"
                : "READY";
        if (counterattackActive) {
            // Start on this tick's final alignment and avoidance result, after the flight checks above.
            if (closeCounterattack.startWhenAligned(serverLevel.getGameTime(), aligned && weaponReady))
                skillRuntime.allowExecutionTicks(EnemyCloseCounterattack.FIRE_TICKS);
            // Check each request and queued round against the same fixed window and live target alignment.
            diagnosticFiring = !closeCounterattack.firing(serverLevel.getGameTime()) ? "COUNTERATTACK_WAITING_FOR_AIM"
                    : !aligned ? "NOT_ALIGNED" : weaponReady ? "COUNTERATTACK_FIRING" : "WEAPON_COOLDOWN";
            if (aligned && closeCounterattack.firing(serverLevel.getGameTime())) {
                fireReadyWeapons(serverLevel, ship, attackWeapons.allReadyCannons, attackWeapons.allReadyAutocannons, true);
            } else stopLinkedSkillBursts();
        } else if (sustainedActive) {
            long now = serverLevel.getGameTime();
            if (sustainedAttackEndTick < 0 && aligned && weaponReady) {
                int duration = EnemySkill.SUSTAINED_ATTACK.durationTicks();
                sustainedAttackEndTick = now + duration;
                skillRuntime.allowExecutionTicks(duration);
            }
            diagnosticFiring = !aligned ? "NOT_ALIGNED" : !weaponReady ? "WEAPON_COOLDOWN" : "READY";
            if (aligned && sustainedAttackEndTick >= 0 && now < sustainedAttackEndTick) {
                fireReadyWeapons(serverLevel, ship, attackWeapons.allReadyCannons, attackWeapons.allReadyAutocannons, true);
            } else {
                stopLinkedSkillBursts();
            }
        } else if (backstabActive) {
            if (attackPhase == AttackPhase.AIMING && rearAttackWindow != null) {
                boolean startedBefore = rearAttackWindow.started();
                // Only the first window tick needs a ready weapon. Later cooldowns never extend the deadline.
                var state = rearAttackWindow.update(serverLevel.getGameTime(), behindPlayer,
                        aligned && (startedBefore || weaponReady));
                if (state == EnemyRearAttackWindow.State.WAITING && aligned && !weaponReady)
                    diagnosticFiring = "WEAPON_COOLDOWN";
                if (state == EnemyRearAttackWindow.State.FINISHED) diagnosticFiring = "REAR_WINDOW_FINISHED";
                if (!startedBefore && rearAttackWindow.started()) {
                    skillRuntime.allowExecutionTicks(rearAttackWindow.durationTicks());
                    // Mark commitment even if every weapon is cooling down on the first eligible tick.
                    attackVolleyStarted = true;
                }
                if (state == EnemyRearAttackWindow.State.FIRING) {
                    fireReadyWeapons(serverLevel, ship, attackWeapons.allReadyCannons,
                            attackWeapons.allReadyAutocannons, true);
                } else if (state == EnemyRearAttackWindow.State.FINISHED) {
                    finishRearAttack();
                } else if (state == EnemyRearAttackWindow.State.PAUSED) {
                    stopLinkedSkillBursts();
                }
            }
        } else if (!tacticalActive && attackPhase == AttackPhase.AIMING && aligned) {
            // Fire throughout the permitted first half; each weapon retains its own cooldown or queued burst.
            fireReadyWeapons(serverLevel, ship, attackWeapons.readyCannons, attackWeapons.readyAutocannons, false);
        } else if (attackPhase == AttackPhase.RETURNING && attackAimBlend <= EPSILON
                && (!retreating || toVector(shipCenter).distance(targetCenter) >= effectiveOrbitRadius * 0.9)
                && getCurrentWorldForward(ship).dot(normalForward) >= RETURN_ALIGNMENT_DOT
                && EnemyAttackCadence.orbitVelocitySettled(safeNext,
                        clampLength(new Vector3d(desiredVelocity), speedLimit), pathSpeed)) {
            diagnosticReason = "ORBIT_RESUMED";
            skillRuntime.completeOrdinaryAttack();
            attackCadence.beginOrbit();
            attackRun = null;
            attackPhase = AttackPhase.ORBITING;
        }

        Vector3d worldTorqueImpulse = calculateOrientationImpulse(
                ship,
                inertia,
                omega,
                desiredForward,
                desiredUp,
                orbitNormal,
                independentAim || directAttackActive || backstabActive || tacticalActive ? 0.0D : angularSpeed,
                independentAim ? 0 : (currentRollAngle - previousRollAngle) / PHYSICS_STEP_SECONDS,
                independentAim || directAttackActive || backstabActive || tacticalActive || attackPhase == AttackPhase.RETURNING,
                independentAim || directAttackActive || backstabActive || tacticalActive,
                independentAim || directAttackActive || backstabActive ? 0.0D : 1.0D - easedAttackBlend,
                calculateAttackTorqueScale(speedLimit)
        );
        if (isFinite(worldImpulse) && isFinite(worldTorqueImpulse)) {
            applyPropulsionImpulse(ship, worldImpulse, worldTorqueImpulse);
        }
    }

    private void logAiStateTransition(ServerLevel serverLevel) {
        if (!AI_LOGGER.isInfoEnabled()) return;
        String host = diagnosticShip == null ? "NONE" : diagnosticShip.getUniqueId().toString();
        String selectedTarget = target == null ? "NONE" : target.type + ":" + target.id;
        Vec3 center = diagnosticShip == null ? null : ServerShipUtils.getCenterOfMassWorld(diagnosticShip);
        Vector3d towardTarget = center == null || diagnosticTargetMotion == null ? null
                : toVector(diagnosticTargetMotion.position).sub(toVector(center));
        var state = new EnemyAiDiagnostics.State(host, selectedTarget, diagnosticMovement,
                EnemyAiDiagnostics.travelState(diagnosticVelocity, diagnosticRequestedVelocity, towardTarget), attackPhase.name(),
                skillRuntime.active() == null ? "NONE" : skillRuntime.active().name(), diagnosticFiring, diagnosticReason,
                diagnosticObstacle == null ? "NONE" : diagnosticObstacle.diagnosticLabel());
        var transition = aiDiagnostics.observe(state, serverLevel.getGameTime());
        if (transition == null) return;
        Vec3 coreWorld = diagnosticShip == null ? null : ServerShipUtils.getBlockCenterWorld(diagnosticShip, worldPosition);
        String progress = attackRun == null ? "NONE" : String.format(Locale.ROOT,
                "start=%.3f,traveled=%.3f,turnDistance=%.3f", attackRun.initialDistance(), attackRun.traveled(), attackRun.turnDistance());
        String obstacle = diagnosticObstacle == null ? "NONE" : diagnosticObstacle.diagnosticLabel()
                + ",min=" + diagnosticVector(diagnosticObstacle.min()) + ",max=" + diagnosticVector(diagnosticObstacle.max())
                + ",velocity=" + diagnosticVector(diagnosticObstacle.velocity());
        // Continuous telemetry is formatted only on transitions and is deliberately excluded from the state key.
        AI_LOGGER.info("[VSIE EnemyAI] event=STATE tick={} dimension={} shipName={} corePlot={} coreWorld={} center={} previous={} current={} heldTicks={} velocity={} requestedVelocity={} nextVelocity={} halfSize={} targetPosition={} targetVelocity={} targetDistance={} rearPlayer={} aimDegrees={} allowedAimDegrees={} energy={} weaponsLinked={} weaponsConfigured={} weaponsReady={} obstacleCount={} obstacle={} attackRun={} aggression={} preference={} orbitDelayTicks={}",
                serverLevel.getGameTime(), serverLevel.dimension().location(),
                diagnosticShip == null ? "NONE" : diagnosticShip.getName(), worldPosition.toShortString(),
                diagnosticVector(coreWorld), diagnosticVector(center), transition.previous(), state, transition.previousStateTicks(),
                diagnosticVector(diagnosticVelocity), diagnosticVector(diagnosticRequestedVelocity), diagnosticVector(diagnosticNextVelocity),
                diagnosticVector(diagnosticHalfSize),
                diagnosticTargetMotion == null ? "NONE" : diagnosticVector(diagnosticTargetMotion.position),
                diagnosticTargetMotion == null ? "NONE" : diagnosticVector(diagnosticTargetMotion.velocity),
                center == null || diagnosticTargetMotion == null ? "NONE" : String.format(Locale.ROOT, "%.3f", center.distanceTo(diagnosticTargetMotion.position)),
                diagnosticTargetMotion == null ? "NONE" : diagnosticTargetMotion.view.playerId,
                diagnosticAngle(diagnosticAimDot), diagnosticAngle(rearAttackRequiredAlignment),
                String.format(Locale.ROOT, "%.3f/%.3f", skillRuntime.energy(), aiSettings.energyCapacity()),
                diagnosticLinkedWeapons, diagnosticConfiguredWeapons, diagnosticReadyWeapons, diagnosticObstacleCount, obstacle, progress, aiSettings.aggressionPercent(),
                skillRuntime.prefersOrdinaryAttack() ? "ATTACK" : "MANEUVER", attackCadence.remainingTicks());
    }

    public void logWeaponDiagnosticState(BlockPos weaponPos, String state) {
        // A queued burst is distinct from an entity actually being created; repeated identical outcomes stay silent.
        if (!AI_LOGGER.isInfoEnabled()) return;
        String previous = diagnosticWeaponStates.put(weaponPos.immutable(), state);
        if (state.equals(previous) || !(level instanceof ServerLevel serverLevel)) return;
        SubLevel host = ServerShipUtils.getSubLevelAtBlockPos(serverLevel, worldPosition);
        AI_LOGGER.info("[VSIE EnemyAI] event=WEAPON_STATE tick={} dimension={} ship={} corePlot={} coreWorld={} weaponPlot={} weaponWorld={} previous={} current={} phase={} skill={} target={}",
                serverLevel.getGameTime(), serverLevel.dimension().location(), host == null ? "NONE" : host.getUniqueId(),
                worldPosition.toShortString(), host == null ? "NONE" : diagnosticVector(ServerShipUtils.getBlockCenterWorld(host, worldPosition)),
                weaponPos.toShortString(), host == null ? "NONE" : diagnosticVector(ServerShipUtils.getBlockCenterWorld(host, weaponPos)),
                previous, state, attackPhase, skillRuntime.active(), target);
    }

    private static String diagnosticVector(@Nullable Vec3 vector) {
        return vector == null ? "NONE" : String.format(Locale.ROOT, "(%.3f,%.3f,%.3f)", vector.x, vector.y, vector.z);
    }

    private static String diagnosticVector(Vector3dc vector) {
        return String.format(Locale.ROOT, "(%.3f,%.3f,%.3f)", vector.x(), vector.y(), vector.z());
    }

    private static String diagnosticAngle(double dot) {
        return Double.isFinite(dot) ? String.format(Locale.ROOT, "%.3f", Math.toDegrees(Math.acos(Mth.clamp(dot, -1, 1)))) : "NONE";
    }

    private void initializeOrbitPath(Vector3d initialOffset, Vector3d shipForward) {
        if (largeShipMode) {
            // A target directly above or below still gets a valid horizontal orbit.
            orbitRadial.set(initialOffset.x, 0, initialOffset.z);
            if (orbitRadial.lengthSquared() < EPSILON) orbitRadial.set(shipForward.x, 0, shipForward.z);
            if (orbitRadial.lengthSquared() < EPSILON) orbitRadial.set(1, 0, 0);
            orbitRadial.normalize();
            orbitNormal.set(0, orbitRandom.nextBoolean() ? 1 : -1, 0);
            orbitPathInitialized = true;
            return;
        }
        if (isFinite(initialOffset) && initialOffset.lengthSquared() > EPSILON) {
            orbitRadial.set(initialOffset).normalize();
        } else {
            randomUnitVector(orbitRadial);
        }
        chooseInitialOrbitPlane();
        scheduleStableOrbit();
        orbitPathInitialized = true;
    }

    private void advanceOrbitPath(double angularDistance) {
        if (largeShipMode) {
            orbitRadial.rotateY(orbitNormal.y * angularDistance).normalize();
            return;
        }
        // Function: alternate a complete circular orbit with a full-circle, eased plane transition.
        int cycleGuard = 0;
        while (angularDistance > EPSILON && cycleGuard++ < 16) {
            double remainingCycle = orbitCycleLength - orbitCycleAngle;
            double step = Math.min(angularDistance, remainingCycle);
            double oldProgress = orbitCycleAngle / orbitCycleLength;
            double newProgress = (orbitCycleAngle + step) / orbitCycleLength;

            orbitRadial.rotateAxis(
                    step,
                    orbitNormal.x,
                    orbitNormal.y,
                    orbitNormal.z
            ).normalize();
            if (planeTransitionActive) {
                double tiltStep = planeTransitionAngle
                        * (smoothStep(newProgress) - smoothStep(oldProgress));
                orbitNormal.rotateAxis(
                        tiltStep,
                        orbitRadial.x,
                        orbitRadial.y,
                        orbitRadial.z
                );
                // Function: remove numerical drift so the instantaneous trajectory remains a true tangent circle.
                orbitNormal.fma(-orbitNormal.dot(orbitRadial), orbitRadial).normalize();
            }

            orbitCycleAngle += step;
            angularDistance -= step;
            if (orbitCycleAngle >= orbitCycleLength - EPSILON) {
                orbitCycleAngle = 0.0D;
                if (planeTransitionActive) {
                    planeTransitionActive = false;
                    planeTransitionAngle = 0.0D;
                    scheduleStableOrbit();
                } else {
                    planeTransitionActive = true;
                    orbitCycleLength = FULL_ORBIT_RADIANS;
                    double magnitude = Mth.lerp(
                            orbitRandom.nextDouble(),
                            MIN_PLANE_TILT,
                            MAX_PLANE_TILT
                    );
                    planeTransitionAngle = orbitRandom.nextBoolean() ? magnitude : -magnitude;
                }
            }
        }
    }

    private void scheduleStableOrbit() {
        // Function: complete at least one circle, then choose a different point on it as the next smooth-change pivot.
        orbitCycleLength = FULL_ORBIT_RADIANS * (1.0D + orbitRandom.nextDouble());
    }

    private void chooseInitialOrbitPlane() {
        Vector3d helper = new Vector3d();
        randomUnitVector(helper);
        orbitRadial.cross(helper, orbitNormal);
        if (!isFinite(orbitNormal) || orbitNormal.lengthSquared() < EPSILON) {
            helper.set(Math.abs(orbitRadial.y) < 0.9D ? 0.0D : 1.0D,
                    Math.abs(orbitRadial.y) < 0.9D ? 1.0D : 0.0D,
                    0.0D);
            orbitRadial.cross(helper, orbitNormal);
        }
        orbitNormal.normalize();
    }

    private void randomUnitVector(Vector3d destination) {
        double y = orbitRandom.nextDouble() * 2.0D - 1.0D;
        double azimuth = orbitRandom.nextDouble() * Math.PI * 2.0D;
        double horizontal = Math.sqrt(Math.max(0.0D, 1.0D - y * y));
        destination.set(horizontal * Math.cos(azimuth), y, horizontal * Math.sin(azimuth));
    }

    private void updateRoll() {
        previousRollAngle = currentRollAngle;
        if (rollStage == 0) {
            if (--rollTicksRemaining <= 0) {
                rollStage = 1;
                rollStartAngle = currentRollAngle;
                double magnitude = Mth.lerp(
                        orbitRandom.nextDouble(),
                        MIN_ROLL_ANGLE,
                        MAX_ROLL_ANGLE
                );
                rollTargetAngle = orbitRandom.nextBoolean() ? magnitude : -magnitude;
                int rollOutTicks = randomTicks(MIN_ROLL_DURATION_TICKS, MAX_ROLL_DURATION_TICKS);
                rollHoldTicks = randomTicks(MIN_ROLL_HOLD_TICKS, MAX_ROLL_HOLD_TICKS);
                rollReturnTicks = randomTicks(MIN_ROLL_DURATION_TICKS, MAX_ROLL_DURATION_TICKS);
                int startInterval = randomTicks(MIN_ROLL_WAIT_TICKS, MAX_ROLL_WAIT_TICKS);
                rollWaitAfterCycle = Math.max(
                        1,
                        startInterval - rollOutTicks - rollHoldTicks - rollReturnTicks
                );
                beginRollTransition(rollOutTicks);
            }
            return;
        }
        if (rollStage == 2) {
            if (--rollTicksRemaining <= 0) {
                rollStage = 3;
                rollStartAngle = currentRollAngle;
                rollTargetAngle = 0.0D;
                beginRollTransition(rollReturnTicks);
            }
            return;
        }

        int elapsedTicks = rollDurationTicks - rollTicksRemaining;
        double progress = Mth.clamp((elapsedTicks + 1.0D) / rollDurationTicks, 0.0D, 1.0D);
        double easedProgress = progress * progress * (3.0D - 2.0D * progress);
        currentRollAngle = Mth.lerp(easedProgress, rollStartAngle, rollTargetAngle);
        if (--rollTicksRemaining <= 0) {
            currentRollAngle = rollTargetAngle;
            if (rollStage == 1) {
                rollStage = 2;
                rollTicksRemaining = rollHoldTicks;
            } else {
                rollStage = 0;
                rollTicksRemaining = rollWaitAfterCycle;
            }
        }
    }

    private void beginRollTransition(int durationTicks) {
        rollDurationTicks = durationTicks;
        rollTicksRemaining = durationTicks;
    }

    private int randomTicks(int minimum, int maximum) {
        return minimum + orbitRandom.nextInt(maximum - minimum + 1);
    }

    private void upgradeFleetAcceleration(ServerSubLevel ship) {
        if (xirAccelerationRevision >= 1 || xirAccelerationChecked) return;
        var data = ship.getUserDataTag();
        if (data == null || !data.contains("vsie:spawner_ship_label")) return;
        xirAccelerationChecked = true;
        String pack = data.getCompound("vsie:spawner_ship_label").getString("Pack");
        if (!com.kodu16.vsie.integration.spawner.XirAccelerationUpgrade.managed(pack)) return;
        maxAcceleration = com.kodu16.vsie.integration.spawner.XirAccelerationUpgrade.value(pack, maxAcceleration, xirAccelerationRevision);
        xirAccelerationRevision = 1;
        setChanged();
        sendData();
    }

    private void updateAttackState(boolean canAttack, boolean mayBeginAttack) {
        if (!canAttack) {
            if (attackPhase == AttackPhase.AIMING) {
                attackPhase = AttackPhase.RETURNING;
                attackVolleyStarted = false;
            }
        }

        if (attackPhase == AttackPhase.ORBITING) {
            attackAimBlend = 0.0D;
            if (!canAttack || !mayBeginAttack) {
                return;
            }
            // A ready weapon and an offensive decision start a finite pass; the core does not own individual weapon cooldowns.
            attackPhase = AttackPhase.AIMING;
            // Reacquiring a flank firing position must not refill that skill's existing volley allowance.
            if (skillRuntime.active() == null) committedAutocannons.clear();
            attackRun = null;
            attackAimBlend = 1.0D;
        } else if (attackPhase == AttackPhase.AIMING) {
            attackAimBlend = 1.0D;
        } else {
            attackAimBlend = Math.max(0.0D, attackAimBlend - ATTACK_RETURN_BLEND_PER_TICK);
        }
    }

    private void resetAttackState() {
        committedAutocannons.clear();
        escapingPlayer = null;
        if (backstabManeuver != null || rearAttackWindow != null || sustainedAttackEndTick >= 0 || closeCounterattack != null)
            stopLinkedSkillBursts();
        sustainedAttackEndTick = -1;
        closeCounterattack = null;
        backstabApproachDeadline = -1;
        skillRuntime.finish();
        attackCadence.beginOrbit();
        attackRun = null;
        collisionAvoidanceActive = false;
        backstabManeuver = null;
        tacticalManeuver = null;
        rearAttackWindow = null;
        attackPhase = AttackPhase.ORBITING;
        attackVolleyStarted = false;
        attackAimBlend = 0.0D;
    }

    private AttackWeapons collectAttackWeapons(ServerLevel serverLevel) {
        List<EnemyCannonBlockEntity> readyCannons = new java.util.ArrayList<>();
        List<EnemyAutocannonBlockEntity> readyAutocannons = new java.util.ArrayList<>();
        List<EnemyCannonBlockEntity> allReadyCannons = new java.util.ArrayList<>();
        List<EnemyAutocannonBlockEntity> allReadyAutocannons = new java.util.ArrayList<>();
        boolean activeAutocannonBurst = false;
        boolean hasLinkedWeapons = false;
        for (BlockPos weaponPos : getLinkedEnemyCannonPositionsInOrder()) {
            var blockEntity = serverLevel.getBlockEntity(weaponPos);
            if (blockEntity instanceof EnemyCannonBlockEntity cannon
                    && reconcileWeaponLink(serverLevel, weaponPos, cannon.getLinkedEnemyCorePos())) {
                if (!worldPosition.equals(cannon.getLinkedEnemyCorePos())) cannon.setLinkedEnemyCorePos(worldPosition);
                hasLinkedWeapons = true;
                diagnosticLinkedWeapons++;
                if (!cannon.getConfiguredProjectile().isEmpty()) diagnosticConfiguredWeapons++;
                confirmLinkedPeripheralPresent(Vec3.atLowerCornerOf(weaponPos), ENEMY_CANNON_PERIPHERAL_TYPE);
                if (cannon.isReadyToFire(serverLevel.getGameTime())) {
                    allReadyCannons.add(cannon);
                    readyCannons.add(cannon);
                }
                continue;
            }
            if (blockEntity instanceof EnemyAutocannonBlockEntity autocannon
                    && reconcileWeaponLink(serverLevel, weaponPos, autocannon.getLinkedEnemyCorePos())) {
                if (!worldPosition.equals(autocannon.getLinkedEnemyCorePos())) autocannon.setLinkedEnemyCorePos(worldPosition);
                hasLinkedWeapons = true;
                diagnosticLinkedWeapons++;
                if (!autocannon.getConfiguredProjectile().isEmpty()) diagnosticConfiguredWeapons++;
                confirmLinkedPeripheralPresent(Vec3.atLowerCornerOf(weaponPos), ENEMY_CANNON_PERIPHERAL_TYPE);
                activeAutocannonBurst |= autocannon.hasActiveBurst();
                if (autocannon.isReadyToStartBurst(serverLevel.getGameTime())) {
                    allReadyAutocannons.add(autocannon);
                    readyAutocannons.add(autocannon);
                }
                continue;
            }
            removeLinkedPeripheral(Vec3.atLowerCornerOf(weaponPos), ENEMY_CANNON_PERIPHERAL_TYPE);
        }
        diagnosticReadyWeapons = readyCannons.size() + readyAutocannons.size();
        diagnosticWeaponStates.keySet().retainAll(getLinkedEnemyCannonPositionsInOrder());
        return new AttackWeapons(readyCannons, readyAutocannons, activeAutocannonBurst, allReadyCannons, allReadyAutocannons, hasLinkedWeapons);
    }

    private record Volley(boolean cannonFired, boolean burstStarted) { }

    private Volley fireReadyWeapons(ServerLevel serverLevel, ServerSubLevel ship,
                                     List<EnemyCannonBlockEntity> cannons,
                                     List<EnemyAutocannonBlockEntity> autocannons, boolean skillControlled) {
        boolean firedAny = false;
        boolean failed = false;
        for (var cannon : cannons) {
            Vec3 aim = resolveAttackWeaponAim(cannon.getBlockPos(), serverLevel.getGameTime(), skillControlled);
            if (aim == null) { failed = true; continue; }
            // Pass the validated target into the shot rather than reconstructing a direction from the ship pose.
            boolean spawned = EnemyCannonCbcCompat.fireConfiguredProjectile(serverLevel, ship, cannon.getBlockPos(),
                    1.5D, cannon.getConfiguredProjectile(), cannon.getChargeCount(),
                    cannon.getProjectileSpeed(), cannon.getProjectileLifetimeTicks(), aim);
            logWeaponDiagnosticState(cannon.getBlockPos(), spawned ? "PROJECTILE_SPAWNED" : "PROJECTILE_SPAWN_FAILED");
            failed |= !spawned;
            if (spawned) {
                cannon.markFired(serverLevel.getGameTime());
                firedAny = true;
            }
        }
        boolean burstStarted = false;
        for (var autocannon : autocannons) {
            // Blueprint opt-in bounds an entire attack, including repeated requests during long skill windows.
            if (autocannon.isLimitedToOneBurstPerAttack() && committedAutocannons.contains(autocannon.getBlockPos())) continue;
            // Validate alignment before queueing as well as before every actual round.
            if (resolveAttackWeaponAim(autocannon.getBlockPos(), serverLevel.getGameTime(), skillControlled) == null) {
                failed = true;
                continue;
            }
            // Every linked weapon gets a request; each keeps its own configured firing interval.
            boolean queued = skillControlled
                    ? autocannon.startSkillBurst(serverLevel.getGameTime(), 1.5D)
                    : autocannon.startBurst(serverLevel.getGameTime(), 1.5D);
            burstStarted |= queued;
            if (queued && autocannon.isLimitedToOneBurstPerAttack()) committedAutocannons.add(autocannon.getBlockPos());
            failed |= !queued;
            logWeaponDiagnosticState(autocannon.getBlockPos(), queued ? "BURST_QUEUED" : "BURST_START_REJECTED");
        }
        if (failed) diagnosticFiring = firedAny || burstStarted ? "PARTIAL_FIRE_FAILURE" : "FIRE_REQUEST_FAILED";
        else if (firedAny) diagnosticFiring = "PROJECTILE_SPAWNED";
        else if (burstStarted) diagnosticFiring = "BURST_QUEUED";
        return new Volley(firedAny, burstStarted);
    }

    private void stopLinkedSkillBursts() {
        if (!(level instanceof ServerLevel serverLevel)) return;
        for (var pos : getLinkedEnemyCannonPositionsInOrder()) {
            if (serverLevel.getBlockEntity(pos) instanceof EnemyAutocannonBlockEntity autocannon
                    && worldPosition.equals(autocannon.getLinkedEnemyCorePos())) autocannon.releaseSkillBurst();
        }
    }

    private void finishRearAttack() {
        stopLinkedSkillBursts();
        backstabApproachDeadline = -1;
        skillRuntime.finish();
        backstabManeuver = null;
        rearAttackWindow = null;
        attackPhase = AttackPhase.RETURNING;
        attackVolleyStarted = false;
        setChanged();
    }

    /** A committed autocannon volley outlives aiming phases and skill windows, but never its valid owner. */
    public record AutocannonBurstAim(boolean allowed, @Nullable Vec3 target, double minimumAlignment, Vec3 targetVelocity) {
        public AutocannonBurstAim(boolean allowed, @Nullable Vec3 target, double minimumAlignment) {
            this(allowed, target, minimumAlignment, Vec3.ZERO);
        }
    }

    public AutocannonBurstAim resolveAutocannonBurstAim(BlockPos weaponPos, ServerSubLevel weaponShip) {
        if (spawnerDestroyed || isRemoved() || !(level instanceof ServerLevel serverLevel)
                || !hasLinkedPeripheral(Vec3.atLowerCornerOf(weaponPos), ENEMY_CANNON_PERIPHERAL_TYPE)
                || weaponShip.isRemoved() || ServerShipUtils.getSubLevelAtBlockPos(serverLevel, worldPosition) != weaponShip)
            return new AutocannonBurstAim(false, null, rearAttackRequiredAlignment);
        if (com.kodu16.vsie.integration.spawner.SpawnerDestructionCompat.isDestroyed(weaponShip)) {
            markSpawnerDestroyed();
            return new AutocannonBurstAim(false, null, rearAttackRequiredAlignment);
        }
        // No live target means muzzle-axis fire, rather than a cancelled or frozen remainder.
        TargetMotion motion = target == null ? null : resolveTargetMotion(serverLevel, weaponShip, target);
        Vec3 aim = motion == null ? null : skillRuntime.active() != null && skillRuntime.active().isFlankAttack()
                ? motion.view.aimPosition : motion.aimPosition;
        return new AutocannonBurstAim(true, aim, rearAttackRequiredAlignment, motion == null ? Vec3.ZERO : motion.velocity);
    }

    public boolean canFireAttackWeapon(BlockPos weaponPos, long gameTime, boolean skillBurst) {
        return resolveAttackWeaponAim(weaponPos, gameTime, skillBurst) != null;
    }

    public @Nullable Vec3 resolveAttackWeaponAim(BlockPos weaponPos, long gameTime, boolean skillBurst) {
        // Queued weapon ticks must also reject destroyed cores before another AI tick can run.
        if (spawnerDestroyed) return rejectWeaponFire(weaponPos, "CORE_DESTROYED");
        // Return the live target point only after the current phase, rear-window and alignment gates pass.
        if (!(level instanceof ServerLevel serverLevel)) return null;
        if (target == null) return rejectWeaponFire(weaponPos, "NO_TARGET");
        if (collisionAvoidanceActive) return rejectWeaponFire(weaponPos, "COLLISION_AVOIDANCE");
        if (!hasLinkedPeripheral(Vec3.atLowerCornerOf(weaponPos), ENEMY_CANNON_PERIPHERAL_TYPE))
            return rejectWeaponFire(weaponPos, "NOT_LINKED");
        if (!(ServerShipUtils.getSubLevelAtBlockPos(serverLevel, worldPosition) instanceof ServerSubLevel ship)
                || ship.isRemoved()) return rejectWeaponFire(weaponPos, "HOST_SUBLEVEL_MISSING");
        if (com.kodu16.vsie.integration.spawner.SpawnerDestructionCompat.isDestroyed(ship)) {
            markSpawnerDestroyed();
            return rejectWeaponFire(weaponPos, "CORE_DESTROYED");
        }
        TargetMotion motion = resolveTargetMotion(serverLevel, ship, target);
        Vec3 center = ServerShipUtils.getCenterOfMassWorld(ship);
        if (motion == null) return rejectWeaponFire(weaponPos, "INVALID_TARGET");
        if (center == null) return rejectWeaponFire(weaponPos, "MISSING_CENTER_OF_MASS");
        Vec3 aim;
        if (skillBurst) {
            EnemySkill active = skillRuntime.active();
            if (active == EnemySkill.CLOSE_COUNTERATTACK) {
                if (closeCounterattack == null || !closeCounterattack.firing(gameTime))
                    return rejectWeaponFire(weaponPos, "COUNTERATTACK_WINDOW_CLOSED");
                aim = motion.aimPosition;
            } else if (active == EnemySkill.SUSTAINED_ATTACK) {
                if (sustainedAttackEndTick < 0 || gameTime >= sustainedAttackEndTick)
                    return rejectWeaponFire(weaponPos, "SUSTAINED_WINDOW_CLOSED");
                aim = motion.aimPosition;
            } else if (active != null && active.isFlankAttack()) {
                if (rearAttackWindow == null || !rearAttackWindow.contains(gameTime))
                    return rejectWeaponFire(weaponPos, "FLANK_WINDOW_CLOSED");
                if (active == EnemySkill.BACKSTAB && !EnemyBackstabManeuver.isBehind(toVector(motion.view.position),
                        toVector(center), toVector(motion.view.lookDirection))) return rejectWeaponFire(weaponPos, "NOT_BEHIND");
                aim = motion.view.aimPosition;
            } else return rejectWeaponFire(weaponPos, "ATTACK_SKILL_NOT_ACTIVE");
        } else {
            if (skillRuntime.active() != null) return rejectWeaponFire(weaponPos, "OTHER_SKILL_ACTIVE");
            if (attackPhase != AttackPhase.AIMING) return rejectWeaponFire(weaponPos, "NOT_IN_APPROACH_PHASE");
            if (attackRun == null || !attackRun.permitsShot(toVector(center), center.distanceTo(motion.position)))
                return rejectWeaponFire(weaponPos, "APPROACH_HALF_FINISHED");
            aim = motion.aimPosition;
        }
        Vector3d direction = toVector(aim).sub(toVector(ServerShipUtils.getBlockCenterWorld(ship, worldPosition)));
        if (!(direction.lengthSquared() > EPSILON)) return rejectWeaponFire(weaponPos, "ZERO_AIM_DIRECTION");
        if (!(getCurrentWorldAttackForward(ship).dot(direction.normalize()) >= rearAttackRequiredAlignment))
            return rejectWeaponFire(weaponPos, "NOT_ALIGNED");
        return aim;
    }

    private @Nullable Vec3 rejectWeaponFire(BlockPos weaponPos, String reason) {
        logWeaponDiagnosticState(weaponPos, "FIRE_BLOCKED_" + reason);
        return null;
    }

    private void beginAttackRetreat(String reason) {
        diagnosticRetreatCause = reason;
        // Retreat blocks new volleys; every already committed autocannon volley finishes at its original cadence.
        attackPhase = AttackPhase.RETURNING;
        attackVolleyStarted = false;
    }

    private void refreshEnemyThrusters(ServerLevel serverLevel, ServerSubLevel ownShip) {
        for (BlockPos pos : getLinkedEnemyThrusterPositionsInOrder()) {
            if (!serverLevel.hasChunkAt(pos)) continue;
            if (serverLevel.getBlockEntity(pos) instanceof EnemyThrusterBlockEntity thruster
                    && ownShip == ServerShipUtils.getSubLevelAtBlockPos(serverLevel, pos)) {
                BlockPos owner = thruster.getLinkedEnemyCorePos();
                boolean otherOwner = !worldPosition.equals(owner)
                        && serverLevel.getBlockEntity(owner) instanceof EnemyCoreBlockEntity other
                        && other.hasLinkedPeripheral(Vec3.atLowerCornerOf(pos), ENEMY_THRUSTER_PERIPHERAL_TYPE);
                if (!otherOwner) {
                    if (!worldPosition.equals(owner)) thruster.setLinkedEnemyCorePos(worldPosition);
                    activeEnemyThrusters.add(thruster);
                    confirmLinkedPeripheralPresent(Vec3.atLowerCornerOf(pos), ENEMY_THRUSTER_PERIPHERAL_TYPE);
                    continue;
                }
            }
            // Missing blocks never contribute authority while the existing grace period repairs copied bindings.
            removeLinkedPeripheral(Vec3.atLowerCornerOf(pos), ENEMY_THRUSTER_PERIPHERAL_TYPE);
        }
    }

    public double getPropulsionScale() { return EnemyPropulsion.fraction(activeEnemyThrusters.size(), maxEnemyThrusters); }
    public int getMaxEnemyThrusters() { return maxEnemyThrusters; }
    public int getBoundEnemyThrusterCount() { return activeEnemyThrusters.size(); }

    private void updateEnemyThrusterVisuals(@Nullable ServerSubLevel ship) {
        if (activeEnemyThrusters.isEmpty()) return;
        var mass = ship == null ? null : ship.getMassTracker();
        if (mass == null || mass.isInvalid()) {
            for (var thruster : activeEnemyThrusters) thruster.setVisualActive(false);
            return;
        }
        int[] facingCounts = new int[6];
        for (var thruster : activeEnemyThrusters)
            facingCounts[thruster.getBlockState().getValue(com.kodu16.vsie.content.misc.enemy_thruster.EnemyThrusterBlock.FACING).ordinal()]++;
        // The design acceleration defines a full engine's visual force budget; it never adds another physical force.
        double capacity = mass.getMass() * maxAcceleration / maxEnemyThrusters;
        Vector3d demand = new Vector3d(propulsionVisualImpulse).div(PHYSICS_STEP_SECONDS).negate();
        for (var thruster : activeEnemyThrusters) {
            Direction facing = thruster.getBlockState().getValue(com.kodu16.vsie.content.misc.enemy_thruster.EnemyThrusterBlock.FACING);
            thruster.updateCoreDemand(ship, demand, propulsionVisualTorque, capacity, capacity * facingCounts[facing.ordinal()]);
        }
    }

    private void applyPropulsionImpulse(ServerSubLevel ship, Vector3d force, Vector3d torque) {
        // Never submit forces after retirement, including calls made before the next normal AI tick.
        if (spawnerDestroyed || com.kodu16.vsie.integration.spawner.SpawnerDestructionCompat.isDestroyed(ship)) {
            markSpawnerDestroyed();
            return;
        }
        // This final gate covers every impulse, including gravity compensation and idle collision avoidance.
        if (getPropulsionScale() <= 0) return;
        var planetBody=RigidBodyHandle.of(ship);
        var planetMass=ship.getMassTracker();
        if (planetBody!=null && planetBody.isValid() && planetMass!=null && !planetMass.isInvalid()
                && planetMass.getMass()>0) {
            var facing=getBlockState().getValue(HorizontalDirectionalBlock.FACING);
            var proposed=planetBody.getLinearVelocity(new Vector3d()).fma(1/planetMass.getMass(),force);
            if (com.kodu16.vsie.integration.deepspace.PlanetExclusion.enforce(ship,
                    new Vector3d(facing.getStepX(),0,facing.getStepZ()),proposed)) return;
        }
        propulsionVisualImpulse.add(force);
        propulsionVisualTorque.add(torque);
        ServerShipUtils.applyWorldForceAndTorqueAtCenterOfMass(ship, force, torque);
    }

    private boolean reconcileWeaponLink(ServerLevel serverLevel, BlockPos weaponPos, BlockPos storedCorePos) {
        if (worldPosition.equals(storedCorePos)) return true;
        // The core's owner-relative list is authoritative for a legacy stale backlink, never for another live core.
        if (serverLevel.getBlockEntity(storedCorePos) instanceof EnemyCoreBlockEntity other
                && other.hasLinkedPeripheral(Vec3.atLowerCornerOf(weaponPos), ENEMY_CANNON_PERIPHERAL_TYPE)) return false;
        SubLevel ownShip = ServerShipUtils.getSubLevelAtBlockPos(serverLevel, worldPosition);
        return ownShip != null && ownShip == ServerShipUtils.getSubLevelAtBlockPos(serverLevel, weaponPos);
    }

    private Direction primaryWeaponFacing() {
        // Aim the first actual linked weapon, even when its block was placed facing differently from the core.
        if (level != null) for (BlockPos pos : getLinkedEnemyCannonPositionsInOrder()) {
            var weapon = level.getBlockEntity(pos);
            if (!(weapon instanceof EnemyCannonBlockEntity) && !(weapon instanceof EnemyAutocannonBlockEntity)) continue;
            BlockState state = weapon.getBlockState();
            if (state.hasProperty(HorizontalDirectionalBlock.FACING)) return state.getValue(HorizontalDirectionalBlock.FACING);
        }
        return getBlockState().getValue(HorizontalDirectionalBlock.FACING);
    }

    private Vector3d getCurrentWorldAttackForward(ServerSubLevel ship) {
        Direction facing = primaryWeaponFacing();
        return ship.logicalPose().orientation().transform(new Vector3d(facing.getStepX(), 0, facing.getStepZ())).normalize();
    }

    /** Prefer the player in the selected target ship, then the nearest external live player. */
    private @Nullable ServerPlayer nearestEscapePlayer(ServerLevel level, ServerSubLevel ship, TargetMotion motion) {
        if (motion.view.playerId != null) {
            ServerPlayer player = level.getPlayerByUUID(motion.view.playerId) instanceof ServerPlayer found ? found : null;
            if (player != null && player.isAlive() && !player.isSpectator()
                    && !isInsideShipBounds(player.position(), ship)) return player;
        }
        Vec3 center = ServerShipUtils.getCenterOfMassWorld(ship);
        if (center == null) return null;
        return level.players().stream().filter(player -> player.isAlive() && !player.isSpectator()
                        && !isInsideShipBounds(player.position(), ship))
                .min(Comparator.comparingDouble(player -> player.distanceToSqr(center))).orElse(null);
    }

    /** Leave at normal world speed until Spawner's existing hull-distance rule removes this ship. */
    private void applyEscapeGuidance(ServerLevel level, ServerSubLevel ship) {
        diagnosticMovement = "ESCAPE";
        diagnosticReason = "ESCAPING_UNTIL_DISTANCE_DESPAWN";
        diagnosticFiring = "ESCAPING";
        pursuing = false;
        ServerPlayer player = escapingPlayer != null && level.getPlayerByUUID(escapingPlayer) instanceof ServerPlayer found
                ? found : null;
        // If the player leaves this dimension, keep heading away from their last position until cleanup.
        if (player != null) escapePlayerPosition.set(toVector(player.position()));
        diagnosticTargetMotion = new TargetMotion(new Vec3(escapePlayerPosition.x, escapePlayerPosition.y,
                escapePlayerPosition.z), new Vec3(escapePlayerPosition.x, escapePlayerPosition.y, escapePlayerPosition.z),
                Vec3.ZERO, new TargetView(new Vec3(escapePlayerPosition.x, escapePlayerPosition.y,
                escapePlayerPosition.z), Vec3.ZERO, Vec3.ZERO, escapingPlayer));

        double scale = getPropulsionScale();
        double speed = normalSpeed * scale;
        double acceleration = maxAcceleration * scale;
        guidanceSpeedLimit = speed;
        var handle = RigidBodyHandle.of(ship);
        var massData = ship.getMassTracker();
        Vec3 center = ServerShipUtils.getCenterOfMassWorld(ship);
        if (handle == null || !handle.isValid() || massData == null || massData.isInvalid() || center == null) return;
        double mass = massData.getMass();
        Matrix3dc inertia = massData.getInertiaTensor();
        Vector3d velocity = handle.getLinearVelocity(new Vector3d());
        Vector3d omega = handle.getAngularVelocity(new Vector3d());
        if (!Double.isFinite(mass) || mass <= EPSILON || inertia == null || !isFinite(velocity) || !isFinite(omega)) return;

        Vector3d away = toVector(center).sub(escapePlayerPosition);
        if (away.lengthSquared() < EPSILON) away.set(getCurrentWorldForward(ship));
        away.normalize();
        Vector3d desired = new Vector3d(away).mul(speed);
        Vector3d half = collisionHalfSize(ship, toVector(center), omega);
        var obstacles = collectCollisionObstacles(level, ship, center, half);
        Vector3d safe = EnemyCollisionAvoidance.steer(toVector(center), desired, half, obstacles, speed);
        Vector3d delta = EnemyCoreMotionLimits.velocityChange(velocity, safe, speed, acceleration, PHYSICS_STEP_SECONDS);
        Vector3d next = new Vector3d(velocity).add(delta);
        safe = EnemyCollisionAvoidance.steer(toVector(center), next, half, obstacles, speed);
        // Escape shares the same damaged-propulsion budget and collision checks as ordinary flight.
        delta = EnemyPropulsion.boundedDelta(velocity, safe, acceleration, PHYSICS_STEP_SECONDS);
        next.set(velocity).add(delta);
        diagnosticVelocity.set(velocity);
        diagnosticRequestedVelocity.set(desired);
        diagnosticNextVelocity.set(next);
        diagnosticHalfSize.set(half);
        diagnosticObstacleCount = obstacles.size();
        if (safe.distanceSquared(desired) > EPSILON) {
            diagnosticObstacle = EnemyCollisionAvoidance.firstThreat(toVector(center), desired, half, obstacles);
        }
        Vector3d forward = safe.lengthSquared() > EPSILON ? new Vector3d(safe).normalize() : away;
        Vector3d up = EnemyFireControl.trackingUp(getCurrentWorldForward(ship),
                ship.logicalPose().orientation().transform(new Vector3d(0, 1, 0)), forward);
        Vector3d impulse = delta.mul(mass);
        addGravityCompensation(ship, mass, impulse);
        Vector3d torque = calculateOrientationImpulse(ship, inertia, omega, forward, up, orbitNormal,
                0, 0, false, false, 0, 1);
        if (isFinite(impulse) && isFinite(torque)) applyPropulsionImpulse(ship, impulse, torque);
    }

    private void applyIdleAvoidance(ServerLevel serverLevel, ServerSubLevel ship) {
        double scale = getPropulsionScale();
        double normalSpeed = this.normalSpeed * scale;
        double maxAcceleration = this.maxAcceleration * scale;
        if (scale <= 0) return;
        pursuing = false;
        guidanceSpeedLimit = normalSpeed;
        // Losing a target must not leave the last attack velocity coasting into a player, ship or terrain.
        var handle = RigidBodyHandle.of(ship);
        var massData = ship.getMassTracker();
        Vec3 center = ServerShipUtils.getCenterOfMassWorld(ship);
        if (handle == null || !handle.isValid() || massData == null || massData.isInvalid() || center == null) return;
        double mass = massData.getMass();
        Vector3d velocity = handle.getLinearVelocity(new Vector3d());
        Vector3d omega = handle.getAngularVelocity(new Vector3d());
        if (!Double.isFinite(mass) || mass <= EPSILON || !isFinite(velocity) || !isFinite(omega)) return;
        Vector3d half = collisionHalfSize(ship, toVector(center), omega);
        var obstacles = collectCollisionObstacles(serverLevel, ship, center, half);
        Vector3d delta = EnemyCoreMotionLimits.velocityChange(velocity, new Vector3d(), normalSpeed,
                maxAcceleration, PHYSICS_STEP_SECONDS);
        Vector3d safe = EnemyCollisionAvoidance.steer(toVector(center), new Vector3d(velocity).add(delta),
                half, obstacles, normalSpeed);
        diagnosticVelocity.set(velocity);
        diagnosticHalfSize.set(half);
        diagnosticRequestedVelocity.set(velocity).add(delta);
        diagnosticNextVelocity.set(safe);
        diagnosticObstacleCount = obstacles.size();
        if (com.kodu16.vsie.config.EnemyAiServerConfig.avoidanceEnabled() && safe.distanceSquared(diagnosticRequestedVelocity) > EPSILON) {
            diagnosticMovement = "IDLE_AVOIDING_COLLISION";
            diagnosticReason = "IDLE_VELOCITY_BLOCKED";
            diagnosticObstacle = EnemyCollisionAvoidance.firstThreat(toVector(center), diagnosticRequestedVelocity, half, obstacles);
        }
        Vector3d impulse = EnemyPropulsion.boundedDelta(velocity, safe, maxAcceleration, PHYSICS_STEP_SECONDS).mul(mass);
        addGravityCompensation(ship, mass, impulse);
        applyPropulsionImpulse(ship, impulse, new Vector3d());
    }

    private Vector3d collisionHalfSize(ServerSubLevel ship, Vector3dc center, Vector3dc omega) {
        var bounds = ship.boundingBox();
        Vector3d half = new Vector3d(
                Math.max(Math.abs(bounds.minX() - center.x()), Math.abs(bounds.maxX() - center.x())),
                Math.max(Math.abs(bounds.minY() - center.y()), Math.abs(bounds.maxY() - center.y())),
                Math.max(Math.abs(bounds.minZ() - center.z()), Math.abs(bounds.maxZ() - center.z())));
        // Extra space covers rotation between updates without treating the entire ship as a large sphere.
        double rotationPadding = half.length() * Math.min(1, omega.length() * PHYSICS_STEP_SECONDS * 2);
        return half.add(rotationPadding, rotationPadding, rotationPadding);
    }

    private double targetClearance(ServerLevel serverLevel, TargetMotion motion, double ownRadius) {
        double targetRadius = 1;
        var container = SubLevelContainer.getContainer(serverLevel);
        if (container != null) for (ServerSubLevel candidate : container.getAllSubLevels()) {
            if (!candidate.isRemoved() && isInsideShipBounds(motion.position, candidate)) {
                var box = candidate.boundingBox();
                targetRadius = Math.max(targetRadius, Math.sqrt(
                        Mth.square(box.maxX() - box.minX()) + Mth.square(box.maxY() - box.minY())
                                + Mth.square(box.maxZ() - box.minZ())) * 0.5);
            }
        }
        return ownRadius + targetRadius + 4;
    }

    private List<EnemyCollisionAvoidance.Obstacle> collectCollisionObstacles(
            ServerLevel serverLevel, ServerSubLevel ownShip, Vec3 center, Vector3d halfSize) {
        // Disable terrain/entity/ship scans before allocating queries or visiting any obstacle.
        if (!com.kodu16.vsie.config.EnemyAiServerConfig.avoidanceEnabled()) return List.of();
        long performanceStart = com.kodu16.vsie.foundation.ServerPerformanceDiagnostics.start();
        var result = new ArrayList<EnemyCollisionAvoidance.Obstacle>();
        double reach = guidanceSpeedLimit * EnemyCollisionAvoidance.LOOKAHEAD_SECONDS + 3;
        AABB query = new AABB(center.x - halfSize.x, center.y - halfSize.y, center.z - halfSize.z,
                center.x + halfSize.x, center.y + halfSize.y, center.z + halfSize.z).inflate(reach);
        var container = SubLevelContainer.getContainer(serverLevel);
        if (container != null) for (ServerSubLevel other : container.getAllSubLevels()) {
            if (other == ownShip || other.isRemoved()) continue;
            var box = other.boundingBox();
            var handle = RigidBodyHandle.of(other);
            Vector3d motion = handle != null && handle.isValid() ? handle.getLinearVelocity(new Vector3d()) : new Vector3d();
            if (!isFinite(motion)) motion.zero();
            AABB worldBox = new AABB(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
            if (query.intersects(worldBox.expandTowards(motion.x * EnemyCollisionAvoidance.LOOKAHEAD_SECONDS,
                    motion.y * EnemyCollisionAvoidance.LOOKAHEAD_SECONDS, motion.z * EnemyCollisionAvoidance.LOOKAHEAD_SECONDS))) {
                result.add(new EnemyCollisionAvoidance.Obstacle(
                        new Vector3d(box.minX(), box.minY(), box.minZ()),
                        new Vector3d(box.maxX(), box.maxY(), box.maxZ()), motion, "SHIP:" + other.getUniqueId()));
            }
        }
        // World-space living entities include the target player; passengers inside our own ship are excluded.
        for (var entity : serverLevel.getEntitiesOfClass(LivingEntity.class, query)) {
            if (!entity.isAlive() || entity.isSpectator() || isInsideShipBounds(entity.position(), ownShip)) continue;
            AABB box = entity.getBoundingBox();
            result.add(new EnemyCollisionAvoidance.Obstacle(new Vector3d(box.minX, box.minY, box.minZ),
                    new Vector3d(box.maxX, box.maxY, box.maxZ), toVector(entity.getDeltaMovement().scale(20)), "ENTITY:" + entity.getUUID()));
        }
        // Include incoming players even when their current position lies beyond our own speed-based query.
        for (var player : serverLevel.players()) {
            if (!player.isAlive() || player.isSpectator() || isInsideShipBounds(player.position(), ownShip)
                    || query.intersects(player.getBoundingBox())) continue;
            AABB box = player.getBoundingBox();
            Vector3d motion = toVector(player.getDeltaMovement().scale(20));
            if (query.intersects(box.expandTowards(motion.x * EnemyCollisionAvoidance.LOOKAHEAD_SECONDS,
                    motion.y * EnemyCollisionAvoidance.LOOKAHEAD_SECONDS, motion.z * EnemyCollisionAvoidance.LOOKAHEAD_SECONDS)))
                result.add(new EnemyCollisionAvoidance.Obstacle(new Vector3d(box.minX, box.minY, box.minZ),
                        new Vector3d(box.maxX, box.maxY, box.maxZ), motion, "PLAYER:" + player.getUUID()));
        }
        collectTerrainObstacles(serverLevel, query, center, halfSize, result);
        com.kodu16.vsie.foundation.ServerPerformanceDiagnostics.record(
                serverLevel, "obstacle_scan", performanceStart, worldPosition, result.size());
        return result;
    }

    private void collectTerrainObstacles(ServerLevel serverLevel, AABB query, Vec3 center, Vector3d halfSize,
                                         List<EnemyCollisionAvoidance.Obstacle> result) {
        // Avoid re-entering Sable's whole-world ship collision scan for every nearby terrain section.
        var terrain = new EnemyTerrainView(serverLevel);
        // Skip unloaded chunks and empty sections, rather than scanning a large high-speed cube block by block.
        for (int x = Mth.floor(query.minX) >> 4; x <= Mth.floor(query.maxX) >> 4; x++)
            for (int z = Mth.floor(query.minZ) >> 4; z <= Mth.floor(query.maxZ) >> 4; z++) {
                var chunk = serverLevel.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                var sections = chunk.getSections();
                for (int index = 0; index < sections.length; index++) {
                    if (sections[index].hasOnlyAir()) continue;
                    int y = serverLevel.getSectionYFromSectionIndex(index) << 4;
                    AABB sectionBox = new AABB(x * 16.0, y, z * 16.0, x * 16.0 + 16, y + 16, z * 16.0 + 16);
                    if (!sectionBox.intersects(query)) continue;
                    // Distant terrain is conservatively solid; refine nearby sections to actual collision shapes.
                    if (sectionBox.inflate(halfSize.x + 3, halfSize.y + 3, halfSize.z + 3).contains(center)) {
                        for (var shape : terrain.getBlockCollisions(null, sectionBox.intersect(query)))
                            for (AABB box : shape.toAabbs()) addTerrainObstacle(result, box, "TERRAIN_SHAPE");
                    } else addTerrainObstacle(result, sectionBox, "TERRAIN_SECTION");
                }
            }
    }

    private static void addTerrainObstacle(List<EnemyCollisionAvoidance.Obstacle> result, AABB box, String label) {
        result.add(new EnemyCollisionAvoidance.Obstacle(new Vector3d(box.minX, box.minY, box.minZ),
                new Vector3d(box.maxX, box.maxY, box.maxZ), new Vector3d(), label));
    }

    private static double smoothStep(double progress) {
        double clamped = Mth.clamp(progress, 0.0D, 1.0D);
        return clamped * clamped * (3.0D - 2.0D * clamped);
    }

    private static Vector3d blendDirections(
            Vector3d from,
            Vector3d to,
            Vector3d fallbackAxis,
            double progress
    ) {
        double dot = Mth.clamp(from.dot(to), -1.0D, 1.0D);
        Vector3d rotationAxis = from.cross(to, new Vector3d());
        if (rotationAxis.lengthSquared() < EPSILON) {
            if (dot > 0.0D) {
                return new Vector3d(from);
            }
            rotationAxis.set(fallbackAxis).fma(-fallbackAxis.dot(from), from);
        }
        if (!isFinite(rotationAxis) || rotationAxis.lengthSquared() < EPSILON) {
            rotationAxis.set(0.0D, 1.0D, 0.0D).cross(from);
        }
        // Function: angular interpolation remains smooth even when the orbit tangent faces exactly away from the player.
        return new Vector3d(from).rotateAxis(
                Math.acos(dot) * Mth.clamp(progress, 0.0D, 1.0D),
                rotationAxis.normalize().x,
                rotationAxis.y,
                rotationAxis.z
        ).normalize();
    }

    private static Vector3d selectVelocityForward(
            Vector3d currentVelocity,
            Vector3d desiredVelocity,
            Vector3d fallbackTangent
    ) {
        double minimumSpeedSquared = MIN_VELOCITY_ALIGNMENT_SPEED * MIN_VELOCITY_ALIGNMENT_SPEED;
        if (isFinite(desiredVelocity) && desiredVelocity.lengthSquared() >= minimumSpeedSquared) {
            // Turn toward the route instead of locking the nose to residual momentum and preventing a course change.
            return new Vector3d(desiredVelocity).normalize();
        }
        if (isFinite(currentVelocity) && currentVelocity.lengthSquared() >= minimumSpeedSquared) {
            return new Vector3d(currentVelocity).normalize();
        }
        return new Vector3d(fallbackTangent).normalize();
    }

    private static double calculateAttackTorqueScale(double configuredOrbitSpeed) {
        // Function: faster orbit settings proportionally raise attack turning and braking authority.
        return Mth.clamp(
                configuredOrbitSpeed / ATTACK_TORQUE_REFERENCE_SPEED,
                MIN_ATTACK_TORQUE_SCALE,
                MAX_ATTACK_TORQUE_SCALE
        );
    }

    private static double calculateAttackFireAlignment(double effectiveOrbitRadius) {
        return EnemyFireControl.requiredAlignment(effectiveOrbitRadius);
    }

    private double calculateEffectiveOrbitRadius(ServerLevel serverLevel, ServerSubLevel ownShip) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(serverLevel);
        if (container == null) {
            return orbitRadius;
        }

        double largestNonFriendlySize = 0.0D;
        for (ServerSubLevel candidate : container.getAllSubLevels()) {
            if (candidate == null || candidate == ownShip || candidate.isRemoved()) {
                continue;
            }
            if (ScanNearByShips.getPriority(
                    getEnemyPattern(),
                    getAllyPattern(),
                    candidate.getName()
            ) == 2) {
                continue;
            }
            largestNonFriendlySize = Math.max(
                    largestNonFriendlySize,
                    ServerShipUtils.getStructureMaxDimension(candidate)
            );
        }
        // Function: neutral and hostile loaded ships enlarge the orbit so their bounding boxes cannot occupy the nominal path.
        return orbitRadius + largestNonFriendlySize;
    }

    private Vector3d calculateOrientationImpulse(
            ServerSubLevel ship,
            Matrix3dc inertia,
            Vector3d currentOmega,
            Vector3d desiredForward,
            Vector3d desiredUp,
            Vector3d orbitAxis,
            double orbitAngularSpeed,
            double rollAngularSpeed,
            boolean attackTurning,
            boolean weaponAiming,
            double rollAuthority,
            double attackTorqueScale
    ) {
        Direction facing = weaponAiming ? primaryWeaponFacing() : getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        Vector3d localForward = new Vector3d(facing.getStepX(), 0.0D, facing.getStepZ()).normalize();
        Vector3d localUp = new Vector3d(0.0D, 1.0D, 0.0D);

        Vector3d currentForward = ship.logicalPose().orientation().transform(new Vector3d(localForward));
        Vector3d currentUp = ship.logicalPose().orientation().transform(new Vector3d(localUp));
        if (largeShipMode) {
            // World up levels the hull; aiming may still request a modest pitch.
            desiredForward = EnemyCoreMotionLimits.limitedPitch(desiredForward, currentForward,
                    attackTurning ? LARGE_SHIP_COMBAT_PITCH : LARGE_SHIP_CRUISE_PITCH);
            Vector3d worldUp = new Vector3d(0, 1, 0);
            desiredUp = EnemyFireControl.upDirection(desiredForward, worldUp, worldUp);
            rollAuthority = 0.0D;
        }
        desiredUp.rotateAxis(
                currentRollAngle * rollAuthority,
                desiredForward.x,
                desiredForward.y,
                desiredForward.z
        ).normalize();

        Vector3d error = EnemyFireControl.orientationError(currentForward, currentUp, desiredForward, desiredUp);

        Vector3d desiredOmega = new Vector3d(orbitAxis).mul(orbitAngularSpeed)
                .fma(rollAngularSpeed * rollAuthority, desiredForward);
        double orientationGain = attackTurning
                ? ATTACK_ORIENTATION_GAIN * attackTorqueScale
                : NORMAL_ORIENTATION_GAIN;
        double angularDamping = attackTurning ? ATTACK_ANGULAR_DAMPING : NORMAL_ANGULAR_DAMPING;
        double maxAngularCorrection = attackTurning
                ? ATTACK_MAX_ANGULAR_CORRECTION
                : NORMAL_MAX_ANGULAR_CORRECTION;
        Vector3d deltaOmegaWorld = error.mul(orientationGain)
                .add(desiredOmega.sub(currentOmega, new Vector3d()).mul(angularDamping));
        double torqueScale = attackTurning ? attackTorqueScale : 1.0D;
        // Function: scale turn demand and torque limit, but keep per-tick damping below one to prevent attack jitter.
        clampLength(deltaOmegaWorld, maxAngularCorrection * torqueScale);

        Vector3d localDeltaOmega = ship.logicalPose().orientation().transformInverse(new Vector3d(deltaOmegaWorld));
        Vector3d localImpulse = inertia.transform(localDeltaOmega, new Vector3d());
        return ship.logicalPose().orientation().transform(localImpulse);
    }

    private Vector3d getCurrentWorldForward(ServerSubLevel ship) {
        Direction facing = getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        Vector3d localForward = new Vector3d(facing.getStepX(), 0.0D, facing.getStepZ()).normalize();
        return ship.logicalPose().orientation().transform(localForward).normalize();
    }

    private void addGravityCompensation(ServerSubLevel ship, double mass, Vector3d worldImpulse) {
        Vector3d gravity = DimensionPhysicsData.getGravity(
                ship.getLevel(),
                ship.logicalPose().position(),
                new Vector3d()
        );
        if (isFinite(gravity)) {
            // Gravity is cancelled separately: net linear acceleration remains deltaVelocity / tick duration.
            worldImpulse.fma(-mass * PHYSICS_STEP_SECONDS, gravity);
        }
    }

    private boolean isInsideShipBounds(Vec3 position, ServerSubLevel ship) {
        var bounds = ship.boundingBox();
        return position.x >= bounds.minX() && position.x <= bounds.maxX()
                && position.y >= bounds.minY() && position.y <= bounds.maxY()
                && position.z >= bounds.minZ() && position.z <= bounds.maxZ();
    }


    private static Vector3d clampLength(Vector3d vector, double maxLength) {
        double lengthSquared = vector.lengthSquared();
        if (lengthSquared > maxLength * maxLength && lengthSquared > EPSILON) {
            vector.mul(maxLength / Math.sqrt(lengthSquared));
        }
        return vector;
    }

    private static Vector3d toVector(Vec3 value) {
        return new Vector3d(value.x, value.y, value.z);
    }

    private static boolean isFinite(Vector3d value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }

    public void applySettings(String enemy, String ally, double radius, double speed, double maximumSpeed,
                              double acceleration, int maxThrusters, boolean largeShip, EnemyAiSettings settings) {
        setEnemy(sanitizePattern(enemy));
        setAlly(sanitizePattern(ally));
        orbitRadius = finiteSetting(radius, MIN_ORBIT_RADIUS, MAX_ORBIT_RADIUS, 64.0D);
        normalSpeed = finiteSetting(speed, MIN_ORBIT_SPEED, MAX_ORBIT_SPEED, 8.0D / 3.6D);
        maxSpeed = Math.max(normalSpeed, finiteSetting(maximumSpeed, MIN_ORBIT_SPEED, MAX_ORBIT_SPEED, normalSpeed));
        guidanceSpeedLimit = normalSpeed;
        pursuing = false;
        maxAcceleration = finiteSetting(acceleration, MIN_MAX_ACCELERATION, MAX_MAX_ACCELERATION, DEFAULT_MAX_ACCELERATION);
        maxEnemyThrusters = Mth.clamp(maxThrusters, 1, EnemyPropulsion.MAX_CONFIGURED_THRUSTERS);
        setLargeShipMode(largeShip);
        aiSettings = settings;
        skillRuntime.reconfigure(aiSettings);
        resetAttackState();
        target = null;
        targetScanCooldown = 0;
        setChanged();
    }

    // NBT and direct callers receive the same finite bounds as validated network settings.
    private static double finiteSetting(double value, double min, double max, double fallback) {
        return Double.isFinite(value) ? Mth.clamp(value, min, max) : fallback;
    }

    private static String sanitizePattern(@Nullable String value) {
        if (value == null) {
            return "";
        }
        StringBuilder sanitized = new StringBuilder(MAX_PATTERN_LENGTH);
        value.trim().codePoints()
                .filter(codePoint -> codePoint >= 32 && codePoint != 127)
                .limit(MAX_PATTERN_LENGTH)
                .forEach(sanitized::appendCodePoint);
        return sanitized.toString();
    }

    public String getEnemyPattern() {
        return controlseatData.enemy;
    }

    public String getAllyPattern() {
        return controlseatData.ally;
    }

    public double getOrbitRadius() {
        return orbitRadius;
    }

    public boolean isLargeShipMode() { return largeShipMode; }

    private void setLargeShipMode(boolean enabled) {
        // Discard the previous plane and roll schedule when the flight model changes.
        if (largeShipMode != enabled) {
            largeShipMode = enabled;
            resetOrbitPath();
        }
    }

    public double getNormalSpeed() {
        return normalSpeed;
    }

    public double getMaxSpeed() {
        return maxSpeed;
    }

    public double getMaxAcceleration() {
        return maxAcceleration;
    }

    public EnemyAiSettings getAiSettings() { return aiSettings; }

    public double getSkillEnergy() { return skillRuntime.energy(); }

    @Override
    public Component getDisplayName() {
        return Component.translatable("container.vsie.enemy_core");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new EnemyCoreContainerMenu(
                id,
                inventory,
                worldPosition,
                getEnemyPattern(),
                getAllyPattern(),
                orbitRadius,
                normalSpeed,
                maxSpeed,
                maxAcceleration,
                maxEnemyThrusters,
                activeEnemyThrusters.size(),
                largeShipMode,
                aiSettings,
                skillRuntime.energy(), coreDrops.inventory(), coreDrops.chances()
        );
    }

    @Override
    public void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        xirAccelerationRevision = tag.getInt("XirAccelerationRevision");
        xirAccelerationChecked = false;
        coreDrops.load(tag.getCompound("CoreDrops"), registries);
        spawnerDestroyed = tag.getBoolean("SpawnerDestroyed");
        // Function: accept saves created before enemy core inherited shared controller IFF storage.
        if (controlseatData.enemy.isEmpty() && tag.contains("EnemyPattern")) {
            setEnemy(sanitizePattern(tag.getString("EnemyPattern")));
        }
        if (controlseatData.ally.isEmpty() && tag.contains("AllyPattern")) {
            setAlly(sanitizePattern(tag.getString("AllyPattern")));
        }
        if (tag.contains("OrbitRadius")) {
            orbitRadius = finiteSetting(tag.getDouble("OrbitRadius"), MIN_ORBIT_RADIUS, MAX_ORBIT_RADIUS, 64.0D);
        }
        setLargeShipMode(tag.getBoolean("LargeShipMode"));
        maxEnemyThrusters = tag.contains("MaxEnemyThrusters")
                ? Mth.clamp(tag.getInt("MaxEnemyThrusters"), 1, EnemyPropulsion.MAX_CONFIGURED_THRUSTERS) : 1;
        aiSettings = tag.contains("EnemyAi") ? EnemyAiData.read(tag.getCompound("EnemyAi")) : EnemyAiSettings.DEFAULT;
        // Current energy persists: reloading or editing the core must not grant free activations.
        skillRuntime.restoreEnergy(tag.contains("SkillEnergy") ? tag.getDouble("SkillEnergy")
                : aiSettings.energyCapacity(), aiSettings);
        backstabApproachDeadline = -1;
        backstabManeuver = null;
        rearAttackWindow = null;
        // Legacy single-speed saves migrate to equal cruise and pursuit speeds without changing their behavior.
        maxAcceleration = finiteSetting(tag.contains("MaxAcceleration") ? tag.getDouble("MaxAcceleration")
                : DEFAULT_MAX_ACCELERATION, MIN_MAX_ACCELERATION, MAX_MAX_ACCELERATION, DEFAULT_MAX_ACCELERATION);
        normalSpeed = finiteSetting(tag.contains("NormalSpeed") ? tag.getDouble("NormalSpeed")
                : tag.contains("OrbitSpeed") ? tag.getDouble("OrbitSpeed") : 8.0D, MIN_ORBIT_SPEED, MAX_ORBIT_SPEED, 8.0D);
        maxSpeed = Math.max(normalSpeed, finiteSetting(tag.contains("MaxSpeed") ? tag.getDouble("MaxSpeed")
                : normalSpeed, MIN_ORBIT_SPEED, MAX_ORBIT_SPEED, normalSpeed));
        // Migrate legacy blueprint/save values once; subsequent GUI edits already use blocks per second.
        if (tag.getInt("LinearSpeedUnitRevision") < 1) {
            normalSpeed /= 3.6D;
            maxSpeed /= 3.6D;
        }
        guidanceSpeedLimit = normalSpeed;
        pursuing = false;
    }

    @Override
    public void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put("CoreDrops", coreDrops.save(registries));
        tag.putBoolean("SpawnerDestroyed", spawnerDestroyed);
        tag.putDouble("OrbitRadius", orbitRadius);
        tag.putBoolean("LargeShipMode", largeShipMode);
        tag.putDouble("NormalSpeed", normalSpeed);
        tag.putDouble("MaxSpeed", maxSpeed);
        tag.putInt("LinearSpeedUnitRevision", 1);
        tag.putDouble("MaxAcceleration", maxAcceleration);
        tag.putInt("XirAccelerationRevision", xirAccelerationRevision);
        tag.putInt("MaxEnemyThrusters", maxEnemyThrusters);
        tag.put("EnemyAi", EnemyAiData.write(aiSettings));
        tag.putDouble("SkillEnergy", skillRuntime.energy());
    }

    @Override
    public boolean supportsLinkedPeripheralType(int type) {
        return type == TURRET_PERIPHERAL_TYPE || type == ENEMY_CANNON_PERIPHERAL_TYPE
                || type == ENEMY_THRUSTER_PERIPHERAL_TYPE;
    }

    public record TurretTarget(Vec3 point, @Nullable ServerPlayer player, @Nullable ServerSubLevel ship) { }

    private long turretTargetTick = Long.MIN_VALUE;
    private @Nullable TurretTarget turretTarget;

    // Friendly controllers reuse turret authority with ship-only acquisition.
    protected boolean canTargetPlayers() { return true; }
    protected boolean canTargetShip(ServerSubLevel ship) { return true; }
    protected double turretScanRange() { return Math.clamp(orbitRadius * 1.5D,128.0D,768.0D); }

    /** Share one IFF and visibility decision across all linked turrets per server tick. */
    public @Nullable TurretTarget getVisibleTurretTarget(ServerLevel level, ServerSubLevel ownShip) {
        if (spawnerDestroyed) return null;
        if (turretTargetTick == level.getGameTime()) return turretTarget;
        turretTargetTick = level.getGameTime();
        turretTarget = null;
        Vec3 from = ServerShipUtils.getBlockCenterWorld(ownShip, getBlockPos());
        double range = turretScanRange();
        double nearest = range * range;
        for (ServerPlayer player : level.players()) {
            if (!canTargetPlayers() || !player.isAlive() || player.isRemoved() || player.isCreative() || player.isSpectator()
                    || isInsideShipBounds(ServerShipUtils.entityWorldPosition(player), ownShip)
                    || !isHostilePlayer(player))
                continue;
            Vec3 point = ServerShipUtils.entityWorldEyePosition(player);
            double distance = from.distanceToSqr(point);
            if (distance < nearest && hasTurretSight(level, ownShip, from, point, null)) {
                nearest = distance;
                turretTarget = new TurretTarget(point, player, null);
            }
        }
        var container = SubLevelContainer.getContainer(level);
        if (container == null) return turretTarget;
        for (ServerSubLevel ship : container.getAllSubLevels()) {
            if (ship == ownShip || ship.isRemoved() || !canTargetShip(ship)
                    || !isHostileShip(ship.getUniqueId(), ship.getName()))
                continue;
            Vec3 center = ServerShipUtils.getStructureCenterWorld(ship);
            if (center == null || from.distanceToSqr(center) >= nearest) continue;
            // Sample the center and shoulders so an open frame can still be acquired.
            var bounds = ship.getPlot().getBoundingBox();
            double dx = (bounds.maxX() - bounds.minX()) * .3D;
            double dz = (bounds.maxZ() - bounds.minZ()) * .3D;
            for (Vec3 localOffset : List.of(Vec3.ZERO, new Vec3(dx, 0, 0), new Vec3(-dx, 0, 0),
                    new Vec3(0, 0, dz), new Vec3(0, 0, -dz))) {
                var offset = ship.logicalPose().transformNormal(new Vector3d(localOffset.x, localOffset.y, localOffset.z));
                Vec3 point = center.add(offset.x, offset.y, offset.z);
                if (hasTurretSight(level, ownShip, from, point, ship)) {
                    nearest = from.distanceToSqr(center);
                    turretTarget = new TurretTarget(point, null, ship);
                    break;
                }
            }
        }
        return turretTarget;
    }

    private static boolean hasTurretSight(ServerLevel level, ServerSubLevel ownShip, Vec3 from, Vec3 to,
                                          @Nullable ServerSubLevel targetShip) {
        // An armored core can see out of its own hull; terrain and other ships still occlude.
        var hit = com.kodu16.vsie.foundation.LoadedChunkRaycast.clipIgnoringUnloadedChunks(level, from, to,
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty(), context -> {
                    if (context instanceof dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension extension)
                        extension.sable$setIgnoredSubLevel(ownShip);
                });
        if (targetShip == null) return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS;
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                && ServerShipUtils.getSubLevelAtBlockPos(level, hit.getBlockPos()) == targetShip;
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    private enum TargetType {
        PLAYER,
        SHIP
    }

    private enum AttackPhase {
        ORBITING,
        AIMING,
        RETURNING
    }

    private record Target(TargetType type, UUID id) {
    }

    private record TargetView(Vec3 position, Vec3 aimPosition, Vec3 lookDirection, @Nullable UUID playerId) { }

    private record TargetMotion(Vec3 position, Vec3 aimPosition, Vec3 velocity, TargetView view) {
    }

    private record AttackWeapons(
            List<EnemyCannonBlockEntity> readyCannons,
            List<EnemyAutocannonBlockEntity> readyAutocannons,
            boolean hasActiveAutocannonBurst,
            List<EnemyCannonBlockEntity> allReadyCannons,
            List<EnemyAutocannonBlockEntity> allReadyAutocannons,
            boolean hasLinkedWeapons
    ) {
    }
}
