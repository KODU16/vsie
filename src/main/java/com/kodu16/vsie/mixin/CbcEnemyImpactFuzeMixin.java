package com.kodu16.vsie.mixin;

import com.kodu16.vsie.content.misc.enemy_cannon.EnemyProjectileLaunchGuard;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rbasamoyai.createbigcannons.index.CBCItems;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.fuzes.FuzeItem;

/** Enemy shells with an impact fuze detonate at their first actual contact. */
@Mixin(value = FuzedBigCannonProjectile.class, remap = false)
public abstract class CbcEnemyImpactFuzeMixin {
    @WrapOperation(method = "lambda$onImpact$2", at = @At(value = "INVOKE", target =
            "Lrbasamoyai/createbigcannons/munitions/fuzes/FuzeItem;onProjectileImpact(Lnet/minecraft/world/item/ItemStack;Lrbasamoyai/createbigcannons/munitions/AbstractCannonProjectile;Lnet/minecraft/world/phys/HitResult;Lrbasamoyai/createbigcannons/munitions/AbstractCannonProjectile$ImpactResult;Z)Z"))
    private boolean aeroie$enemyImpactFuze(FuzeItem fuze, ItemStack stack, AbstractCannonProjectile shell,
                                          HitResult hit, AbstractCannonProjectile.ImpactResult impact,
                                          boolean baseFuze, Operation<Boolean> original) {
        // Keep CBC's detonation callback and location, but skip chance and bounce/base-fuze exclusions for these rounds.
        if (hit.getType() != HitResult.Type.MISS && stack.is(CBCItems.IMPACT_FUZE.get())
                && shell.getPersistentData().hasUUID(EnemyProjectileLaunchGuard.SOURCE_SHIP)) return true;
        return original.call(fuze, stack, shell, hit, impact, baseFuze);
    }
}
