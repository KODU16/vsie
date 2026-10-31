package com.kodu16.vsie.foundation.projectile;

import java.util.LinkedHashMap;

/** Both count and bytes are bounded across dimensions; null entries memoize never-cached air. */
public final class CollisionSnapshotCache<K> {
    public static final int MAX_CHUNKS = 4096;
    public static final long MAX_BYTES = 8L * 1024 * 1024;
    private final LinkedHashMap<K, CollisionSnapshot> entries = new LinkedHashMap<>(64, .75F, true);
    private long bytes;

    public boolean contains(K key) { return entries.containsKey(key); }
    public CollisionSnapshot get(K key) { return entries.get(key); }
    public int size() { return entries.size(); }
    public long bytes() { return bytes; }

    public void put(K key, CollisionSnapshot snapshot) {
        bytes -= cost(entries.put(key, snapshot));
        bytes += cost(snapshot);
        while (entries.size() > MAX_CHUNKS || bytes > MAX_BYTES) {
            K eldest = entries.keySet().iterator().next();
            bytes -= cost(entries.remove(eldest));
        }
    }

    private static long cost(CollisionSnapshot snapshot) {
        return snapshot == null ? 0 : ((long)snapshot.cells().length+snapshot.fluidCells().length) * Long.BYTES;
    }
}
