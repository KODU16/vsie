package com.kodu16.vsie.foundation.client;

import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

/** Retains block ownership without treating DeepSpace's unloaded air as a removed owner. */
public final class WorldBlockEffectExecutor extends WorldPositionEffectExecutor {
    private final BlockPos pos;
    private Block owner;

    public WorldBlockEffectExecutor(FX fx, Level level, BlockPos pos) {
        super(fx, level, Vec3.atCenterOf(pos), Vec3.ZERO);
        this.pos=pos.immutable();
        if (level.isLoaded(pos)) owner=level.getBlockState(pos).getBlock();
    }

    @Override public void updateFXObjectTick(IFXObject object) {
        super.updateFXObjectTick(object);
        // Never request a terrain chunk merely to validate a visual effect's owner.
        if (runtime==null || object!=runtime.root || !level.isLoaded(pos)) return;
        Block current=level.getBlockState(pos).getBlock();
        if (owner==null) owner=current;
        else if (current!=owner) runtime.destroy(forcedDeath);
    }
}
