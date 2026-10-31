package com.kodu16.vsie.mixin;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Frame measurements complement server diagnostics; no rendering or gameplay state is changed. */
@Mixin(value = Minecraft.class, remap = false)
public abstract class ClientFramePerformanceMixin {
    @Unique private long aeroie$frameStart, aeroie$windowStart, aeroie$frames, aeroie$total, aeroie$max, aeroie$over50;
    @Inject(method = "runTick", at = @At("HEAD"))
    private void aeroie$beginFrame(boolean renderLevel, CallbackInfo ci) {
        Minecraft client = (Minecraft) (Object) this;
        if (client.level == null || client.isPaused()) {
            aeroie$frameStart = aeroie$windowStart = aeroie$frames = aeroie$total = aeroie$max = aeroie$over50 = 0;
            return;
        }
        aeroie$frameStart = System.nanoTime();
        if (aeroie$windowStart == 0) aeroie$windowStart = aeroie$frameStart;
    }

    @Inject(method = "runTick", at = @At("RETURN"))
    private void aeroie$endFrame(boolean renderLevel, CallbackInfo ci) {
        if (aeroie$frameStart == 0) return;
        long now = System.nanoTime(), elapsed = now - aeroie$frameStart;
        aeroie$frames++;
        aeroie$total += elapsed;
        aeroie$max = Math.max(aeroie$max, elapsed);
        if (elapsed > 50_000_000) aeroie$over50++;
        if (now - aeroie$windowStart >= 10_000_000_000L) {
            Minecraft client = (Minecraft) (Object) this;
            LogUtils.getLogger().info("[AeroIE Perf] CLIENT frames={} fps={} meanFrameMs={} maxFrameMs={} over50={}",
                    aeroie$frames, client.getFps(), aeroie$total / 1_000_000.0 / Math.max(1, aeroie$frames),
                    aeroie$max / 1_000_000.0, aeroie$over50);
            aeroie$windowStart = now;
            aeroie$frames = aeroie$total = aeroie$max = aeroie$over50 = 0;
        }
        aeroie$frameStart = 0;
    }
}
