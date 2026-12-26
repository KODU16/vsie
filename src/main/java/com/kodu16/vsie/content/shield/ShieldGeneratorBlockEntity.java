package com.kodu16.vsie.content.shield;

import com.kodu16.vsie.foundation.RelativeBlockPosNbt;

import com.kodu16.vsie.network.fx.FxPositionS2CPacket;
import com.kodu16.vsie.registries.ModNetworking;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.fluid.SmartFluidTankBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

public class ShieldGeneratorBlockEntity extends SmartBlockEntity {
    private static final ResourceLocation SHIELD_HIT_FX = ResourceLocation.fromNamespaceAndPath("vsie", "shield_hit");
    public SmartFluidTankBehaviour tank;
    public BlockPos linkedcontrolseatpos = new BlockPos(0,0,0);
    double RADIUS = 3;
    public int maxreceiverate = 100;
    public EnergyStorage energyStorage = new ShieldEnergyStorage();

    public ShieldGeneratorBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        tank = SmartFluidTankBehaviour.single(this, 200);
        behaviours.add(tank);
    }

    private class ShieldEnergyStorage extends EnergyStorage {
        private ShieldEnergyStorage() {
            // Disable the standard FE receive interface, including callers holding a direct storage reference.
            super(100000, 0, Integer.MAX_VALUE, 0);
        }

        private int receiveFromSeat(int requested, boolean simulate) {
            // The dedicated seat path bypasses the disabled FE input while retaining capacity/rate limits.
            int received = Math.min(capacity - energy, Math.min(Math.max(0, requested),
                    Math.max(0, ShieldGeneratorBlockEntity.this.maxreceiverate)));
            if (!simulate) energy += received;
            return received;
        }

        public void setEnergyStored(int energy) {
            // NBT restores exact stored shield FE and should not be capped by the current receive rate.
            this.energy = Mth.clamp(energy, 0, this.capacity);
        }
    }

    @Override public void onLoad() {
        super.onLoad();
        // Standalone generators also participate before native entity ticks and at the end-of-tick forecast.
        ShieldPreflight.register(this, this::shieldPredictionTarget);
    }

    public void tick(Level level, BlockPos pos, BlockState state, ShieldGeneratorBlockEntity be) {
        // Keep ordinary block-tick interception as a fallback, using the same live target as preflight.
        ShieldPreflight.Target target = shieldPredictionTarget();
        if (target == null) return;
        ShieldProjectileIndex.intercept((ServerLevel)level,target.center(),target.movement(),target.radius(),target.consume());
        com.kodu16.vsie.foundation.projectile.ProjectileFlightManager.intercept(
                (ServerLevel)level,target.center(),target.movement(),target.radius(),target.consume());
    }

    private ShieldPreflight.Target shieldPredictionTarget() {
        if (!(level instanceof ServerLevel)) return null;
        // Linked generators participate in one seat-owned shield, never the legacy local 20-FE interception path.
        if (!BlockPos.ZERO.equals(linkedcontrolseatpos)) return null;
        // A seat at the origin also owns linked shields; never load its chunk just to check this fallback.
        if (level.isLoaded(linkedcontrolseatpos) && level.getBlockEntity(linkedcontrolseatpos) instanceof
                com.kodu16.vsie.content.controlseat.block.ControlSeatBlockEntity) return null;

        var ship=com.kodu16.vsie.foundation.ServerShipUtils.getSubLevelAtBlockPos(level,getBlockPos());
        Vec3 center=com.kodu16.vsie.foundation.ServerShipUtils.getBlockCenterWorld(ship,getBlockPos());
        Vec3 movement=ShieldInterception.centerMovement(ship,center);
        java.util.function.Predicate<ShieldInterception.Hit> consume=hit -> {
            if (getEnergy().getEnergyStored() <= 20000) return false;
            playShieldHitFx((ServerLevel)level,hit.point(),hit.normal());
            level.playSound(null,hit.point().x,hit.point().y,hit.point().z,SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(),
                    SoundSource.BLOCKS,1,1.2F+level.random.nextFloat()*.4F);
            getEnergyStorage().extractEnergy(20,false); return true;
        };
        return new ShieldPreflight.Target(center,movement,RADIUS,consume);
    }

    private static void playShieldHitFx(ServerLevel level, Vec3 hitPoint, Vec3 normal) {
        if (normal.lengthSqr() <= 1.0E-6D) {
            return;
        }
        Vec3 normalized = normal.normalize();
        Quaternionf rotation = new Quaternionf().rotationTo(
                0.0F, 1.0F, 0.0F,
                (float) normalized.x, (float) normalized.y, (float) normalized.z
        );
        // Align shield_hit local Y axis with the impact normal and play it at the shield surface point.
        ModNetworking.sendToAll(new FxPositionS2CPacket(
                SHIELD_HIT_FX,
                hitPoint.x, hitPoint.y, hitPoint.z,
                0.0D, 0.0D, 0.0D,
                rotation,
                new Vector3f(1.0F, 1.0F, 1.0F),
                true,
                true
        ));
    }

    /** Only the linked server-side seat may allocate charge; simulation uses the identical acceptance rules. */
    public int receiveEnergyFromControlSeat(
            com.kodu16.vsie.content.controlseat.block.ControlSeatBlockEntity seat, int requested, boolean simulate) {
        Level level = getLevel();
        if (level == null || level.isClientSide || seat == null || seat.isRemoved()
                || seat.getLevel() != level || !linkedcontrolseatpos.equals(seat.getBlockPos())) return 0;
        int received = ((ShieldEnergyStorage)energyStorage).receiveFromSeat(requested, simulate);
        if (!simulate && received > 0) setChanged();
        return received;
    }

    public IEnergyStorage getEnergyCapability() {
        return energyStorage;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientpacket) {
        super.write(tag, registries, clientpacket);
        tag.putInt("Energy", getEnergy().getEnergyStored());
        RelativeBlockPosNbt.write(tag, "controlpos", getBlockPos(), linkedcontrolseatpos);
    }

    @Override
    public void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientpacket) {
        super.read(tag, registries, clientpacket);
        if (tag.contains("Energy")) {
            ((ShieldEnergyStorage) energyStorage).setEnergyStored(tag.getInt("Energy"));
        }
        linkedcontrolseatpos = RelativeBlockPosNbt.read(tag, "controlpos", getBlockPos(), false);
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

    public EnergyStorage getEnergyStorage() {
        return energyStorage;
    }

    public IEnergyStorage getEnergy() {
        return energyStorage;
    }

}
