package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomLibraryPackages;
import com.kodu16.vsie.vsie;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/** Mounts private Photon textures and nested effects from validated portable libraries. */
@SuppressWarnings("removal")
@EventBusSubscriber(modid = vsie.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class CustomLibraryPacks {
    // Hash-named server archives are immutable, so an identical ZIP hash already loaded into the
    // active ResourceManager does not need another full resource reload.
    private static volatile Path registeredServerPack;
    private static volatile Path loadedServerPack;
    private static final String LAST_SERVER_FILE = "last_server.txt";

    private CustomLibraryPacks() { }
    public static Path loadedServerPack() { return loadedServerPack; }
    public static boolean sameServerPack(Path first, Path second) {
        if (first == null || second == null) return false;
        if (first.equals(second)) return true;
        String a = first.getFileName().toString(), b = second.getFileName().toString();
        return a.equals(b) && a.matches("[a-f0-9]{64}\\.zip");
    }
    public static void serverPackReloadFinished() { loadedServerPack = registeredServerPack; }
    public static void serverPackReloadAborted() { loadedServerPack = null; }
    /** Record which server owns the activated cache so the next launch restores the right pack. */
    public static void rememberServerPack(String address, String hash, Path folder) {
        if (hash == null || !hash.matches("[a-f0-9]{64}")) return;
        Path client = com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryArchive.cache().resolve("client");
        Path normalized = folder.toAbsolutePath().normalize();
        if (!normalized.startsWith(client) || !normalized.getParent().equals(client)
                || !Files.isRegularFile(normalized.resolve(hash + ".zip"))) return;
        String record = "address=" + address + "\nhash=" + hash + "\nfolder=" + normalized.getFileName() + "\n";
        try {
            Path target = client.resolve(LAST_SERVER_FILE);
            Path temporary = Files.createTempFile(client, "last-server-", ".tmp");
            try {
                Files.writeString(temporary, record, StandardCharsets.UTF_8);
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } finally { Files.deleteIfExists(temporary); }
        } catch (IOException error) {
            org.slf4j.LoggerFactory.getLogger(CustomLibraryPacks.class).warn("Cannot record AeroIE last server library", error);
        }
    }
    private static Path rememberedServerPack() {
        Path client = com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryArchive.cache().resolve("client");
        if (!Files.isDirectory(client)) return null;
        Path record = client.resolve(LAST_SERVER_FILE);
        if (!Files.isRegularFile(record)) return legacyServerPack(client);
        try {
            String hash = null, folder = null, address = null;
            for (String line : Files.readAllLines(record, StandardCharsets.UTF_8)) {
                if (line.startsWith("hash=")) hash = line.substring(5).trim();
                else if (line.startsWith("folder=")) folder = line.substring(7).trim();
                else if (line.startsWith("address=")) address = line.substring(8).trim();
            }
            if (hash == null || !hash.matches("[a-f0-9]{64}") || folder == null
                    || !folder.matches("server_[a-zA-Z0-9._-]+")) return null;
            Path folderPath = client.resolve(folder).normalize();
            Path zip = folderPath.resolve(hash + ".zip").normalize();
            if (!folderPath.startsWith(client) || !folderPath.getParent().equals(client) || !zip.startsWith(folderPath)
                    || !Files.isRegularFile(zip)) return null;
            org.slf4j.LoggerFactory.getLogger(CustomLibraryPacks.class).info(
                    "AeroIE preloaded cached server library {} for last server {}", hash, address);
            return zip.toAbsolutePath().normalize();
        } catch (IOException error) {
            org.slf4j.LoggerFactory.getLogger(CustomLibraryPacks.class).warn("Cannot read AeroIE last server record", error);
            return null;
        }
    }
    private static Path legacyServerPack(Path client) {
        Path newest = null;
        long newestTime = Long.MIN_VALUE;
        try (var servers = Files.list(client)) {
            for (Path folder : servers.toList()) {
                if (!Files.isDirectory(folder) || !folder.getFileName().toString().startsWith("server_")) continue;
                try (var files = Files.list(folder)) {
                    for (Path zip : files.toList()) {
                        String name = zip.getFileName().toString();
                        if (!Files.isRegularFile(zip) || !name.matches("[a-f0-9]{64}\\.zip")) continue;
                        long modified = Files.getLastModifiedTime(zip).toMillis();
                        if (modified > newestTime) {
                            newest = zip.toAbsolutePath().normalize();
                            newestTime = modified;
                        }
                    }
                } catch (IOException ignored) { }
            }
        } catch (IOException ignored) { }
        return newest;
    }
    @SubscribeEvent
    public static void find(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;
        event.addRepositorySource(consumer -> {
            for (String error : CustomLibraryPackages.refresh()) org.slf4j.LoggerFactory.getLogger(CustomLibraryPacks.class).warn("AeroIE library: {}", error);
            for (var path : CustomLibraryPackages.packs()) {
                var info = new PackLocationInfo("aeroie_library/" + path.getFileName(), Component.literal(path.getFileName().toString()), PackSource.BUILT_IN, Optional.empty());
                var pack = Pack.readMetaAndCreate(info, new FilePackResources.FileResourcesSupplier(path), PackType.CLIENT_RESOURCES,
                        new PackSelectionConfig(true, Pack.Position.TOP, false));
                if (pack != null) consumer.accept(pack);
            }
            // Server-supplied Photon textures/materials are mounted alongside validated local ZIP libraries.
            // Restore only the last activated server's verified archive so fresh joins reuse it without reload.
            var serverPack = com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryMirror.pack();
            if (serverPack == null) serverPack = rememberedServerPack();
            registeredServerPack = serverPack;
            if (serverPack != null) {
                var info = new PackLocationInfo("aeroie_server_library", Component.literal("AeroIE Server Library"), PackSource.BUILT_IN, Optional.empty());
                var pack = Pack.readMetaAndCreate(info, new FilePackResources.FileResourcesSupplier(serverPack), PackType.CLIENT_RESOURCES,
                        new PackSelectionConfig(true, Pack.Position.TOP, true));
                if (pack != null) consumer.accept(pack);
            }
        });
    }
}
