package com.kodu16.vsie.content.controlseat.automatic;

import com.kodu16.vsie.content.misc.enemy_core.EnemyCoreBlockEntity;
import com.kodu16.vsie.content.shield.*;
import com.kodu16.vsie.content.thruster.AbstractThrusterBlockEntity;
import com.kodu16.vsie.content.weapon.AbstractWeaponBlockEntity;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.network.fx.FxPositionS2CPacket;
import com.kodu16.vsie.registries.ModNetworking;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** An unmanned linked controller drives a hull directly and owns its hit-count shield. */
public class AutomaticControlSeatBlockEntity extends EnemyCoreBlockEntity {
    public static final double CRUISE_SPEED = 10.0;
    private int shieldCapacity = 20;
    private int shieldHits = 20;
    private int recoveryTicks = 200;
    private int recoveryRemaining;
    private boolean shieldOpened;
    private double weaponStrength = 1.0D;
    private boolean weaponStrengthConfigured;
    private org.joml.Quaterniond initialOrientation;

    public AutomaticControlSeatBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type,pos,state);
        setEnemy("XIR");
        setAlly("EAS");
    }

    @Override public boolean supportsLinkedPeripheralType(int type) { return type >= 0 && type <= 10; }
    @Override protected boolean canTargetPlayers() { return false; }
    @Override protected double turretScanRange() { return 4096; }
    @Override protected boolean canTargetShip(ServerSubLevel ship) {
        return !com.kodu16.vsie.integration.spawner.SpawnerDestructionCompat.isDestroyed(ship);
    }

    /** Both the controller and the peripheral must confirm a link on the same live ship. */
    public static AutomaticControlSeatBlockEntity owner(BlockEntity peripheral, BlockPos pos, int type) {
        if (!(peripheral.getLevel() instanceof ServerLevel level) || !level.isLoaded(pos)
                || !(level.getBlockEntity(pos) instanceof AutomaticControlSeatBlockEntity seat)
                || seat.isRemoved() || seat.isSpawnerDestroyed()
                || !seat.hasLinkedPeripheral(Vec3.atLowerCornerOf(peripheral.getBlockPos()),type)) return null;
        var own=ServerShipUtils.getSubLevelAtBlockPos(level,pos);
        return own != null && own == ServerShipUtils.getSubLevelAtBlockPos(level,peripheral.getBlockPos())
                ? seat : null;
    }

    /** Reads the configured armament multiplier, defaulting spawned EAS patrol hulls by blueprint. */
    public double weaponStrength() {
        var own=ship();
        if (!weaponStrengthConfigured && own != null) {
            var tag = own.getUserDataTag();
            if (tag != null && tag.getBoolean("sablespawner:eas_patrol")) {
                var label = tag.getCompound("vsie:spawner_ship_label");
                String blueprint = label.getString("Blueprint").toLowerCase(java.util.Locale.ROOT);
                weaponStrength = blueprint.contains("hauler") ? 0.15D : 0.3D;
            }
        }
        return weaponStrength;
    }

    /** Converts the strength multiplier into a safe integer firing interval. */
    public int scaledWeaponInterval(int ticks) {
        return Math.max(1, (int)Math.ceil(Math.max(1, ticks) / weaponStrength()));
    }

    /** Applies the configured reduced range only to linked non-energy armament. */
    public float scaleWeaponRange(float range) {
        return (float)(range * weaponStrength());
    }

    @Override public void onLoad() {
        super.onLoad();
        ShieldPreflight.register(this,this::shieldTarget);
    }

    private ServerSubLevel ship() {
        var sub=level == null ? null : ServerShipUtils.getSubLevelAtBlockPos(level,worldPosition);
        return sub instanceof ServerSubLevel server && !server.isRemoved() ? server : null;
    }

    @Override public void serverTick() {
        if (!(level instanceof ServerLevel server)) return;
        var ship=ship();
        if (ship == null || isSpawnerDestroyed()) return;
        if (com.kodu16.vsie.integration.spawner.SpawnerDestructionCompat.isDestroyed(ship)) {
            markSpawnerDestroyed();
            return;
        }
        // Capture once in the owning world frame; never rebase after a collision or save reload.
        if (initialOrientation == null) {
            initialOrientation = new org.joml.Quaterniond(ship.logicalPose().orientation()).normalize();
            setChanged();
        }
        // Remaining ticks survive saving and do not expire while the server is offline.
        if (recoveryRemaining > 0) {
            recoveryRemaining--;
            setChanged();
        }
        if (recoveryRemaining == 0 && shieldHits == 0) {
            shieldHits=shieldCapacity;
            shieldOpened=false;
            sendData();
        }
        if (shieldHits > 0 && !shieldOpened) {
            var center=ServerShipUtils.getStructureCenterWorld(ship);
            if (center != null) {
                playFx("shield_open",center,new Quaternionf(),(float)(shieldRadius(ship)/8.0));
                shieldOpened=true;
            }
        }
        // Match other autonomous controllers: a loaded patrol keeps its own physics plot active.
        com.kodu16.vsie.foundation.ControllerSubLevelPolicy.ensureForceLoaded(ship);
        var planetFacing=getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        if (com.kodu16.vsie.integration.deepspace.PlanetExclusion.enforce(ship,
                new Vector3d(-planetFacing.getStepX(),0,-planetFacing.getStepZ()))) return;
        var body=RigidBodyHandle.of(ship);
        var mass=ship.getMassTracker();
        if (body != null && body.isValid() && mass != null && !mass.isInvalid()) {
            var facing=getBlockState().getValue(HorizontalDirectionalBlock.FACING);
            Vector3d desired=ship.logicalPose().orientation().transform(
                    new Vector3d(facing.getStepX(),0,facing.getStepZ())).mul(-CRUISE_SPEED);
            if (com.kodu16.vsie.integration.deepspace.PlanetExclusion.enforce(ship,
                    new Vector3d(-facing.getStepX(),0,-facing.getStepZ()),desired)) return;
            Vector3d impulse=desired.sub(body.getLinearVelocity(new Vector3d())).mul(mass.getMass());
            var gravity=DimensionPhysicsData.getGravity(server,ship.logicalPose().position(),new Vector3d());
            impulse.fma(-mass.getMass()/20.0,gravity);
            ServerShipUtils.applyWorldForceAndTorqueAtCenterOfMass(ship,impulse,headingImpulse(ship,body));
        }
        // Links keep normal peripheral behavior, while thrust parameters never influence cruise speed.
        forEachLinkedPeripheral(pos -> {
            var block=server.getBlockEntity(BlockPos.containing(pos));
            if (block instanceof AbstractThrusterBlockEntity thruster)
                thruster.setLinkedControlSeatPos(worldPosition);
        },0);
        var target=getVisibleTurretTarget(server,ship);
        // Bound generators are acknowledged but never provide power, radius or hit capacity.
        forEachLinkedPeripheral(pos -> {
            if (server.getBlockEntity(BlockPos.containing(pos)) instanceof com.kodu16.vsie.content.shield.ShieldGeneratorBlockEntity generator)
                generator.linkedcontrolseatpos=worldPosition;
        },2);
        forEachLinkedPeripheral(pos -> {
            if (server.getBlockEntity(BlockPos.containing(pos)) instanceof AbstractWeaponBlockEntity weapon) {
                weapon.setLinkedControlSeatPos(worldPosition);
                weapon.receivetarget(target == null ? null : target.ship());
            }
        },1);
    }

    /** Restore the initial forward/up axes with bounded angular correction and braking. */
    private Vector3d headingImpulse(ServerSubLevel ship, RigidBodyHandle body) {
        if (initialOrientation == null) return new Vector3d();
        var current = ship.logicalPose().orientation();
        Vector3d forward = current.transform(new Vector3d(0,0,1));
        Vector3d up = current.transform(new Vector3d(0,1,0));
        Vector3d error = com.kodu16.vsie.content.misc.enemy_core.EnemyFireControl.orientationError(
                forward, up, initialOrientation.transform(new Vector3d(0,0,1)),
                initialOrientation.transform(new Vector3d(0,1,0)));
        Vector3d delta = error.mul(.42).sub(body.getAngularVelocity(new Vector3d()).mul(.78));
        if (delta.lengthSquared() > .28*.28) delta.normalize().mul(.28);
        Vector3d local = current.transformInverse(delta);
        return current.transform(ship.getMassTracker().getInertiaTensor().transform(local,new Vector3d()));
    }

    /** Full cuboid opposite-corner diagonal, including all three inclusive block dimensions. */
    public static double shieldRadius(ServerSubLevel ship) {
        var b=ship.getPlot().getBoundingBox();
        double x=(double)b.maxX()-b.minX()+1;
        double y=(double)b.maxY()-b.minY()+1;
        double z=(double)b.maxZ()-b.minZ()+1;
        return Math.sqrt(x*x+y*y+z*z)/1.75;
    }

    private ShieldPreflight.Target shieldTarget() {
        var own=ship();
        if (!(level instanceof ServerLevel) || own == null || isRemoved() || isSpawnerDestroyed()
                || shieldHits <= 0 || recoveryRemaining > 0
                || com.kodu16.vsie.integration.spawner.SpawnerDestructionCompat.isDestroyed(own)) return null;
        Vec3 center=ServerShipUtils.getStructureCenterWorld(own);
        return center == null ? null : new ShieldPreflight.Target(center,
                ShieldInterception.centerMovement(own,center),shieldRadius(own),this::consumeShieldHit);
    }

    private boolean consumeShieldHit(ShieldInterception.Hit hit) {
        // Every projectile rechecks the live counter, including several impacts within the same tick.
        if (shieldHits <= 0 || recoveryRemaining > 0 || isSpawnerDestroyed()) return false;
        shieldHits--;
        var normal=hit.normal().normalize();
        playFx("shield_hit",hit.point(),new Quaternionf().rotationTo(0,1,0,
                (float)normal.x,(float)normal.y,(float)normal.z),1);
        if (shieldHits == 0) {
            recoveryRemaining=recoveryTicks;
            shieldOpened=false;
        }
        setChanged();
        sendData();
        return true;
    }

    private void playFx(String name, Vec3 point, Quaternionf rotation, float scale) {
        if (!(level instanceof ServerLevel server)) return;
        var own=ship();
        var packet=new FxPositionS2CPacket(ResourceLocation.fromNamespaceAndPath("vsie",name),
                point.x,point.y,point.z,0,0,0,rotation,new Vector3f(scale),true,true);
        // Only opening effects are anchored. Hit ripples keep their own rendering path.
        if ("shield_open".equals(name) && own != null) packet.follow(own);
        for (var player:server.players()) ModNetworking.sendToPlayer(packet,player);
    }

    /** Fixed weapons retain their installed direction and fire only into the selected hostile hull. */
    public boolean canFireWeapon(AbstractWeaponBlockEntity weapon) {
        if (!(level instanceof ServerLevel server) || ship() == null) return false;
        var target=getVisibleTurretTarget(server,ship());
        if (target == null || target.ship() == null) return false;
        if (weapon instanceof com.kodu16.vsie.content.weapon.missile_launcher.AbstractMissileLauncherBlockEntity)
            return true;
        var state=weapon.getBlockState();
        if (!state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)) return false;
        var direction=state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING);
        Vec3 start=ServerShipUtils.getBlockCenterWorld(ship(),weapon.getBlockPos());
        Vec3 forward=ship().logicalPose().transformNormal(Vec3.atLowerCornerOf(direction.getNormal()));
        var hit=com.kodu16.vsie.foundation.LoadedChunkRaycast.clipIgnoringUnloadedChunks(server,
                start.add(forward.scale(1.25)),start.add(forward.scale(weapon.getAutomaticWeaponRange())),
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty(),context -> {
                    if (context instanceof dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension ext)
                        ext.sable$setIgnoredSubLevel(ship());
                });
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                && ServerShipUtils.getSubLevelAtBlockPos(server,hit.getBlockPos()) == target.ship();
    }

    public CompoundTag settings() {
        var tag=new CompoundTag();
        tag.putString("enemy",getEnemyPattern());
        tag.putString("ally",getAllyPattern());
        tag.putString("Behavior","forward");
        if (initialOrientation != null) {
            tag.putDouble("InitialQx",initialOrientation.x);
            tag.putDouble("InitialQy",initialOrientation.y);
            tag.putDouble("InitialQz",initialOrientation.z);
            tag.putDouble("InitialQw",initialOrientation.w);
        }
        tag.putInt("ShieldCapacity",shieldCapacity);
        tag.putInt("ShieldHits",shieldHits);
        tag.putInt("RecoveryTicks",recoveryTicks);
        tag.putInt("RecoveryRemaining",recoveryRemaining);
        tag.putDouble("WeaponStrength",weaponStrength());
        tag.putBoolean("WeaponStrengthConfigured",weaponStrengthConfigured);
        return tag;
    }

    public void configure(String enemy,String ally,int capacity,int seconds,double strength) {
        setEnemy(clean(enemy));
        setAlly(clean(ally));
        shieldCapacity=Math.clamp(capacity,1,100000);
        recoveryTicks=Math.clamp(seconds,1,3600)*20;
        shieldHits=Math.min(shieldHits,shieldCapacity);
        // Editing settings never grants a free recharge or restarts an existing countdown.
        recoveryRemaining=Math.min(recoveryRemaining,recoveryTicks);
        weaponStrength=Math.clamp(strength,0.001D,1000.0D);
        weaponStrengthConfigured=true;
        setChanged();
        sendData();
    }

    private static String clean(String text) {
        var result=new StringBuilder();
        text.codePoints().filter(c -> c >= 32 && c != 127).limit(64).forEach(result::appendCodePoint);
        return result.toString().trim();
    }

    @Override public Component getDisplayName() { return Component.translatable("block.vsie.automatic_control_seat"); }
    @Override public AbstractContainerMenu createMenu(int id,Inventory inventory,Player player) {
        return new AutomaticControlSeatMenu(id,inventory,worldPosition,settings());
    }
    @Override public void write(CompoundTag tag,HolderLookup.Provider lookup,boolean client) {
        super.write(tag,lookup,client);
        tag.put("AutomaticSeat",settings());
    }
    @Override public void read(CompoundTag tag,HolderLookup.Provider lookup,boolean client) {
        super.read(tag,lookup,client);
        if (!tag.contains("ally")) setAlly("EAS");
        if (!tag.contains("enemy")) setEnemy("XIR");
        if (!tag.contains("AutomaticSeat")) return;
        var data=tag.getCompound("AutomaticSeat");
        if (data.contains("InitialQw")) {
            var saved = new org.joml.Quaterniond(data.getDouble("InitialQx"),data.getDouble("InitialQy"),
                    data.getDouble("InitialQz"),data.getDouble("InitialQw"));
            if (Double.isFinite(saved.lengthSquared()) && saved.lengthSquared() > 1E-12)
                initialOrientation = saved.normalize();
        }
        shieldCapacity=Math.clamp(data.getInt("ShieldCapacity"),1,100000);
        recoveryTicks=Math.clamp(data.getInt("RecoveryTicks"),20,72000);
        shieldHits=data.contains("ShieldHits") ? Math.clamp(data.getInt("ShieldHits"),0,shieldCapacity) : shieldCapacity;
        recoveryRemaining=Math.clamp(data.getInt("RecoveryRemaining"),0,recoveryTicks);
        weaponStrength=data.contains("WeaponStrength") ? data.getDouble("WeaponStrength") : 1.0D;
        if (!Double.isFinite(weaponStrength) || weaponStrength <= 0.0D) weaponStrength=1.0D;
        weaponStrength=Math.clamp(weaponStrength,0.001D,1000.0D);
        weaponStrengthConfigured=data.getBoolean("WeaponStrengthConfigured");
    }
}

