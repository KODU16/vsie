package com.kodu16.vsie.content.misc.enemy_cannon.client;

import com.kodu16.vsie.content.misc.enemy_cannon.EnemyCannonTrailPolicy;
import com.kodu16.vsie.foundation.client.ProjectileEffectExecutor;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailEmitter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

/** A per-shell Photon ribbon follows the curved flight and stops producing points on impact. */
public final class EnemyCannonTrailExecutor extends ProjectileEffectExecutor {
    private boolean stopped;
    public EnemyCannonTrailExecutor(FX template, Level level, Entity projectile) {
        super(copy(template), level, projectile, AutoRotate.NONE);
        // Photon shallow copies emitter configs; isolate each shell before its runtime is constructed.
        for (var object : getFx().getFxData().objects()) configure(object);
    }

    private static FX copy(FX template) {
        FX isolated = new FX();
        isolated.deserializeNBT(Platform.getFrozenRegistry(), template.serializeNBT(Platform.getFrozenRegistry()));
        isolated.setFxLocation(template.getFxLocation());
        return isolated;
    }

    private void configure(IFXObject object) {
        if (object instanceof AraTrailEmitter trail) {
            trail.config.time = EnemyCannonTrailPolicy.lifetimeSeconds(entity.getDeltaMovement().length());
            // An embedded shell leaves only its existing fading tail.
            trail.config.emit = !isInGround(entity);
        }
    }

    private static boolean isInGround(Entity entity) {
        return net.neoforged.fml.ModList.get().isLoaded("createbigcannons") && CbcState.inGround(entity);
    }

    /** Load native shell types only after the optional-mod check succeeds. */
    private static final class CbcState {
        static boolean inGround(Entity entity) {
            return entity instanceof AbstractBigCannonProjectile shell && shell.isInGround();
        }
    }

    private boolean stopOnImpact() {
        if (stopped) return true;
        if (isInGround(entity)) {
            // Sable may move an embedded CBC shell into plot coordinates; never extend the world ribbon to that pose.
            stopped = true;
            if (runtime != null) runtime.destroy(false);
            return true;
        }
        return false;
    }

    @Override public void updateFXObjectTick(IFXObject object) {
        if (stopOnImpact()) return;
        configure(object);
        super.updateFXObjectTick(object);
    }

    @Override public void updateFXObjectFrame(IFXObject object, float partialTicks) {
        if (!stopOnImpact()) super.updateFXObjectFrame(object, partialTicks);
    }
}
