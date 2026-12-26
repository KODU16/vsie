package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.client.ProjectileVisualClient;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Enemy tracer brightness does not depend on the world's ambient light or the player's CBC global toggle. */
@Mixin(value = EntityRenderer.class, remap = false)
public abstract class CbcEnemyTracerLightMixin {
    @Inject(method = "getPackedLightCoords", at = @At("HEAD"), cancellable = true)
    private void aeroie$enemyTracerLight(Entity entity, float partial, CallbackInfoReturnable<Integer> result) {
        if (ProjectileVisualClient.isEnemyCbc(entity)) result.setReturnValue(LightTexture.FULL_BRIGHT);
    }
}
