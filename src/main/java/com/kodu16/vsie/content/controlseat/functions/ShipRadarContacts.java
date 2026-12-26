package com.kodu16.vsie.content.controlseat.functions;

import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Resolves radar snapshots independently of Sable's client ship tracking distance. */
public final class ShipRadarContacts {
    private ShipRadarContacts() { }
    public record Contact(Map<String, Object> attributes, Vector3d center) { }
    public record ScreenPoint(double x, double y) { }

    public static List<Contact> resolve(Map<String, Object> snapshots, Map<String, Vector3d> renderedCenters,
                                        String ownShip, String dimension) {
        List<Contact> contacts = new ArrayList<>();
        for (var entry : snapshots.entrySet()) {
            if (entry.getKey().equals(ownShip) || !(entry.getValue() instanceof Map<?, ?> raw)
                    || !dimension.equals(raw.get("dimension"))) continue;
            Vector3d center = renderedCenters.get(entry.getKey());
            // Use the interpolated model position nearby and the authoritative snapshot when it is untracked.
            center = center != null && center.isFinite() ? new Vector3d(center) : snapshotPosition(raw);
            if (center == null) continue;
            @SuppressWarnings("unchecked") var attributes = (Map<String, Object>) raw;
            contacts.add(new Contact(attributes, center));
        }
        return contacts;
    }

    public static Vector3d snapshotPosition(Map<?, ?> attributes) {
        if (!(attributes.get("x") instanceof Number x) || !(attributes.get("y") instanceof Number y)
                || !(attributes.get("z") instanceof Number z)) return null;
        Vector3d position = new Vector3d(x.doubleValue(), y.doubleValue(), z.doubleValue());
        return position.isFinite() ? position : null;
    }

    public static double screenRange(Map<String, Object> snapshots, Vector3dc origin) {
        double range = 512;
        for (Object value : snapshots.values()) {
            if (!(value instanceof Map<?, ?> attributes)) continue;
            Vector3d position = snapshotPosition(attributes);
            if (position != null) range = Math.max(range, Math.hypot(position.x - origin.x(), position.z - origin.z()) * 1.1);
        }
        return range;
    }

    /** Range denotes the center-to-edge distance, with room reserved for the complete marker. */
    public static ScreenPoint project(double dx, double dz, double range, double extent) {
        return new ScreenPoint(dx / range * extent, dz / range * extent);
    }
}
