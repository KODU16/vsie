package com.kodu16.vsie.foundation.projectile;

/** Marks AeroIE transient shots that must continue ticking even when spawned outside active chunks. */
public interface CachedFlightProjectile {
    // Snapshot/restore bridges are used only at spawn and on-demand gameplay callbacks.
    ManagedProjectile managedFlight();
    void restoreManaged(net.minecraft.nbt.CompoundTag data, int age);
    void managedHit(net.minecraft.world.phys.HitResult hit);
    default void managedLaunchShip(java.util.UUID ship) { }
    default net.minecraft.nbt.CompoundTag managedData() { return new net.minecraft.nbt.CompoundTag(); }
    default void managedAfterMove(net.minecraft.world.phys.HitResult hit) { }
    default void managedExpire() { ((net.minecraft.world.entity.Entity)this).discard(); }
    // The server sends only authored descriptors; clients load Photon assets locally.
    default java.util.List<ProjectileFxSpec> photonEffects() { return java.util.List.of(); }
}
