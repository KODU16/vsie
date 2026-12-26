package com.kodu16.vsie.mixin;

import com.kodu16.vsie.content.misc.enemy_cannon.EnemyProjectileLaunchGuard;
import com.kodu16.vsie.content.misc.enemy_cannon.EnemyWeaponBallistics;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

/** Apply enemy launch-source filtering at CBC's real collision queries, rather than changing all world raycasts. */
@Mixin(value = AbstractCannonProjectile.class, remap = false)
public abstract class EnemyCbcProjectileLaunchMixin {
    @Inject(method = {"tick", "clipAndDamage"}, at = @At("HEAD"), cancellable = true)
    private void aeroie$stopInterceptedCallbacks(CallbackInfo ci) {
        // CBC can call its sweep independently of the normal EntityTickEvent dispatch.
        Entity entity=(Entity)(Object)this;
        if (com.kodu16.vsie.content.shield.ShieldPreflight.stopBeforeSweep(entity,entity.getDeltaMovement()))
            ci.cancel();
    }

    @Inject(method = "clipAndDamage", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;length()D", ordinal = 0), cancellable = true)
    private void aeroie$checkActualSweep(CallbackInfo ci,
            @com.llamalad7.mixinextras.sugar.Local(index = 11) net.minecraft.world.phys.Vec3 displacement) {
        // CBC computes its final displacement inside this method, before either block or entity damage.
        if (com.kodu16.vsie.content.shield.ShieldPreflight.stopBeforeSweep((Entity) (Object) this, displacement))
            ci.cancel();
    }

    @Inject(method = "tick", at = @At(value = "INVOKE",
            target = "Lrbasamoyai/createbigcannons/munitions/AbstractCannonProjectile;clipAndDamage()V",
            shift = At.Shift.AFTER), cancellable = true)
    private void aeroie$stopDiscardedFlight(CallbackInfo ci) {
        // An intercepted shell must leave the flight tick before it can move or run further callbacks.
        if (((Entity) (Object) this).isRemoved()) ci.cancel();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void aeroie$tickConfiguredLifetime(CallbackInfo ci) {
        // Only explicitly marked enemy big-cannon rounds receive this persistent flight deadline.
        EnemyWeaponBallistics.tickBigCannonLifetime((Entity) (Object) this);
    }

    @WrapOperation(method = "clipAndDamage", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"))
    private BlockHitResult aeroie$ignoreLaunchingShip(Level level, ClipContext context, Operation<BlockHitResult> original) {
        Entity projectile = (Entity) (Object) this;
        EnemyProjectileLaunchGuard.prepareClip(projectile, context);
        BlockHitResult hit = original.call(level, context);
        EnemyProjectileLaunchGuard.recordHit(projectile, hit);
        return hit;
    }
}
