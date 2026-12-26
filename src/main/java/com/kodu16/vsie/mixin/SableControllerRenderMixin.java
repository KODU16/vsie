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
    // Keep the original ship order, flushing only at controller boundaries.
    @WrapMethod(method = "renderBlockEntities")
    private void vsie$deviceBatches(Iterable<ClientSubLevel> ships,
            dev.ryanhcode.sable.sublevel.render.dispatcher.SubLevelRenderDispatcher.BlockEntityRenderer renderer,
            double x, double y, double z, float partial, Operation<Void> original) {
        if (!((Object)this instanceof VanillaSubLevelRenderDispatcher)) {
            original.call(ships,renderer,x,y,z,partial);
            return;
        }
        var camera = new net.minecraft.world.phys.Vec3(x,y,z);
        var ordinary = new java.util.ArrayList<ClientSubLevel>();
        for (var ship : ships) {
            if (!com.kodu16.vsie.foundation.ControllerSubLevelPolicy.hasController(ship)) {
                ordinary.add(ship);
                continue;
            }
            if (!ordinary.isEmpty()) {
                original.call(ordinary,renderer,x,y,z,partial);
                ordinary.clear();
            }
            ControllerSubLevelRenderPolicy.renderDevices(ship,camera,
                    () -> original.call(java.util.List.of(ship),renderer,x,y,z,partial));
        }
        if (!ordinary.isEmpty()) original.call(ordinary,renderer,x,y,z,partial);
    }

    @WrapMethod(method = "renderSectionLayer")
    private void vsie$renderControllerShips(Iterable<ClientSubLevel> ships, RenderType layer, ShaderInstance shader,
                                           double x, double y, double z, Matrix4f modelView, Matrix4f projection,
                                           float partialTick, Operation<Void> original) {
        ControllerSubLevelRenderPolicy.renderBatches(ships, shader,
                (Object) this instanceof VanillaSubLevelRenderDispatcher, new net.minecraft.world.phys.Vec3(x, y, z), batch ->
                original.call(batch, layer, shader, x, y, z, modelView, projection, partialTick));
    }
}
