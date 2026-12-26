package com.kodu16.vsie.content.thruster.client.trailflame;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Bounded, time-stamped trail history that continues fading after emission stops. */
public final class TrailRetention<T> {
    public static final double DEFAULT_SECONDS = 6;
    public static final double FADE_SECONDS = 1;
    private record Sample<T>(T point, double tick, float strength, int segment) { }
    private final Deque<Sample<T>> samples = new ArrayDeque<>();
    private int segment;
    private boolean emitting;

    public static float opacity(double ageSeconds, double holdSeconds) {
        return (float) Math.clamp(1 - Math.max(0, ageSeconds - holdSeconds) / FADE_SECONDS, 0, 1);
    }
    public void prune(long now, double holdSeconds) {
        prune((double) now, holdSeconds);
    }
    public void prune(double now, double holdSeconds) {
        while (!samples.isEmpty() && (now - samples.getFirst().tick) / 20.0 >= holdSeconds + FADE_SECONDS)
            samples.removeFirst();
    }
    public void record(T point, long now, float strength, double holdSeconds) {
        prune(now, holdSeconds);
        // Sample each tick for normal exhaust lifetimes. Coarsen only for unusually long settings.
        int interval = Math.max(1, (int) Math.ceil((holdSeconds + FADE_SECONDS) * 20 / 254));
        if (samples.isEmpty() || now - samples.getLast().tick >= interval) append(point, now, strength);
        while (samples.size() > 256) samples.removeFirst();
    }
    /** Render-frame samples are immutable and expire by age, without coarsening a previously emitted curve. */
    public void recordFrame(T point, double now, float strength, double holdSeconds) {
        prune(now, holdSeconds);
        if (!Double.isFinite(now) || !samples.isEmpty() && now <= samples.getLast().tick) return;
        append(point, now, strength);
    }
    private void append(T point, double now, float strength) {
        if (!emitting) { segment++; emitting = true; }
        samples.addLast(new Sample<>(point, now, strength, segment));
    }
    public void endEmission() { emitting = false; }
    public boolean isEmpty() { return samples.isEmpty(); }
    public void clear() { samples.clear(); emitting = false; }
    public List<T> points() { return samples.stream().map(Sample::point).toList(); }
    public List<Integer> segments() { return samples.stream().map(Sample::segment).toList(); }
    public List<Float> alphas(double now, double holdSeconds) {
        List<Float> result = new ArrayList<>(samples.size());
        for (var sample : samples) result.add(sample.strength * opacity((now - sample.tick) / 20, holdSeconds));
        return result;
    }
}
