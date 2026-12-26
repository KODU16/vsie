package com.kodu16.vsie.content.aeroie_custom;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;

/** Shared OGG library used by authoring, playback, server sync and blueprint snapshots. */
public final class CustomSoundResources {
    public static final int MAX_BYTES = 8 * 1024 * 1024;
    private CustomSoundResources() { }
    public static Path root() { return CustomDeviceStorage.root().resolve("sounds"); }
    public static String normalize(String value) {
        String path = CustomDeviceStorage.normalizeRelativePath(value);
        if (path.length() > 512) throw new IllegalArgumentException("Custom sound path is too long");
        if (!path.isEmpty() && (!path.matches("[a-z0-9_./-]+\\.ogg")
                || java.util.Arrays.stream(path.split("/", -1)).anyMatch(s -> s.isEmpty() || s.equals(".") || s.equals(".."))))
            throw new IllegalArgumentException("Custom sound must be a lowercase relative .ogg path");
        return path;
    }
    public static Path resolve(String value) {
        String path = normalize(value);
        if (path.isEmpty()) throw new IllegalArgumentException("Empty custom sound");
        Path root = root().toAbsolutePath().normalize(), file = root.resolve(path).normalize();
        if (!file.startsWith(root)) throw new IllegalArgumentException("Custom sound escapes library");
        // Refuse symlinks, including ancestors, before opening externally supplied audio.
        for (Path p = file; p != null; p = p.getParent())
            if (Files.isSymbolicLink(p)) throw new IllegalArgumentException("Symlink in custom sound path");
        return file;
    }
    public static byte[] read(Path file) throws IOException {
        if (!Files.isRegularFile(file) || Files.size(file) > MAX_BYTES) throw new IOException("Missing or oversized OGG: " + file);
        try (var in = Files.newInputStream(file)) {
            byte[] bytes = in.readNBytes(MAX_BYTES + 1);
            if (bytes.length < 4 || bytes.length > MAX_BYTES || bytes[0] != 'O' || bytes[1] != 'g' || bytes[2] != 'g' || bytes[3] != 'S')
                throw new IOException("Invalid OGG: " + file);
            return bytes;
        }
    }
    public static List<String> scan() {
        try {
            Files.createDirectories(root());
            try (var paths = Files.walk(root(), 16)) {
                return paths.filter(Files::isRegularFile).filter(p -> !Files.isSymbolicLink(p))
                        .filter(p -> !CustomDeviceStorage.isLibraryPath(root().relativize(p)))
                        .map(p -> root().relativize(p).toString().replace('\\', '/'))
                        .filter(p -> p.matches("[a-z0-9_./-]+\\.ogg")).sorted().toList();
            }
        } catch (IOException | IllegalArgumentException ex) { return List.of(); }
    }
    /** Server-authoritative shots carry world coordinates and never depend on render visibility. */
    public static void fire(net.minecraft.world.level.Level level, String path, net.minecraft.world.phys.Vec3 position) {
        if (level instanceof net.minecraft.server.level.ServerLevel server && !path.isBlank()) {
            var packet = new com.kodu16.vsie.network.sound.CustomDeviceSoundS2CPacket(path, position.x, position.y, position.z);
            for (var player : server.players())
                if (player.distanceToSqr(position) <= 128.0 * 128.0)
                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, packet);
        }
    }
}
