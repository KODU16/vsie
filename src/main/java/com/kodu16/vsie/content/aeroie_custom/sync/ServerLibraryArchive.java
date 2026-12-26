package com.kodu16.vsie.content.aeroie_custom.sync;

import com.kodu16.vsie.content.aeroie_custom.*;
import net.neoforged.fml.loading.FMLPaths;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/** Deterministic snapshots preserve original OBJ/Gecko/FX paths and include assets from installed library ZIPs. */
public final class ServerLibraryArchive {
    public static final int MAX_BYTES = 256 * 1024 * 1024, MAX_FILE_BYTES = 32 * 1024 * 1024, MAX_FILES = 8192;
    private static final long MAX_RAW = 512L * 1024 * 1024;
    public record Snapshot(String hash, Path zip, int size) { }
    @FunctionalInterface private interface Source { InputStream open() throws IOException; }
    private ServerLibraryArchive() { }
    public static Path cache() { return FMLPaths.GAMEDIR.get().resolve("AeroIE/server_cache").toAbsolutePath().normalize(); }
    public static boolean safePath(String name) {
        if (name.isEmpty() || name.contains("\\") || name.contains(":") || name.startsWith("/") || name.indexOf(0) >= 0
                || Arrays.stream(name.split("/", -1)).anyMatch(p -> p.isEmpty() || p.equals(".") || p.equals(".."))) return false;
        if (name.equals("pack.mcmeta")) return true;
        // Only the package cache format can contribute encrypted device definitions.
        if (name.endsWith(".aeropart")) return name.matches("AeroIE_custom/(turret|weapon|thruster|decoration)/_libraries/"
                + "aeroie_library_[a-f0-9]{32}/[a-f0-9]{64}-[a-f0-9]{64}\\.aeropart");
        if (!(name.matches("AeroIE_custom/(turret|weapon|thruster|decoration|components|sounds)/.+")
                || name.startsWith("AeroIE/fx/") || name.matches("assets/[a-z0-9_.-]+/.+"))) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        return List.of(".obj", ".mtl", ".png", ".json", ".fx", ".mcmeta", ".vsh", ".fsh", ".glsl", ".ogg", ".wav").stream().anyMatch(lower::endsWith);
    }
    public static Snapshot capture() throws IOException {
        // Materialize supported legacy device folders before snapshotting existing server resources.
        for (String type : CustomDeviceDefinition.DEVICE_TYPES) CustomDeviceStorage.ensureRootForDeviceType(type);
        // Refresh installs the manifest-validated AeroIE ZIPs before gathering their definitions and models.
        for (String error : CustomLibraryPackages.refresh()) com.mojang.logging.LogUtils.getLogger().warn("AeroIE server library: {}", error);
        return capture(CustomDeviceStorage.root(), CustomFxResources.root(), cache().resolve("server"));
    }

    /** Snapshot the recorder's visible roots without importing or changing its live library. */
    public static Snapshot captureForReplay(Path devices, Path fx) throws IOException {
        return capture(devices, fx, cache().resolve("client/replay"));
    }

