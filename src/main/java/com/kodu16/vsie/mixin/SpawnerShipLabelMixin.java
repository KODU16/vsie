package com.kodu16.vsie.mixin;

import com.kodu16.vsie.integration.spawner.SpawnerShipLabels;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.Map;
import java.util.UUID;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Optional string-target hook: no compile-time or loader dependency on Sable Spawner. */
@Pseudo
@Mixin(targets = "dev.sablespawner.spawn.Spawner", remap = false)
public abstract class SpawnerShipLabelMixin {
    @Inject(method = "applyName(Ljava/util/Map;Ldev/sablespawner/manager/datapack/property/sublevel/AbstractSchematicProperty;)Ldev/ryanhcode/sable/sublevel/ServerSubLevel;",
            at = @At("RETURN"))
    private void vsie$captureSpawnedShip(Map<UUID, UUID> result, @Coerce Object property,
                                        CallbackInfoReturnable<ServerSubLevel> cir) {
        SpawnerShipLabels.capture(cir.getReturnValue(), property);
    }
}
