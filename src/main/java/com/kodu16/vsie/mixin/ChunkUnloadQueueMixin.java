package com.kodu16.vsie.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import java.util.Queue;

/** Defer newly queued unload callbacks so an unready holder cannot busy-retry in the same drain. */
@Mixin(value = ChunkMap.class, remap = false)
public abstract class ChunkUnloadQueueMixin {
    @Unique private int aeroie$unloadCallbacksRemaining;

    @WrapOperation(method = "processUnloads", at = @At(value = "INVOKE", target = "Ljava/util/Queue;size()I"))
    private int aeroie$snapshotUnloadCallbacks(Queue<Runnable> queue, Operation<Integer> original) {
        // Reuse vanilla's existing size query; retain its time budget and backlog handling.
        int size = original.call(queue);
        aeroie$unloadCallbacksRemaining = size;
        return size;
    }

    @WrapOperation(method = "processUnloads", at = @At(value = "INVOKE", target = "Ljava/util/Queue;poll()Ljava/lang/Object;"))
    private Object aeroie$drainExistingCallbacks(Queue<Runnable> queue, Operation<Object> original) {
        // Requeued retries remain in the original FIFO queue for the next unload pass, without losing saves.
        if (aeroie$unloadCallbacksRemaining <= 0) return null;
        aeroie$unloadCallbacksRemaining--;
        return original.call(queue);
    }
}