    private static Snapshot capture(Path devices, Path fx, Path folder) throws IOException {
        var sources = new TreeMap<String, Source>();
        collect(devices, "AeroIE_custom/", sources);
        collect(fx, "AeroIE/fx/", sources);
        Path game = FMLPaths.GAMEDIR.get();
        collect(game.resolve("ldlib2/assets"), "assets/", sources);
        collect(game.resolve("AeroIE/assets"), "assets/", sources);
        for (Path path : CustomLibraryPackages.packs()) try (ZipFile zip = new ZipFile(path.toFile())) {
            for (var entries = zip.entries(); entries.hasMoreElements();) {
                var entry = entries.nextElement(); String name = entry.getName();
                if (!entry.isDirectory() && name.startsWith("assets/") && safePath(name)) {
                    if (entry.getSize() < 0 || entry.getSize() > MAX_FILE_BYTES) throw new IOException("Oversized library resource: " + name);
                    sources.putIfAbsent(name, () -> openEntry(path, name));
                }
            }
        }
        if (sources.size() > MAX_FILES - 1) throw new IOException("Too many custom library files");
        Files.createDirectories(folder);
        Path temporary = Files.createTempFile(folder, "snapshot-", ".tmp");
        try {
            long total = 0;
            try (var zip = new ZipOutputStream(Files.newOutputStream(temporary))) {
                byte[] buffer = new byte[64 * 1024];
                for (var source : sources.entrySet()) {
                    ZipEntry entry = new ZipEntry(source.getKey()); entry.setTime(0); zip.putNextEntry(entry);
                    long fileBytes = 0;
                    try (InputStream in = source.getValue().open()) {
                        int count; while ((count = in.read(buffer)) != -1) {
                            fileBytes += count; total += count;
                            if (fileBytes > MAX_FILE_BYTES || total > MAX_RAW) throw new IOException("Custom library snapshot is too large");
                            zip.write(buffer, 0, count);
                        }
                    }
                    zip.closeEntry();
                }
                ZipEntry metadata = new ZipEntry("pack.mcmeta"); metadata.setTime(0); zip.putNextEntry(metadata);
                zip.write("{\"pack\":{\"pack_format\":34,\"description\":\"AeroIE server custom library\"}}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            long size = Files.size(temporary); if (size > MAX_BYTES) throw new IOException("Custom library transfer exceeds 256 MiB");
            String hash = hash(temporary); Path target = folder.resolve(hash + ".zip");
            if (!Files.exists(target)) Files.move(temporary, target);
            return new Snapshot(hash, target, (int) size);
        } finally { Files.deleteIfExists(temporary); }
    }
    private static void collect(Path root, String prefix, Map<String, Source> sources) throws IOException {
        if (!Files.isDirectory(root)) return;
        try (var files = Files.walk(root, 16)) {
            for (Path path : files.filter(Files::isRegularFile).filter(p -> !Files.isSymbolicLink(p)).sorted().toList()) {
                String key = prefix + root.relativize(path).toString().replace('\\', '/');
                if (!safePath(key)) continue;
                if (prefix.equals("AeroIE_custom/") && key.contains("/_libraries/")
                        && (!key.endsWith(".aeropart") || root.equals(CustomLibraryPackages.directory())
                        && !CustomLibraryPackages.isActiveDefinition(path))) continue;
                if (Files.size(path) > MAX_FILE_BYTES) throw new IOException("Oversized custom file: " + key);
                sources.putIfAbsent(key, () -> Files.newInputStream(path));
                if (sources.size() > MAX_FILES - 1) throw new IOException("Too many custom library files");
            }
        }
    }
    private static InputStream openEntry(Path path, String name) throws IOException {
        ZipFile zip = new ZipFile(path.toFile());
        try {
            return new FilterInputStream(zip.getInputStream(zip.getEntry(name))) {
                @Override public void close() throws IOException { try { super.close(); } finally { zip.close(); } }
            };
        } catch (IOException | RuntimeException error) { zip.close(); throw error; }
    }
    public static String hash(Path path) throws IOException {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            try (var in = new DigestInputStream(Files.newInputStream(path), digest)) { in.transferTo(OutputStream.nullOutputStream()); }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    public static Path install(Path zipPath, String hash, Path serverFolder) throws IOException {
        if (!hash.matches("[a-f0-9]{64}") || Files.size(zipPath) > MAX_BYTES || !hash(zipPath).equals(hash)) throw new IOException("Custom library checksum mismatch");
        // Extraction stays in this server's private folder even when another IP advertises identical content.
        Path folder = serverFolder.toAbsolutePath().normalize();
        if (!folder.startsWith(cache().resolve("client"))) throw new IOException("Invalid server cache folder");
        Path root = folder.resolve(hash); Files.createDirectories(root);
        // Check the entire directory and expanded size before writing any server-supplied file.
        try (ZipFile zip = new ZipFile(zipPath.toFile())) {
            long total = 0; Set<String> names = new HashSet<>(), portableNames = new HashSet<>();
            for (var entries = zip.entries(); entries.hasMoreElements();) {
                var entry = entries.nextElement(); String name = entry.getName(); total += entry.getSize();
                if (entry.isDirectory() || !safePath(name) || !names.add(name) || !portableNames.add(name.toLowerCase(Locale.ROOT)) || names.size() > MAX_FILES
                        || entry.getSize() < 0 || entry.getSize() > MAX_FILE_BYTES || total > MAX_RAW) throw new IOException("Invalid server library archive");
                Path target = root.resolve(name).normalize();
                if (!target.startsWith(root)) throw new IOException("Custom library path escapes cache");
                for (Path cursor = target; cursor != null && cursor.startsWith(cache()); cursor = cursor.getParent())
                    if (Files.isSymbolicLink(cursor)) throw new IOException("Symlink in server library cache");
            }
            if (!names.contains("pack.mcmeta")) throw new IOException("Missing server resource-pack metadata");
            for (String name : names) {
                Path target = root.resolve(name); Files.createDirectories(target.getParent());
                try (var in = zip.getInputStream(zip.getEntry(name)); var out = Files.newOutputStream(target)) {
                    byte[] buffer = new byte[64 * 1024]; long count = 0; int read;
                    while ((read = in.read(buffer)) != -1) {
                        count += read; if (count > MAX_FILE_BYTES || count > zip.getEntry(name).getSize()) throw new IOException("Invalid expanded file size");
                        out.write(buffer, 0, read);
                    }
                    if (count != zip.getEntry(name).getSize()) throw new IOException("Incomplete custom file");
                }
            }
        }
        return root;
    }
}
