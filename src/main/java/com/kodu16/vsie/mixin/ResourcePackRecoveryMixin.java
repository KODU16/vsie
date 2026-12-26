package com.kodu16.vsie.mixin;

import com.kodu16.vsie.content.aeroie_custom.client.CustomLibraryPacks;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tracks which validated server library ZIP is actually active in the client resource manager. */
@Mixin(value = Minecraft.class, remap = false)
public abstract class ResourcePackRecoveryMixin {
    @Inject(method = "clearResourcePacksOnError", at = @At("HEAD"))
    private void aeroie$beginPackRecovery(CallbackInfo ci) {
        CustomLibraryPacks.serverPackReloadAborted();
    }

    @Inject(method = "abortResourcePackRecovery", at = @At("HEAD"))
    private void aeroie$abortPackRecovery(CallbackInfo ci) {
        CustomLibraryPacks.serverPackReloadAborted();
    }

    @Inject(method = "onResourceLoadFinished", at = @At("HEAD"))
    private void aeroie$finishPackReload(CallbackInfo ci) {
        CustomLibraryPacks.serverPackReloadFinished();
    }
}
