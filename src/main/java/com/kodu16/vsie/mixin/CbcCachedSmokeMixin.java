package com.kodu16.vsie.mixin;

import com.kodu16.vsie.foundation.projectile.CbcCachedEntity;
import org.spongepowered.asm.mixin.Mixin;
import rbasamoyai.createbigcannons.munitions.big_cannon.smoke_shell.SmokeEmitterEntity;

/** Smoke keeps its native merging and expiry without terrain ownership. */
@Mixin(value=SmokeEmitterEntity.class, remap=false)
public abstract class CbcCachedSmokeMixin implements CbcCachedEntity { }
