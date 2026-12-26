package com.kodu16.vsie.content.controlseat.functions;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Regressions for distant snapshots, native tracking handoffs, and physical radar range. */
class ShipRadarContactsTest {
    private static Map<String, Object> ship(double x, double z) {
        return Map.of("dimension", "deepspace:space", "slug", "[XIR] H", "x", x, "y", 64d, "z", z);
    }

    @Test void untrackedContactSurvivesBeyondOldLimitsAtLargeWorldCoordinates() {
        var data = ship(30_000_000, -30_008_192);
        var contacts = ShipRadarContacts.resolve(Map.of("enemy", data), Map.of(), null, "deepspace:space");
        assertEquals(1, contacts.size());
        assertEquals(new Vector3d(30_000_000, 64, -30_008_192), contacts.getFirst().center());
        assertSame(data, contacts.getFirst().attributes());
    }

    @Test void trackingHandoffKeepsOneContactAndUsesTheRenderedPoseWhenAvailable() {
        Map<String, Object> snapshots = Map.of("enemy", ship(2000, 0));
        var live = ShipRadarContacts.resolve(snapshots, Map.of("enemy", new Vector3d(2000.25, 64, 0)),
                null, "deepspace:space");
        assertEquals(1, live.size());
        assertEquals(2000.25, live.getFirst().center().x);
        var unloaded = ShipRadarContacts.resolve(snapshots, Map.of(), null, "deepspace:space");
        assertEquals(2000, unloaded.getFirst().center().x);
    }

    @Test void ownShipOtherDimensionInvalidCoordinatesAndDeletedContactsStayAbsent() {
        Map<String, Object> snapshots = new LinkedHashMap<>();
        snapshots.put("own", ship(0, 0));
        snapshots.put("invalid", ship(Double.NaN, 0));
        snapshots.put("otherWorld", Map.of("dimension", "minecraft:overworld", "x", 1d, "y", 64d, "z", 0d));
        assertTrue(ShipRadarContacts.resolve(snapshots, Map.of(), "own", "deepspace:space").isEmpty());
        assertTrue(ShipRadarContacts.resolve(Map.of(), Map.of("deleted", new Vector3d()),
                null, "deepspace:space").isEmpty());
    }

    @Test void physicalRadarFitsDistantContactsWithTheWholeMarkerInsideItsPlane() {
        Map<String, Object> snapshots = Map.of("enemy", ship(5000, 4000));
        double range = ShipRadarContacts.screenRange(snapshots, new Vector3d(0, 64, 0));
        assertTrue(range > Math.hypot(5000, 4000));
        var point = ShipRadarContacts.project(5000, 4000, range, 0.48);
        assertTrue(Math.abs(point.x()) + 0.02 < 0.5);
        assertTrue(Math.abs(point.y()) + 0.02 < 0.5);
        assertEquals(512, ShipRadarContacts.screenRange(Map.of("near", ship(10, 10)), new Vector3d()));
    }
}
