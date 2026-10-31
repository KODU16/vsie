package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.DroplessImpactScope;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Container onRemove callbacks can ignore destroyBlock's drop flag; prevent their drops entering the level. */
@Mixin(value = ServerLevel.class, remap = false)
public abstract class DroplessImpactMixin {
    @Inject(method = "addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z", at = @At("HEAD"), cancellable = true)
    private void aeroie$noImpactDrops(Entity entity, CallbackInfoReturnable<Boolean> callback) {
        if ((entity instanceof ItemEntity || entity instanceof ExperienceOrb) && DroplessImpactScope.active()) {
            callback.setReturnValue(false);
        }
    }
}
