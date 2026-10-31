package com.kodu16.vsie.foundation.projectile;

/** Marker for CBC munitions that keep native entity state without owning terrain chunk tickets. */
public interface CbcCachedEntity {
    default void aeroie$prepareCachedFlight() { }
}
