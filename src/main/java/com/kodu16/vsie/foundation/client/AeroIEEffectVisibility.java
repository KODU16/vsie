package com.kodu16.vsie.foundation.client;

import com.kodu16.vsie.content.aeroie_custom.CustomFxResources;
import com.kodu16.vsie.vsie;
import com.lowdragmc.photon.client.fx.FXEffectExecutor;
import com.lowdragmc.photon.client.fx.IEffectExecutor;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.BeamParticle;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** Tracks AeroIE-created effects without retaining finished runtimes or changing other mods' effects. */
public final class AeroIEEffectVisibility {
    private static final Map<IEffectExecutor, Boolean> OWNED = Collections.synchronizedMap(new WeakHashMap<>());
    private AeroIEEffectVisibility() { }

    public static <T extends IEffectExecutor> T mark(T executor) {
        OWNED.put(executor, Boolean.TRUE);
        return executor;
    }

    public static boolean alwaysVisible(IEffectExecutor executor) {
        if (executor == null) return false;
        if (OWNED.containsKey(executor)) return true;
        // Namespace fallback also covers AeroIE FX started by another integration's executor.
        if (executor instanceof FXEffectExecutor effect && effect.getFx().getFxLocation() != null) {
            String namespace = effect.getFx().getFxLocation().getNamespace();
            return vsie.ID.equals(namespace) || CustomFxResources.NAMESPACE.equals(namespace);
        }
        return false;
    }

    public static boolean isOwnedParticle(IParticle particle) {
        // Cover every Photon 2.1.4 particle kind, including trails nested inside ParticleEmitter.
        IParticleEmitter emitter = switch (particle) {
            case TileParticle tile -> tile.getEmitter();
            case TrailParticle trail -> trail.getEmitter();
            case AraTrailParticle ara -> ara.emitter;
            case BeamParticle beam -> beam.getEmitter();
            default -> null;
        };
        return emitter != null && alwaysVisible(emitter.getEffectExecutor());
    }
}
