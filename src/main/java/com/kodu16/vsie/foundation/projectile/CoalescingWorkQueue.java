package com.kodu16.vsie.foundation.projectile;

import java.util.LinkedHashMap;
import java.util.Map;

/** Bounded latest-value queue; replacing a pending key avoids obsolete disk writes and task accumulation. */
public final class CoalescingWorkQueue<K,V> {
    private final int capacity;
    private final Map<K,V> pending = new LinkedHashMap<>();
    public CoalescingWorkQueue(int capacity) { this.capacity = capacity; }
    public synchronized boolean offer(K key,V value) {
        if (!pending.containsKey(key) && pending.size() >= capacity) return false;
        pending.put(key,value); return true;
    }
    public synchronized Map.Entry<K,V> poll() {
        var iterator = pending.entrySet().iterator();
        if (!iterator.hasNext()) return null;
        var entry = iterator.next();
        var result = Map.entry(entry.getKey(),entry.getValue()); iterator.remove(); return result;
    }
    public synchronized int size() { return pending.size(); }
    public synchronized V peek(K key) { return pending.get(key); }
}
