package com.kodu16.vsie.foundation.client;

import com.lowdragmc.photon.client.fx.EntityEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/** Keeps fast-projectile transforms current; specialized executors may tune their own emitters. */
public class ProjectileEffectExecutor extends EntityEffectExecutor {
    public ProjectileEffectExecutor(FX fx, Level level, Entity entity, AutoRotate rotate) {
        // A visual anchor stays alive after vanilla sends the native projectile's untracking packet.
        super(fx, level, ProjectileVisualClient.anchor(level, entity), rotate);
        AeroIEEffectVisibility.mark(this);
    }

    @Override
    public void start() {
        // Native entity ticks and the independent pose stream may both observe the same spawn.
        if (ProjectileVisualClient.claim(entity, fx)) super.start();
    }

    public boolean hasStartDelay() {
        // Photon exposes only a delay setter; startup sampling must still respect an intentional FX delay.
        return delay > 0;
    }

    @Override
    public void updateFXObjectTick(IFXObject object) {
        super.updateFXObjectTick(object);
        if (runtime != null && entity.isAlive()) {
            // Nested particle trails also sample here; mixing tick start/end makes their frame head fold backwards.
            super.updateFXObjectFrame(runtime.root, PhotonTrailMath.HISTORY_PARTIAL);
        }
    }

    @Override
    public void updateFXObjectFrame(IFXObject object, float partialTicks) {
        if (runtime != null && entity.isAlive()) {
            // Root and emitters live in different render queues; each emitter must see this frame's transform.
            super.updateFXObjectFrame(runtime.root, partialTicks);
        }
    }
}
