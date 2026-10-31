package com.kodu16.vsie.foundation.projectile;

/** Carries elapsed age across migration; waiting for disk still consumes lifetime. */
public final class FlightLifetime {
    private int age;
    private final int limit;
    public FlightLifetime(int age, int limit) { this.age = Math.max(0, age); this.limit = Math.max(1, limit); }
    public int age() { return age; }
    public int remaining() { return Math.max(0, limit - age); }
    public boolean advance() { if (age < limit) age++; return age >= limit; }
}
