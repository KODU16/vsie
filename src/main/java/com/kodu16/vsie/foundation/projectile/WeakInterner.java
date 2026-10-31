package com.kodu16.vsie.foundation.projectile;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** Shares immutable configuration without turning the pool into a permanent strong-reference cache. */
public final class WeakInterner<T> {
    private final WeakHashMap<T,WeakReference<T>> values = new WeakHashMap<>();
    public synchronized T intern(T value) {
        var reference = values.get(value);
        T previous = reference == null ? null : reference.get();
        if (previous != null) return previous;
        values.put(value,new WeakReference<>(value)); return value;
    }
}
