package com.kodu16.vsie.mixin;

import com.kodu16.vsie.content.controlseat.client.HUD.ControlSeatWorldHudRenderer;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe the completed camera frame without altering the camera, player or seat. */
@Mixin(value=Camera.class,remap=false)
public abstract class ControlSeatHudCameraMixin {
    @Inject(method="setup",at=@At("TAIL"))
    private void aeroie$captureSeatFrame(BlockGetter level, Entity entity, boolean detached,
                                         boolean reverse, float partialTick, CallbackInfo callback) {
        ControlSeatWorldHudRenderer.captureCameraFrame((Camera)(Object)this);
    }
}
