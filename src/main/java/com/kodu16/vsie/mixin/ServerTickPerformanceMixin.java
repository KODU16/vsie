package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.ServerPerformanceDiagnostics;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.function.BooleanSupplier;

/** Measure the full server tick rather than only AeroIE's own event handler. */
@Mixin(value = MinecraftServer.class, remap = false)
public abstract class ServerTickPerformanceMixin {
    @Inject(method = "tickServer", at = @At("HEAD"))
    private void aeroie$beginTick(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        ServerPerformanceDiagnostics.begin((MinecraftServer) (Object) this);
    }
    @Inject(method = "tickServer", at = @At("RETURN"))
    private void aeroie$endTick(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        ServerPerformanceDiagnostics.end((MinecraftServer) (Object) this);
    }
}
