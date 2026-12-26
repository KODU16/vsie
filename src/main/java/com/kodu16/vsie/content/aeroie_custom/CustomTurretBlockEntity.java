package com.kodu16.vsie.content.aeroie_custom;

import com.kodu16.vsie.config.CombatDamage;

import com.kodu16.vsie.utility.NbtUtf8;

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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.google.gson.*;
import static com.kodu16.vsie.content.aeroie_custom.CustomTurretDiagnostics.data;

/** Definition-driven turret using AeroIE's shared targeting, menu and binding lifecycle. */
public final class CustomTurretBlockEntity extends AbstractTurretBlockEntity implements CustomDeviceBlockEntity {
    private static final String DEFINITION_TAG = "CustomDeviceDefinition";
    private static final String LASER_DISTANCE_PREFIX = "CustomLaserDistance";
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
    private long pendingVolleyDueTick;
    // Instance IDs expose Sable BE reconstruction separately from normal network pose updates.
    private final String diagnosticInstance = java.util.UUID.randomUUID().toString();
    private String diagnosticServerInstance = "";
    private long diagnosticServerTick = -1, lastDiagnosticFrame = -1, diagnosticEventTick = -1;
    private float diagnosticStartPitch, diagnosticStartYaw;
    private boolean diagnosticDefinitionSent;
    private JsonArray diagnosticEvents = new JsonArray();
    private final java.util.Set<String> diagnosticEventKeys = new java.util.HashSet<>();
    private int diagnosticEventsDropped;
    private final java.util.Map<String,Long> diagnosticRenderClocks = new java.util.HashMap<>();
    private boolean heavyAutomatic;
    private boolean heavyFireRequested;
    private int armedChannels;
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

    private int effectiveVolleyInterval() {
        var seat=com.kodu16.vsie.content.controlseat.automatic.AutomaticControlSeatBlockEntity.owner(
                this,getLinkedControlSeatPos(),3);
        return seat != null && !isEnergyTurret()
                ? seat.scaledWeaponInterval(definition.firepointIntervalTicks) : definition.firepointIntervalTicks;
    }

    public boolean supportsManualHeavyControl() {
        return usesHeavyControlSemantics();
    }

    public boolean usesAutomaticHeavyTarget(boolean hasSeatedPlayer, boolean viewLocked) {
        if (definition.isMining()) return false;
        return getData().fireType == 1 || (getData().fireType == 2 && viewLocked);
    }

    public boolean usesManualHeavyTarget(boolean hasSeatedPlayer, boolean viewLocked) {
        return supportsManualHeavyControl() && hasSeatedPlayer && !viewLocked
                && (getData().fireType == 0 || getData().fireType == 2);
    }

