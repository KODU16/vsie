package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.client.ControllerSubLevelRenderPolicy;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.render.dispatcher.FancySubLevelRenderDispatcher;
import dev.ryanhcode.sable.sublevel.render.dispatcher.VanillaSubLevelRenderDispatcher;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;

/** Apply the same controller visibility policy to both Sable rendering backends. */
@Mixin(value = {VanillaSubLevelRenderDispatcher.class, FancySubLevelRenderDispatcher.class}, remap = false)
public abstract class SableControllerRenderMixin {
    @WrapMethod(method = "renderSectionLayer")
    private void vsie$renderControllerShips(Iterable<ClientSubLevel> ships, RenderType layer, ShaderInstance shader,
                                           double x, double y, double z, Matrix4f modelView, Matrix4f projection,
                                           float partialTick, Operation<Void> original) {
        ControllerSubLevelRenderPolicy.renderBatches(ships, shader,
                (Object) this instanceof VanillaSubLevelRenderDispatcher, batch ->
                original.call(batch, layer, shader, x, y, z, modelView, projection, partialTick));
    }
}
