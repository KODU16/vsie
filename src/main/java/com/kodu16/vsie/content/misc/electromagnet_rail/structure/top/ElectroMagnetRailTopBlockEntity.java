package com.kodu16.vsie.content.misc.electromagnet_rail.structure.top;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animatable.instance.SingletonAnimatableInstanceCache;
import software.bernie.geckolib.animation.Animation;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;

import java.util.List;

public class ElectroMagnetRailTopBlockEntity extends SmartBlockEntity implements GeoBlockEntity {
    private static final RawAnimation OPEN_ANIMATION = RawAnimation.begin()
            .then("animation.electromagnet_rail_top.open", Animation.LoopType.HOLD_ON_LAST_FRAME);
    private static final RawAnimation CLOSE_ANIMATION = RawAnimation.begin()
            .then("animation.electromagnet_rail_top.close", Animation.LoopType.HOLD_ON_LAST_FRAME);
    public final AnimatableInstanceCache cache = new SingletonAnimatableInstanceCache(this);
    private boolean boundToCore = false;
    private Boolean lastRailAnimationState;

    public ElectroMagnetRailTopBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> list) {

    }

    public void setBoundToCore(boolean boundToCore) {
        if (this.boundToCore == boundToCore) {
            return;
        }
        this.boundToCore = boundToCore;
        setChanged();
        if (this.level != null) {
            this.sendData();
        }
    }

    public boolean isBoundToCore() {
        return this.boundToCore;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putBoolean("BoundToCore", this.boundToCore);
    }

    @Override
    public void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("BoundToCore")) {
            this.boundToCore = tag.getBoolean("BoundToCore");
        }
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
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // Keep the receiver synchronized with the core while retaining the authored button and rail motion.
        controllers.add(new AnimationController<>(this, "rail_controller", 0, state -> {
            boolean active = isBoundToCore();
            if (lastRailAnimationState == null) {
                lastRailAnimationState = active;
                if (!active) {
                    return PlayState.STOP;
                }
            } else if (lastRailAnimationState != active) {
                lastRailAnimationState = active;
                state.getController().forceAnimationReset();
            }
            state.setAnimation(active ? OPEN_ANIMATION : CLOSE_ANIMATION);
            return PlayState.CONTINUE;
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
