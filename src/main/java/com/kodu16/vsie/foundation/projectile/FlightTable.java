package com.kodu16.vsie.foundation.projectile;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Consumer;

/** Main-thread ownership: only callback-created additions are deferred, never the entire live table. */
public final class FlightTable<K, V> {
    private final Map<K,V> live = new LinkedHashMap<>();
    private final Map<K,V> pending = new LinkedHashMap<>();
    private boolean ticking;
    public void put(K key, V value) { (ticking ? pending : live).put(key,value); }
    public V get(K key) { V value = pending.get(key); return value == null ? live.get(key) : value; }
    public int size() { return live.size() + pending.size(); }
    public Iterable<V> values() { return live.values(); }
    public void visit(Consumer<V> visitor) {
        // Shield callbacks may indirectly launch another round; defer those additions during this traversal too.
        boolean outer = ticking;
        ticking = true;
        try { live.values().forEach(visitor); }
        finally { ticking = outer; if (!outer) { live.putAll(pending); pending.clear(); } }
    }
    public void tick(Predicate<V> keep) {
        ticking = true;
        try {
            var iterator = live.values().iterator();
            while (iterator.hasNext()) if (!keep.test(iterator.next())) iterator.remove();
        } finally {
            ticking = false;
            live.putAll(pending); pending.clear();
        }
    }
}