    public void modifyHeavyFireType(int fireType) {
        if (!definition.isMining() && fireType >= 0 && fireType <= 2) {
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
        // Seat updates must never switch an autonomous entity mode into ship/manual aiming.
        if (!usesHeavyControlSemantics() || aimtype == 1 || !hasControlSeatPower()) {
            return;
        }
        if (definition.isMining() && automaticTarget != null) {
            heavyAutomatic = false;
            clearControlSeatTargeting();
            heavyFireRequested = false;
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
            // An unlocked smart shot must never map a terrain hit into the previously locked plot.
            if (aimtype == 2) clearControlSeatTargeting();
            this.targetPos = manualTarget;
            this.aimtype = 0;
        } else {
            heavyAutomatic = false;
            clearControlSeatTargeting();
        }
    }

    public boolean isHeavyChannelArmed() {
        // Mining and combat mounts both obey the armed channel mask.
        return (getData().getChannelStatus() & armedChannels) != 0;
    }

    public void setDefinitionJson(String json) {
        CustomDeviceDefinition parsed = CustomDeviceDefinition.fromJson(json);
        if (!"turret".equals(parsed.deviceType)) {
            throw new IllegalArgumentException("Custom turret block requires a turret definition");
        }
        restoreDefinition(parsed);
        if (usesHeavyControlSemantics() && isEnergyTurret() && !definition.isMining()) getData().fireType = 1;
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
        float speed = getEffectiveMaxSpinSpeed();
        float beforeRenderPitch = prevxrot, beforeRenderYaw = prevyrot;
        prevxrot = renderedPitch.sample(pitch, speed, time);
        prevyrot = renderedYaw.sample(yaw, speed, time);
        traceRotation("client-render");
        diagnosticEvent("render_target",data("selectedRad",new float[]{pitch,yaw},"authoritativePose",hasSyncedRotation));
        diagnosticFrame("CLIENT_RENDER",beforeRenderPitch,beforeRenderYaw);
    }

    @Override public void modifydefaultspin(int pitch, int yaw) {
        super.modifydefaultspin(pitch, yaw);
        // Explicit diagnostics alone open a short rotation tracing window.
        if (!CustomTurretDiagnostics.enabled()) return;
        rotationTraceId = System.nanoTime(); rotationTraceUntil = rotationTraceId + 5_000_000_000L; nextRotationTrace = 0;
        com.mojang.logging.LogUtils.getLogger().info("[AeroIE Rotation] defaults accepted pos={} definition={} degrees=[{},{}] speedDeg={}",
                getBlockPos(), definition.id, defaultspinx, defaultspiny, definition.rotationSpeedDegreesPerTick);
    }

    private void traceRotation(String phase) {
        if (!CustomTurretDiagnostics.enabled() || rotationTraceUntil == 0) return;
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
        // Capture the unmodified entry pose so a return-to-default step is visible in the same tick's trace.
        diagnosticStartPitch = xRot0; diagnosticStartYaw = yRot0;
        // Manual-heavy mode bypasses the base tick, but must still clear linked local FE.
        refreshPowerSource();
        // Freeze the current pose even when no target is present. Never enter autonomous targeting.
        if (definition.isMining() && (!hasAmmoReady() || isEnemyControlled()
                || com.kodu16.vsie.content.controlseat.automatic.AutomaticControlSeatBlockEntity.owner(
                        this, getLinkedControlSeatPos(), 3) != null)) {
            targetDistance = 0;
            if (level != null && !level.isClientSide && clearLaserDistances()) sendData();
            return;
        }
        if (!isEnemyControlled() && usesHeavyControlSemantics() && !heavyAutomatic && aimtype != 1) {
            tickManualHeavyControl();
        } else {
            super.tick();
        }
        // Restore blueprint audio without waiting for the component to enter the camera frustum.
        if (level != null && level.isClientSide && !definition.fireSound.isBlank())
            com.kodu16.vsie.integration.blueprint.BlueprintAssetsClient.ensure(getBlockPos(), definition);
        if (level == null || level.isClientSide) {
            return;
        }
        traceRotation("server-tick");
        tickPendingProjectileVolley();
        diagnosticFrame("SERVER_TICK",diagnosticStartPitch,diagnosticStartYaw);
        if (targetDistance <= 0.0D && clearLaserDistances()) {
            sendData();
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        diagnosticFrame("LOAD",xRot0,yRot0);
        if (level != null && !level.isClientSide) {
            // Function: validate deleted external OBJ files once when the placed custom device loads.
            CustomDeviceResourceGuard.removePlacedDeviceIfMissingObj(level, worldPosition, definition);
        }
    }

    private void diagnosticEvent(String event, JsonObject details) {
        if (!CustomTurretDiagnostics.enabled() || level == null) return;
        long tick = level.getGameTime();
        if (diagnosticEventTick != tick) { diagnosticEventTick = tick; diagnosticEventKeys.clear(); }
        if (!diagnosticEventKeys.add(event + details.toString())) return;
        if (diagnosticEvents.size() >= 64) { diagnosticEventsDropped++; return; }
        diagnosticEvents.add(data("event",event,"tick",tick,"details",details));
    }

    @Override protected void traceTargetSearch(String kind,int candidates,Vec3 minimum,Vec3 maximum) {
        diagnosticEvent("target_search",data("kind",kind,"acceptedCandidates",candidates,"worldMinimum",minimum,"worldMaximum",maximum));
    }
    @Override protected void traceTargetDecision(String kind,Object target,String reason,Vec3 point) {
        if (!CustomTurretDiagnostics.enabled()) return;
        String id = target instanceof net.minecraft.world.entity.Entity entity ? entity.getUUID().toString()
                : target instanceof SubLevel ship ? ship.getUniqueId().toString() : String.valueOf(target);
        var entity = target instanceof net.minecraft.world.entity.Entity candidate ? candidate : null;
        diagnosticEvent("target_decision",data("kind",kind,"targetId",id,"reason",reason,"worldPoint",point,
                "entityType",entity == null ? null : BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()),
                "entityCategory",entity == null ? null : entity.getType().getCategory(),"entityRawPosition",entity == null ? null : entity.position(),
                "creativePlayer",entity instanceof net.minecraft.world.entity.player.Player player && player.isCreative(),
                "distanceFromAimOrigin",point == null ? null : point.distanceTo(currentworldpos)));
    }
    @Override protected void traceTargetVisibility(String kind,Vec3 from,Vec3 to,BlockHitResult hit,boolean accepted) {
        diagnosticEvent("visibility_ray",data("kind",kind,"fromWorld",from,"toWorld",to,"accepted",accepted,
                "hitType",hit.getType(),"hitPoint",hit.getLocation(),"hitBlock",hit.getBlockPos().toShortString()));
    }
    @Override public void returnToDefaultRotation() {
        diagnosticEvent("return_default",data("reason","no_valid_target_or_empty_manual_target","aimType",aimtype,
                "beforeRad",new float[]{xRot0,yRot0},"defaultsDeg",new int[]{defaultspinx,defaultspiny},
                "targetEntity",targetentity == null ? null : targetentity.getUUID(),
                "targetShip",getSelectedTargetShip() == null ? null : getSelectedTargetShip().getUniqueId()));
        super.returnToDefaultRotation();
    }

    /** Capture the actual renderer matrix so stable angles can be distinguished from a resetting Sable render pose. */
    public void diagnosticRenderContext(String phase,org.joml.Matrix4f pose,Vec3 camera) {
        if(!CustomTurretDiagnostics.enabled() || level==null || !level.isClientSide)return;
        long clock=System.nanoTime()/50_000_000L;
        long previous=diagnosticRenderClocks.getOrDefault(phase,Long.MIN_VALUE/2);
        if(clock-previous<com.kodu16.vsie.config.CustomDeviceServerConfig.customTurretDiagnosticIntervalTicks())return;
        diagnosticRenderClocks.put(phase,clock);
        CustomTurretDiagnostics.record(level,getBlockPos(),diagnosticInstance,"RENDER_"+phase,
                data("matrixColumnMajor",pose.get(new float[16]),"cameraWorld",camera,"renderRad",new float[]{prevxrot,prevyrot},
                        "actualRad",new float[]{xRot0,yRot0},"serverPoseTick",diagnosticServerTick,"serverInstance",diagnosticServerInstance));
    }

    private JsonObject diagnosticSnapshot() {
        SubLevel ship = level == null ? null : ServerShipUtils.getSubLevelAtBlockPos(level,getBlockPos());
        JsonObject result = data("definition",definition.id,"componentId",definition.componentId,"definitionHash",definitionJson.hashCode(),
                "assetSource",definition.assetSource,"facing",getBlockState().getValue(com.kodu16.vsie.content.turret.AbstractTurretBlock.FACING),
                "ship",ship == null ? null : ship.getUniqueId(),"cachedPos",pos == null ? null : pos.toShortString(),"onShipFlag",onShip,
                "actualRad",new float[]{xRot0,yRot0},"renderRad",new float[]{prevxrot,prevyrot},"targetFieldsRaw",new float[]{targetxrot,targetyrot},
                "defaultsDeg",new int[]{defaultspinx,defaultspiny},"speedDegPerTick",definition.rotationSpeedDegreesPerTick,
                "axisLocked",new boolean[]{xOK,yOK},"limitsDeg",new int[]{getData().aimLimitMinX,getData().aimLimitMaxX,getData().aimLimitMinY,getData().aimLimitMaxY},
                "aimType",aimtype,"targetConfigRegister",getData().configRegister,"targetStatus",getData().getTargetStatus(),
                "enemyShipCandidates",getData().enemyShipsData.size(),"targetWorld",targetPos,"aimOriginWorld",currentworldpos,
                "muzzleWorld",getTurretAimOriginWorld(),"barrelDirectionWorld",getCurrentBarrelDirectionWorld(),
                "targetEntity",targetentity == null ? null : targetentity.getUUID(),"entityRawPosition",targetentity == null ? null : targetentity.position(),
                "targetShip",getSelectedTargetShip() == null ? null : getSelectedTargetShip().getUniqueId(),
                "activeMuzzle",currentProjectileFirepoint(),"volleyIndex",pendingVolleyIndex,"volleyDelay",pendingVolleyDelay,
                "linkedSeat",getLinkedControlSeatPos().toShortString(),"powerMode",getControlSeatPowerMode(),
                "seatPower",hasControlSeatPower(),"ammoReady",hasAmmoReady(),"energyReady",hasStandaloneEnergyForShot(),"cooldownReady",isFireCooldownReady(),
                "projectileFx",definition.projectileFx.fx,"heavyAutomatic",heavyAutomatic,"hasSyncedRotation",hasSyncedRotation,
                "serverPoseTick",level != null && !level.isClientSide ? level.getGameTime() : diagnosticServerTick,
                "serverInstance",level != null && !level.isClientSide ? diagnosticInstance : diagnosticServerInstance,
                "lastNbtServerTick",diagnosticServerTick,"lastNbtServerInstance",diagnosticServerInstance);
        if(ship != null) {
            var pose=ship.logicalPose();var p=pose.position();var q=pose.orientation();var scale=pose.scale();
            result.add("shipPose",data("position",new double[]{p.x(),p.y(),p.z()},"quaternionXYZW",new double[]{q.x(),q.y(),q.z(),q.w()},
                    "scale",new double[]{scale.x(),scale.y(),scale.z()}));
        }
        return result;
    }
    private void diagnosticFrame(String phase,float beforePitch,float beforeYaw) {
        if (!CustomTurretDiagnostics.enabled() || level == null) return;
        long clock = level.isClientSide ? System.nanoTime()/50_000_000L : level.getGameTime();
        int interval=com.kodu16.vsie.config.CustomDeviceServerConfig.customTurretDiagnosticIntervalTicks();
        if(lastDiagnosticFrame >= 0 && clock >= lastDiagnosticFrame && clock-lastDiagnosticFrame < interval) return;
        lastDiagnosticFrame=clock;
        if(!diagnosticDefinitionSent) {
            diagnosticDefinitionSent=true;JsonArray bones=new JsonArray();
            for(var bone:definition.bones) bones.add(data("id",bone.id,"parent",bone.parent,"model",bone.model,
                    "position",bone.position,"pivot",bone.pivot,"rotationDeg",bone.rotation,"scale",bone.scale));
            CustomTurretDiagnostics.record(level,getBlockPos(),diagnosticInstance,"DEFINITION",data("id",definition.id,"componentId",definition.componentId,
                    "assetSource",definition.assetSource,"nativeModel",definition.geckoModel,"bones",bones,"firepoints",definition.firepointCount));
        }
        JsonObject state=diagnosticSnapshot();state.add("entryAnglesRad",data("pitch",beforePitch,"yaw",beforeYaw));
        state.add("events",diagnosticEvents);state.addProperty("eventsDropped",diagnosticEventsDropped);
        CustomTurretDiagnostics.record(level,getBlockPos(),diagnosticInstance,phase,state);
        diagnosticEvents=new JsonArray();diagnosticEventsDropped=0;
    }

    private void tickManualHeavyControl() {
        Level level = getLevel();
        if (level == null || level.isClientSide) {
            return;
        }
        currentworldpos = getTurretAimOriginWorld();
        // Manual custom-heavy mode bypasses the common tick and needs the same power/target ownership gate.
        if (!hasControlSeatPower()) {
            diagnosticEvent("power_gate",data("reason","linked_seat_unpowered","linkedSeat",getLinkedControlSeatPos().toShortString()));
            clearControlSeatTargeting(); tickFireCooldown(false); returnToDefaultRotation();
            setAnimData(XROT,xRot0); setAnimData(YROT,yRot0); markUpdated();
            return;
        }
        if (isEnergyTurret() && (!heavyFireRequested || !isHeavyChannelArmed() || targetPos == null
                || targetPos.equals(Vec3.ZERO))) targetDistance = 0;
        tickFireCooldown(heavyFireRequested);
        if (targetPos == null || targetPos.equals(Vec3.ZERO)) {
            returnToDefaultRotation();
        } else {
            double[] angles = computeTargetAimAngles(targetPos);
            if (angles != null) {
                targetxrot = (float) angles[0];
                targetyrot = (float) angles[1];
                xRot0 = closestReachableX(xRot0, getEffectiveMaxSpinSpeed(), targetxrot);
                yRot0 = closestReachableY(yRot0, getEffectiveMaxSpinSpeed(), targetyrot);
                if (isEnergyTurret() && (!xOK || !yOK)) targetDistance = 0;
                if (xOK && yOK && heavyFireRequested && isHeavyChannelArmed()
                        && isFireCooldownReady() && canShootCurrentTarget() && consumeAmmoForShot()) {
                    if (isEnergyTurret()) {
                        targetDistance = currentworldpos.distanceTo(targetPos);
                        fireEnergyVolley(null);
                        consumeStandaloneEnergyForShot();
                    } else beginProjectileVolley(targetPos);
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
        if (getLevel() != null) {
            Vec3 muzzle = resolveFirepointWorld(currentProjectileFirepoint());
            if (muzzle != null) return muzzle;
        }
        return super.getTurretAimOriginWorld();
    }

    @Override
    protected double[] computeTargetAimAngles(Vec3 targetWorldPos) {
        return computeTargetAimAngles(targetWorldPos,currentProjectileFirepoint());
    }

    private double[] computeTargetAimAngles(Vec3 targetWorldPos,int firepointIndex) {
        // Energy beams need the same raised/off-center muzzle solver as projectile barrels.
        if (getLevel() == null) return super.computeTargetAimAngles(targetWorldPos);
        SubLevel ship = ServerShipUtils.getSubLevelAtBlockPos(getLevel(),getBlockPos());
        // Select the double-vector Sable overload before subtracting multi-million-block plot coordinates.
        Vector3d local = new Vector3d(targetWorldPos.x,targetWorldPos.y,targetWorldPos.z);
        if (ship != null) local = ship.logicalPose().transformPositionInverse(local,new Vector3d());
        local.sub(getBlockPos().getX(),getBlockPos().getY(),getBlockPos().getZ());
        double[] solution = CustomTurretFirepointTransform.aimAngles(definition,firepointIndex,local,
                getBlockState().getValue(com.kodu16.vsie.content.turret.AbstractTurretBlock.FACING).getSerializedName(),xRot0,yRot0);
        diagnosticEvent("angle_solution",data("muzzle",firepointIndex,"targetWorld",targetWorldPos,
                "targetBlockLocal",new double[]{local.x,local.y,local.z},"seedRad",new float[]{xRot0,yRot0},"solutionRad",solution));
        return solution;
    }

    @Override
    protected Vec3 getTargetVisibilityOriginWorld(Vec3 target) {
        // Moving muzzle offsets must not repeatedly acquire/drop a target while the turret turns toward it.
        // Acquisition stays on the first muzzle; advancing a volley must not revoke an otherwise visible target.
        double[] angles = computeTargetAimAngles(target,1);
        if (angles == null) return getTurretAimOriginWorld();
        return firepointWorldAt(1, (float)angles[0], (float)angles[1]);
    }

    @Override
    protected void configureEntityTargetClipContext(ClipContext context) {
        // Match the projectile flight manager: shots ignore their launch ship, but still test other ships/terrain.
        SubLevel own = ServerShipUtils.getSubLevelAtBlockPos(getLevel(), getBlockPos());
        if (own != null && context instanceof dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension extension)
            extension.sable$setIgnoredSubLevel(own);
    }

    private Vec3 firepointWorldAt(int index, float pitch, float yaw) {
        var point = CustomTurretFirepointTransform.blockFirepoint(definition,index,
                getBlockState().getValue(com.kodu16.vsie.content.turret.AbstractTurretBlock.FACING).getSerializedName(),pitch,yaw);
        Vec3 local = new Vec3(getBlockPos().getX()+(double)point.x,getBlockPos().getY()+(double)point.y,getBlockPos().getZ()+(double)point.z);
        SubLevel ship = ServerShipUtils.getSubLevelAtBlockPos(getLevel(),getBlockPos());
        if (ship == null) return local;
        Vector3d world = ship.logicalPose().transformPosition(new Vector3d(local.x,local.y,local.z),new Vector3d());
        return new Vec3(world.x,world.y,world.z);
    }

    @Override
    protected Vec3 getBarrelDirectionWorldForAngles(float pitch, float yaw) {
        var direction = CustomTurretFirepointTransform.blockDirection(definition,currentProjectileFirepoint(),
                getBlockState().getValue(com.kodu16.vsie.content.turret.AbstractTurretBlock.FACING).getSerializedName(),pitch,yaw);
        Vec3 local = new Vec3(direction.x,direction.y,direction.z);
        SubLevel ship = ServerShipUtils.getSubLevelAtBlockPos(getLevel(),getBlockPos());
        if (ship == null) return local.normalize();
        Vector3d world = ship.logicalPose().transformNormal(new Vector3d(local.x,local.y,local.z)).normalize();
        return new Vec3(world.x,world.y,world.z);
    }

    @Override public float closestReachableX(float current, float speed, float target) {
        // Normalize before the base Java remainder, which otherwise chooses a long reverse arc below -PI.
        return super.closestReachableX(current,speed,current+CustomTurretRuntimePose.angularDelta(current,target));
    }
    @Override public float closestReachableY(float current, float speed, float target) {
        return super.closestReachableY(current,speed,current+CustomTurretRuntimePose.angularDelta(current,target));
    }

    private boolean isCurrentMuzzlePathClear() {
        Vec3 from = resolveFirepointWorld(currentProjectileFirepoint());
        if (from == null || targetPos == null || targetPos.equals(Vec3.ZERO)) return false;
        if (isEnemyControlled()) return hasClearEnemyMuzzle(from);
        var hit = LoadedChunkRaycast.clipIgnoringUnloadedChunks(getLevel(),from,targetPos,ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,CollisionContext.empty(),this::configureEntityTargetClipContext);
        SubLevel selected = getSelectedTargetShip();
        boolean accepted = hit.getType() == HitResult.Type.MISS
                || selected != null && ServerShipUtils.getSubLevelAtBlockPos(getLevel(),hit.getBlockPos()) == selected;
        diagnosticEvent("fire_occlusion",data("muzzle",currentProjectileFirepoint(),"fromWorld",from,"toWorld",targetPos,
                "accepted",accepted,"hitType",hit.getType(),"hitPoint",hit.getLocation(),"hitBlock",hit.getBlockPos().toShortString()));
        return accepted;
    }

    private boolean isProjectileBarrelAligned() {
        if (isEnergyTurret()) return true;
        Vec3 barrel = getCurrentBarrelDirectionWorld();
        Vec3 muzzle = resolveFirepointWorld(currentProjectileFirepoint());
        // Recheck after the current tick's rotation; stale xOK/yOK flags alone cannot authorize a shell.
        boolean aligned = barrel != null && muzzle != null && targetPos != null
                && com.kodu16.vsie.content.turret.TurretAimPrediction.isAligned(
                new Vector3d(muzzle.x,muzzle.y,muzzle.z), new Vector3d(targetPos.x,targetPos.y,targetPos.z),
                new Vector3d(barrel.x,barrel.y,barrel.z));
        double error = barrel == null || muzzle == null || targetPos == null ? Double.NaN
                : Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,barrel.dot(targetPos.subtract(muzzle).normalize())))));
        diagnosticEvent("barrel_alignment",data("muzzle",currentProjectileFirepoint(),"muzzleWorld",muzzle,
                "barrelDirectionWorld",barrel,"targetWorld",targetPos,"errorDeg",error,"aligned",aligned));
        return aligned;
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

    private final MiningOutput miningOutput = new MiningOutput();

    public net.neoforged.neoforge.items.IItemHandler logisticsHandler() {
        return definition.isMining() ? MiningOutput.extractionOnly(this) : getItemHandler();
    }

    // Expose the persisted output slots, but never use the contents as ammunition.
    @Override public boolean hasAmmoInventorySlots() {
        return definition.isMining() || super.hasAmmoInventorySlots();
    }

    @Override protected boolean hasAmmoReady() {
        return definition.isMining() ? miningOutput.ready(this) : super.hasAmmoReady();
    }

    @Override protected boolean consumeAmmoForShot() {
        return definition.isMining() ? miningOutput.ready(this) : super.consumeAmmoForShot();
    }

    @Override
    public boolean isEnergyTurret() {
        return definition.usesBeam();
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
        // The base tick stepped rotation after acquiring the target; ship-shot validation must use this new muzzle.
        currentworldpos = getTurretAimOriginWorld();
        // Preserve the existing short-circuit order while naming the first gate that rejected this shot.
        String reason;
        if(pendingVolleyIndex != 0)reason="volley_pending";
        else if(!isProjectileBarrelAligned())reason="barrel_not_aligned";
        else if(!isEnergyTurret() && !isCurrentMuzzlePathClear())reason="muzzle_path_blocked";
        else if(!isEnemyControlled() && usesHeavyControlSemantics() && heavyAutomatic && !isHeavyChannelArmed())reason="heavy_channel_not_armed";
        else reason=super.canShootCurrentTarget()?"allowed":"ammo_or_energy_unavailable";
        diagnosticEvent("fire_gate",data("reason",reason,"muzzle",currentProjectileFirepoint()));
        return reason.equals("allowed");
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
            if (definition.isMining() && !hasAmmoReady()) {
                java.util.Arrays.fill(laserDistances, index - 1, laserDistances.length, 0.0D);
                break;
            }
            if (firepoint == null || isEnemyControlled() && !hasClearEnemyMuzzle(firepoint)) {
                laserDistances[index - 1] = 0.0D;
                continue;
            }
            fired = true;
            playPointFx(index, firepoint);
            // Each mining rail follows its own parallel bore, even when the reticle is on a single block.
            Vec3 end = targetPos;
            if (definition.isMining()) {
                Vec3 axis = getCurrentBarrelDirectionWorld();
                if (axis == null) continue;
                end = firepoint.add(axis.normalize().scale(firepoint.distanceTo(targetPos) + 1.0D));
            } else if (entityTarget == null && !heavyAutomatic && aimtype == 0) {
                end = targetPos.add(targetPos.subtract(firepoint).normalize().scale(0.05D));
            }
            BeamImpact impact = traceBeam(level, firepoint, end, entityTarget);
            laserDistances[index - 1] = impact.position.distanceTo(firepoint);
            var profile = CombatDamage.custom(definition);
            if (definition.isMining() && level instanceof net.minecraft.server.level.ServerLevel server) {
                if (impact.block != null) profile.area(server,impact.block,0,
                        pos -> miningOutput.mine(server,pos,definition.fortuneLevel,this));
            } else if (impact.entity != null) {
                profile.hit(impact.entity,level.damageSources().generic(),15);
                profile.blast(level,null,impact.position,0);
            } else if (impact.block != null) {
                if (breaksBlocksEnabled()) profile.area(level,impact.block,0,p -> breakTurretTargetBlockAsMined(level,p));
                profile.blast(level,null,impact.position,0);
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
        // Match target validation and projectile launch: the containing sublevel is not an external obstruction.
        BlockHitResult blockHit = LoadedChunkRaycast.clipBeam(
                level, from, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty(),
                this::configureEntityTargetClipContext);
        Vec3 blockPosition = blockHit.getType() == HitResult.Type.BLOCK ? blockHit.getLocation() : target;
        if (entityTarget == null && aimtype == 0 && !definition.isMining()) {
            var contact = CombatDamage.firstLiving(level,from,blockPosition);
            if (contact != null && contact.getEntity() instanceof LivingEntity living)
                return new BeamImpact(contact.getLocation(),living,null);
        }
        if (entityTarget != null && entityTarget.isAlive() && !entityTarget.isRemoved()) {
            Optional<Vec3> intercept = entityTarget.getBoundingBox().inflate(0.05D).clip(from, target);
            if (intercept.isPresent() && intercept.get().distanceToSqr(from) <= blockPosition.distanceToSqr(from) + 1.0E-6D) {
                return new BeamImpact(intercept.get(), entityTarget, null);
            }
        }
        return new BeamImpact(blockPosition, null,
                blockHit.getType() == HitResult.Type.BLOCK ? blockHit.getBlockPos() : null);
    }

    private boolean enemyProjectileVolley;

    private void beginProjectileVolley(Vec3 target) {
        if (target == null || target.equals(Vec3.ZERO)) {
            return;
        }
        if (!launchProjectile(1)) {
            return;
        }
        queueFireAnimation();
        if (definition.firepointCount > 1) {
            enemyProjectileVolley = isEnemyControlled();
            pendingVolleyIndex = 2;
            pendingVolleyDelay = effectiveVolleyInterval();
            // The first queued barrel must wait the full interval even when this tick started the volley.
            pendingVolleyDueTick = getLevel().getGameTime() + effectiveVolleyInterval();
        }
    }

    private void tickPendingProjectileVolley() {
        // Losing seat power cancels unsent barrels rather than letting a stored volley finish.
        if (isEnergyTurret() || pendingVolleyIndex == 0) {
            return;
        }
        // A queued NPC barrel cannot continue after obstruction, target loss or unlinking.
        if (!permitsPendingEnemyShot(enemyProjectileVolley)
                || !enemyProjectileVolley && !hasControlSeatPower()) { clearPendingVolley(); return; }
        pendingVolleyDelay = (int) Math.max(0L, pendingVolleyDueTick - getLevel().getGameTime());
        if (pendingVolleyDelay > 0) {
            return;
        }
        // A moving target may leave the barrel axis between shots in a multi-muzzle volley.
        if (!isProjectileBarrelAligned()) return;
        // Skip a blocked remaining volley rather than coupling its muzzle to target loss/default-pose cycling.
        if (!isCurrentMuzzlePathClear()) { clearPendingVolley(); return; }
        if (!enemyProjectileVolley && !consumeAmmoForShot()) {
            clearPendingVolley();
            return;
        }
        if (!launchProjectile(pendingVolleyIndex)) return;
        pendingVolleyIndex++;
        if (pendingVolleyIndex > definition.effectiveFirepointCount()) {
            clearPendingVolley();
        } else {
            pendingVolleyDelay = effectiveVolleyInterval();
            pendingVolleyDueTick = getLevel().getGameTime() + effectiveVolleyInterval();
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
        boolean spawned = com.kodu16.vsie.foundation.projectile.ProjectileFlightManager.spawn(projectile);
        diagnosticEvent("projectile_spawn",data("muzzle",firepointIndex,"positionWorld",firepoint,"directionWorld",direction,
                "spawnAccepted",spawned,"projectileFx",definition.projectileFx.fx,"speedBlocksPerSecond",definition.projectileSpeedBlocksPerSecond));
        return true;
    }

    private void queueFireAnimation() {
        // One GeckoLib trigger per successful volley, never replay a saved pulse on load.
        if (!definition.fireAnimation.isBlank()) triggerAnim("custom_fire", "shoot");
        setChanged();
        sendData();
    }

    private void playPointFx(int firepointIndex, Vec3 firepoint) {
        // Every actual muzzle discharge emits audio independently of optional Photon FX.
        CustomSoundResources.fire(level, definition.fireSound, firepoint);
        CustomDeviceDefinition.Bone bone = definition.findBone("firepoint" + firepointIndex);
        if (bone == null || !bone.pointFx.isEnabled()) {
            return;
        }
        Vec3 barrel = getCurrentBarrelDirectionWorld();
        Vector3d direction = barrel == null ? new Vector3d(0,0,1) : new Vector3d(barrel.x,barrel.y,barrel.z);
        ModNetworking.sendToAll(new FxPositionS2CPacket(
                bone.pointFx.resourceLocation(), firepoint.x, firepoint.y, firepoint.z,
                CustomFxTransform.rotationForDirection(bone.pointFx, direction),
                CustomFxTransform.scaleVector(bone.pointFx), false, true));
    }

    private @Nullable Vec3 resolveFirepointWorld(int index) {
        Vector3d sampled = sampledFirepoints.get(index);
        Level level = getLevel();
        if (level != null) {
            // All turret types resolve authored muzzle pivots on the server, independently of visual interpolation.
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
        if (subLevel == null) return local;
        Vector3d world = subLevel.logicalPose().transformPosition(new Vector3d(local.x,local.y,local.z),new Vector3d());
        return new Vec3(world.x,world.y,world.z);
    }

    private void clearPendingVolley() {
        pendingVolleyIndex = 0;
        pendingVolleyDelay = 0;
        pendingVolleyDueTick = 0;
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
        NbtUtf8.put(tag, DEFINITION_TAG, definitionJson);
        // Pair received client poses with the exact server tick and server runtime instance that authored them.
        tag.putLong("CustomAimServerTick",level == null ? -1 : level.getGameTime());
        tag.putString("CustomAimRuntimeInstance",diagnosticInstance);
        tag.putInt("HeavyFireType", getData().fireType);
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
        boolean initialPose = !receivedBarrelPose || !clientPacket;
        float beforePitch=xRot0,beforeYaw=yRot0;
        super.read(tag, registries, clientPacket);
        diagnosticServerTick=tag.contains("CustomAimServerTick")?tag.getLong("CustomAimServerTick"):-1;
        diagnosticServerInstance=tag.getString("CustomAimRuntimeInstance");
        if (tag.contains(DEFINITION_TAG)) {
            try {
                // Function: embedded definitions survive chunk and Sable NBT reconstruction.
                restoreDefinitionJson(NbtUtf8.get(tag, DEFINITION_TAG));
            } catch (IllegalArgumentException ignored) {
                // Invalid migrated data leaves the safe fallback definition loaded.
            }
        }
        // Old energy definitions were automatic-only. Preserve that behavior until the mode is changed.
        if (!definition.isMining()) getData().fireType = tag.contains("HeavyFireType")
                ? Math.floorMod(tag.getInt("HeavyFireType"), 3) : (isEnergyTurret() ? 1 : 0);
        if (tag.contains(ACTUAL_PITCH_TAG) && tag.contains(ACTUAL_YAW_TAG)) {
            float pitch = tag.getFloat(ACTUAL_PITCH_TAG), yaw = tag.getFloat(ACTUAL_YAW_TAG);
            if (Float.isFinite(pitch) && Float.isFinite(yaw)) {
                xRot0 = pitch; yRot0 = yaw; hasSyncedRotation = true;
            }
        }
        if (receivedBarrelPose) {
            hasSyncedRotation = true;
            if (initialPose) { renderedPitch.reset(); renderedYaw.reset(); }
        }
        long trace = tag.getLong(ROTATION_TRACE_TAG);
        if (CustomTurretDiagnostics.enabled() && clientPacket && trace != 0 && trace != rotationTraceId) {
            rotationTraceId = trace; rotationTraceUntil = System.nanoTime() + 5_000_000_000L; nextRotationTrace = 0;
            com.mojang.logging.LogUtils.getLogger().info("[AeroIE Rotation] client-received pos={} actualRad=[{},{}] syncedPose={}",
                    getBlockPos(), xRot0, yRot0, hasSyncedRotation);
        }
        ensureLaserDistanceSize();
        for (int index = 0; index < laserDistances.length; index++) {
            String key = LASER_DISTANCE_PREFIX + (index + 1);
            laserDistances[index] = tag.contains(key) ? tag.getDouble(key) : 0.0D;
        }
        if(CustomTurretDiagnostics.enabled()) CustomTurretDiagnostics.record(level,getBlockPos(),diagnosticInstance,"NBT_READ",
                data("clientPacket",clientPacket,"incomingHasPose",tag.contains(ACTUAL_PITCH_TAG) && tag.contains(ACTUAL_YAW_TAG),
                        "beforeRad",new float[]{beforePitch,beforeYaw},"afterRad",new float[]{xRot0,yRot0},
                        "serverPoseTick",diagnosticServerTick,"serverInstance",diagnosticServerInstance,"definition",definition.id,"definitionHash",definitionJson.hashCode()));
    }

    private void restoreDefinitionJson(String json) {
        CustomDeviceDefinition parsed = CustomDeviceDefinition.fromJson(json);
        restoreDefinition(parsed);
    }

    private void restoreDefinition(CustomDeviceDefinition parsed) {
        String restoredJson = parsed.toJson();
        // Repeated block updates must not restart an in-progress visual interpolation.
        if (!definitionJson.equals(restoredJson)) {
            diagnosticEvent("definition_changed",data("oldHash",definitionJson.hashCode(),"newHash",restoredJson.hashCode()));
            diagnosticDefinitionSent=false; renderedPitch.reset(); renderedYaw.reset();
        }
        definition = parsed;
        if (definition.isMining()) expandMiningStorage();
        if (definition.isMining()) {
            getData().fireType = 0;
            aimtype = 0;
            heavyAutomatic = false;
        }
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
        controllers.add(new CustomFireController<>(this));
    }

    private record BeamImpact(Vec3 position, @Nullable LivingEntity entity, @Nullable BlockPos block) {
    }
}
