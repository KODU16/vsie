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

    /** XIR identity occupies two rows; distance remains a separate status row. */
    public List<String> lines(double distance, String rawName) {
        String actual = text(rawName);
        if (actual.startsWith("[XIR]")) {
            var serial = SERIAL.matcher(actual);
            String identity = serial.find() ? serial.group(1) + "-" + serial.group(2) : actual.substring(5).strip();
            String type = model.strip();
            if (type.isBlank()) {
                var embedded = Pattern.compile("^\\[XIR\\]\\s*([FMNTPH])(?:\\s|\\()").matcher(actual);
                if (embedded.find()) type = embedded.group(1);
            }
            // Faction, model and serial are separate from the stored IFF name.
            return List.of("[XIR]", type.isBlank() ? identity : type + "(" + identity + ")",
                    String.format(Locale.ROOT, "%.1f m", distance));
        }
        if (actual.startsWith("EAS") || actual.startsWith("[EAS]")) {
            String shipName = actual.substring(actual.startsWith("[EAS]") ? 5 : 3).strip();
            var serial = SERIAL.matcher(shipName);
            String identity = "";
            if (serial.find()) {
                identity = "(" + serial.group(1) + "-" + serial.group(2) + ")";
                shipName = shipName.substring(0, serial.start()).strip();
            }
            // Class and generated sentence stay on separate shared HUD/radar rows.
            return List.of(model.isBlank() ? "SHIP" : model.toUpperCase(Locale.ROOT),
                    "EAS " + shipName + identity, String.format(Locale.ROOT, "%.1f m", distance));
        }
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
