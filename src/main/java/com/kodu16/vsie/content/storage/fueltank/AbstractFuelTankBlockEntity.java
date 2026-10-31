package com.kodu16.vsie.content.storage.fueltank;

import com.kodu16.vsie.foundation.RelativeBlockPosNbt;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.registries.vsieFluids;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animatable.instance.SingletonAnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;

import java.util.List;

public abstract class AbstractFuelTankBlockEntity extends SmartBlockEntity implements GeoBlockEntity {
    private HolderLookup.Provider nbtRegistries;

    public AbstractFuelTankBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> list) {

    }


    public abstract int getCapacity();

    private final FluidTank fluidTank = new FluidTank(getCapacity()) {
        @Override
        protected void onContentsChanged() {
            setChanged();
        }

        @Override
        public boolean isFluidValid(FluidStack stack) {
            return true;
        }
    };

    public BlockPos linkedcontrolseatpos = new BlockPos(0, 0, 0);
    private final AnimatableInstanceCache cache = new SingletonAnimatableInstanceCache(this);

    public abstract String getFuelTanktype();

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide || !level.dimension().equals(Level.OVERWORLD)) return;
        FluidStack content = fluidTank.getFluid();
        // Other contents skip both sublevel lookup and conversion allocations.
        if (content.isEmpty() || !vsieFluids.ICE_CREAM_BASE.is(content.getFluid())) return;
        var ship = ServerShipUtils.getSubLevelAtBlockPos(level, getBlockPos());
        double altitude = ship == null ? getBlockPos().getY()
                : ship.logicalPose().transformPosition(Vec3.atLowerCornerOf(getBlockPos())).y;
        // Read the actual Overworld build ceiling so datapack height changes remain supported.
        if (altitude <= level.getMaxBuildHeight() + 50.0D) return;
        // Replace the entire contents in one operation, keeping exactly the same amount.
        net.minecraft.world.level.material.Fluid frozen = vsieFluids.ICE_CREAM.getSource();
        // Preserve ingredient identity and other native fluid components during freezing.
        FluidStack converted = new FluidStack(frozen, content.getAmount());
        converted.applyComponents(content.getComponentsPatch());
        fluidTank.setFluid(converted);
        sendData();
    }

    public void setLinkedcontrolseatpos(BlockPos pos) {
        this.linkedcontrolseatpos = pos;
        setChanged();
    }

    public FluidTank getFluidTank() {
        return fluidTank;
    }


    public IFluidHandler getFluidHandler() {
        return fluidTank;
    }


    private HolderLookup.Provider currentNbtRegistries() {
        return nbtRegistries != null ? nbtRegistries : this.level.registryAccess();
    }

    private void withNbtRegistries(HolderLookup.Provider registries, Runnable action) {
        HolderLookup.Provider previous = this.nbtRegistries;
        this.nbtRegistries = registries;
        try {
            action.run();
        } finally {
            this.nbtRegistries = previous;
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);

        CompoundTag fluidTag = new CompoundTag();
        fluidTank.writeToNBT(registries, fluidTag);
        tag.put("Tank", fluidTag);

        RelativeBlockPosNbt.write(tag, "controlpos", getBlockPos(), linkedcontrolseatpos);
    }

    @Override
    public void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);

        if (tag.contains("Tank", Tag.TAG_COMPOUND)) {
            CompoundTag fluidTag = tag.getCompound("Tank");
            fluidTank.readFromNBT(registries, fluidTag);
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
        withNbtRegistries(registries, () -> read(tag, registries, true));
    }


    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {

    }
}
