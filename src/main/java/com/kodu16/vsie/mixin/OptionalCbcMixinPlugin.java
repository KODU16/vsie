package com.kodu16.vsie.mixin;

import java.util.List;
import java.util.Set;
import net.neoforged.fml.loading.FMLLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** CBC mixins must not load native targets or RPL hooks unless CBC is installed. */
public final class OptionalCbcMixinPlugin implements IMixinConfigPlugin {
    @Override public boolean shouldApplyMixin(String target, String mixin) {
        String name = mixin.substring(mixin.lastIndexOf('.') + 1);
        if (name.startsWith("DeepSpace")) {
            var mods = FMLLoader.getLoadingModList();
            return mods != null && mods.getModFileById("deepspace") != null;
        }
        if (!name.startsWith("Cbc") && !name.equals("EnemyCbcProjectileLaunchMixin")) return true;
        var mods = FMLLoader.getLoadingModList();
        return mods != null && mods.getModFileById("createbigcannons") != null;
    }
    @Override public void onLoad(String mixinPackage) { }
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) { }
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) { }
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) { }
}
