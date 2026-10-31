package com.kodu16.vsie.integration.spawner;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Shared label formatting for world markers and radar; no Spawner classes are linked. */
public record SpawnerShipLabel(String name, String model) {
    private static final Pattern SERIAL = Pattern.compile("([A-Z]{3})-?(\\d{3})$");

    public static SpawnerShipLabel from(Map<String, Object> attributes) {
        if (!Boolean.TRUE.equals(attributes.get("spawnerShip"))) return null;
        return new SpawnerShipLabel(text(attributes.get("shipName")), text(attributes.get("shipModel")));
    }

    /** Returns two or three consecutive rows; an absent model never reserves a row. */
    public List<String> lines(double distance, String rawName) {
        List<String> rows = new ArrayList<>();
        rows.add(String.format(Locale.ROOT, "%.1f m", distance));
        if (!model.isBlank()) rows.add(model);
        // Show the actual faction-prefixed ship name, without inserting the blueprint name.
        String shipName = text(rawName);
        var serial = SERIAL.matcher(shipName);
        if (serial.find()) {
            shipName = shipName.substring(0, serial.start()).stripTrailing()
                    + serial.group(1) + "-" + serial.group(2);
        }
        rows.add(shipName.isEmpty() ? name : shipName);
        return rows;
    }

    public static String text(Object value) {
        return value == null ? "" : String.valueOf(value).replace('\n', ' ').replace('\r', ' ').strip();
    }
}
