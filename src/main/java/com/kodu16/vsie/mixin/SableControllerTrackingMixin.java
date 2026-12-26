package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.ControllerSubLevelPolicy;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelTrackingSystem;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep controller ships synchronized to every player in their host dimension. */
@Mixin(value = SubLevelTrackingSystem.class, remap = false)
public abstract class SableControllerTrackingMixin {
    @Shadow @Final private ServerLevel level;
    @Unique private final Set<Vector3dc> vsie$controllerPositions =
            Collections.newSetFromMap(new IdentityHashMap<>());

    @Inject(method = "tick", at = @At("HEAD"))
    private void vsie$refreshControllers(SubLevelContainer container, CallbackInfo ci) {
        vsie$controllerPositions.clear();
        for (var subLevel : container.getAllSubLevels()) {
            if (subLevel instanceof ServerSubLevel ship && ControllerSubLevelPolicy.hasController(ship)) {
                // Re-evaluate live plot contents each tick, covering load, split, transfer and empty seats.
                ControllerSubLevelPolicy.ensureForceLoaded(ship);
                vsie$controllerPositions.add(ship.logicalPose().position());
            }
        }
    }

    @Inject(method = "shouldLoad", at = @At("HEAD"), cancellable = true)
    private void vsie$trackWithoutDistance(Player player, Vector3dc position, CallbackInfoReturnable<Boolean> cir) {
        if (player.level()!=level) return;
        // Pose snapshots may supply a different vector object with the same world coordinates.
        if (vsie$controllerPositions.stream().anyMatch(p -> p.distanceSquared(position)<1e-6)) {
            cir.setReturnValue(true);
            return;
        }
        // Native shouldLoad compares against raw player plot coordinates; compare in the world frame instead.
        var world=com.kodu16.vsie.foundation.ServerShipUtils.entityWorldPosition(player);
        double range=dev.ryanhcode.sable.SableConfig.SUB_LEVEL_TRACKING_RANGE.getAsDouble();
        boolean inRange=position.distanceSquared(world.x,world.y,world.z)<range*range;
        cir.setReturnValue(inRange);
    }
}
