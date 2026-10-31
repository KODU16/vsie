package com.kodu16.vsie.mixin;

import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Dynamic shapes stay on the server thread instead of invoking world-dependent callbacks in workers. */
@Mixin(value = BlockBehaviour.class, remap = false)
public interface BlockDynamicShapeAccessor {
    @Accessor("dynamicShape")
    boolean aeroie$hasDynamicShape();
}
