package com.kodu16.vsie.foundation.client;

import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXEffectExecutor;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** A world position has no block owner: unloaded galaxy air must not kill its authored Photon lifetime. */
public class WorldPositionEffectExecutor extends FXEffectExecutor {
    private static final Set<WorldPositionEffectExecutor> ACTIVE=Collections.newSetFromMap(new WeakHashMap<>());
    private final Vec3 position,velocityPerTick;
    private int age;
    public WorldPositionEffectExecutor(FX fx,Level level,Vec3 position,Vec3 velocityPerSecond) {
        super(fx,level);
        this.position=position;
        this.velocityPerTick=velocityPerSecond.scale(1.0/20);
    }
    @Override public void start() {
        // Preserve the old optional per-block duplicate gate, without retaining finished executors in a block cache.
        if (!allowMulti) for (var other : ACTIVE) {
            if (other.level==level && other.runtime!=null && other.runtime.isAlive()
                    && BlockPos.containing(position).equals(BlockPos.containing(other.position))
                    && (fx==other.fx || java.util.Objects.equals(fx.getFxLocation(),other.fx.getFxLocation()))) return;
        }
        runtime=fx.createRuntime();
        runtime.root.updatePos(new Vector3f((float)position.x,(float)position.y,(float)position.z).add(offset));
        runtime.root.updateRotation(rotation);
        runtime.root.updateScale(scale);
        ACTIVE.add(this);
        runtime.emmit(this,delay);
    }
    @Override public void updateFXObjectTick(IFXObject object) {
        if (runtime!=null && object==runtime.root) {
            age++;
            object.updatePos(new Vector3f((float)(position.x+velocityPerTick.x*age),
                    (float)(position.y+velocityPerTick.y*age),(float)(position.z+velocityPerTick.z*age)).add(offset));
        }
    }
}
