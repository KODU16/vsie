package com.kodu16.vsie.content.thruster.client.trailflame;

import java.util.function.ToDoubleBiFunction;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Clips the final smoothed polyline by arc length, interpolating the last retained segment exactly. */
public final class TrailLengthLimit {
    private TrailLengthLimit() { }
    /** Ensure clipped short trails have interior samples for a visible fade profile. */
    public static <T> List<T> refineForFade(List<T> points, Interpolator<T> interpolation) {
        if (points.size() < 2 || points.size() >= 5) return points;
        int divisions = (int) Math.ceil(4.0 / (points.size() - 1));
        List<T> result = new ArrayList<>((points.size() - 1) * divisions + 1);
        for (int i = 0; i < points.size() - 1; i++) {
            for (int step = 0; step < divisions; step++)
                result.add(interpolation.interpolate(points.get(i), points.get(i + 1), step / (double) divisions));
        }
        result.add(points.getLast());
        return result;
    }
    @FunctionalInterface
    public interface Interpolator<T> { T interpolate(T from, T to, double fraction); }

    // Coordinate-independent math keeps distance clipping testable without a game runtime.
    public static <T> List<T> clipFromEnd(List<T> points, double limit,
                                        ToDoubleBiFunction<T, T> distance, Interpolator<T> interpolation) {
        if (points.isEmpty() || !(limit > 0)) return List.of();
        List<T> result = new ArrayList<>(points.size());
        T head = points.getLast();
        result.add(head);
        double remaining = limit;
        for (int i = points.size() - 2; i >= 0 && remaining > 0; i--) {
            T next = points.get(i);
            double length = distance.applyAsDouble(head, next);
            if (length <= 1E-8) continue;
            if (length >= remaining) {
                result.add(interpolation.interpolate(head, next, remaining / length));
                break;
            }
            result.add(next);
            remaining -= length;
            head = next;
        }
        Collections.reverse(result);
        return result;
    }
}
