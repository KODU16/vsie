package com.kodu16.vsie.mixin;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Iterator;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.core.Registry;
import net.minecraft.sounds.SoundEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Server registry ID remaps may leave holes; sound validation must not dereference those empty slots. */
@Mixin(value = SoundEngine.class, remap = false)
public abstract class SoundEngineRegistryMixin {
    @Redirect(method = "reload", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/Registry;iterator()Ljava/util/Iterator;"))
    private Iterator<SoundEvent> aeroie$boundSoundEvents(Registry<SoundEvent> registry) {
        var events = new ArrayList<SoundEvent>();
        var holders = registry.holders().iterator();
        int skipped = 0;
        while (holders.hasNext()) {
            var holder = holders.next();
            // Filter before Holder.value(): filtering the registry iterator is already too late for null slots.
            if (holder == null || !holder.isBound()) {
                skipped++;
                continue;
            }
            SoundEvent sound = holder.value();
            if (sound == null) skipped++;
            else events.add(sound);
        }
        if (skipped > 0) LogUtils.getLogger().warn(
                "[AeroIE] Skipped {} empty or unbound SoundEvent ID slots during sound reload", skipped);
        // Preserve every bound sound and its original ID order without modifying registry mappings.
        return events.iterator();
    }
}
